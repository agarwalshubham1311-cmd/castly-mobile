-- Observed subscription/access lifecycle facts. Not prices, paid status or reconstructed provider history.
begin;
create schema subscription_analytics;
revoke all on schema subscription_analytics from public,anon,authenticated;
grant usage on schema subscription_analytics to castly_api;
create table subscription_analytics.definitions(version integer primary key check(version=1),installed_at timestamptz not null default clock_timestamp());
insert into subscription_analytics.definitions(version) values(1);
create table subscription_analytics.observations(event_key text primary key,event text not null,classification text not null,user_ref uuid not null,observed_at timestamptz not null);
create table subscription_analytics.observation_owners(day date not null,event text not null,classification text not null,user_ref uuid not null,records bigint not null check(records>0),primary key(day,event,classification,user_ref));
create table subscription_analytics.observation_cells(day date not null,event text not null,classification text not null,shard integer not null check(shard between 0 and 15),records bigint not null check(records>=0),owners bigint not null check(owners>=0 and owners<=records),primary key(day,event,classification,shard));
create table subscription_analytics.spans(grant_ref uuid not null,sequence integer not null,user_ref uuid not null,classification text not null,starts_at timestamptz not null,ends_at timestamptz,ended_kind text not null check(ended_kind in('EXPIRY','OBSERVED_END')),baseline boolean not null,primary key(grant_ref,sequence),check(ends_at is null or ends_at>=starts_at));
create index subscription_spans_owner on subscription_analytics.spans(user_ref,starts_at,ends_at);
create table subscription_analytics.owner_edges(user_ref uuid not null,day date not null,classification text not null,delta bigint not null,primary key(user_ref,day,classification));
create table subscription_analytics.trend_cells(day date not null,classification text not null,shard integer not null check(shard between 0 and 15),delta bigint not null,primary key(day,classification,shard));
create table subscription_analytics.expiry_owners(user_ref uuid not null,day date not null,classification text not null,records bigint not null,primary key(user_ref,day,classification));
create table subscription_analytics.expiry_cells(day date not null,classification text not null,shard integer not null check(shard between 0 and 15),records bigint not null check(records>=0),owners bigint not null check(owners>=0 and owners<=records),primary key(day,classification,shard));
create table subscription_analytics.entries(user_ref uuid primary key,day date not null,retained boolean not null,baseline boolean not null);
create table subscription_analytics.retention_cells(day date not null,shard integer not null check(shard between 0 and 15),entrants bigint not null check(entrants>=0),retained bigint not null check(retained between 0 and entrants),primary key(day,shard));
create function subscription_analytics.guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user='castly_api' and pg_trigger_depth()<2 then raise insufficient_privilege using message='Subscription analytics source required';end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
do $$declare t text;begin
 foreach t in array array['observations','observation_owners','spans','owner_edges','expiry_owners','entries'] loop
  execute format('alter table subscription_analytics.%I enable row level security',t);
  execute format('revoke all on subscription_analytics.%I from public,anon,authenticated',t);
  execute format('grant select,insert,update,delete on subscription_analytics.%I to castly_api',t);
  execute format('create policy source_read on subscription_analytics.%I for select to castly_api using(pg_trigger_depth()>0)',t);
  execute format('create policy source_write on subscription_analytics.%I for all to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0)',t);
  execute format('create trigger source_only before insert or update or delete on subscription_analytics.%I for each row execute function subscription_analytics.guard()',t);
 end loop;
 foreach t in array array['observation_cells','trend_cells','expiry_cells','retention_cells'] loop
  execute format('alter table subscription_analytics.%I enable row level security',t);
  execute format('revoke all on subscription_analytics.%I from public,anon,authenticated',t);
  execute format('grant select,insert,update on subscription_analytics.%I to castly_api',t);
  execute format('create policy aggregate_read on subscription_analytics.%I for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission(''finance.read''))',t);
  execute format('create policy aggregate_insert on subscription_analytics.%I for insert to castly_api with check(pg_trigger_depth()>0)',t);
  execute format('create policy aggregate_update on subscription_analytics.%I for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0)',t);
  execute format('create trigger source_only before insert or update on subscription_analytics.%I for each row execute function subscription_analytics.guard()',t);
 end loop;
end$$;
alter table subscription_analytics.definitions enable row level security;
revoke all on subscription_analytics.definitions from public,anon,authenticated;
grant select on subscription_analytics.definitions to castly_api;
create policy definition_read on subscription_analytics.definitions for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('finance.read'));
create function subscription_analytics.observe(key_ref text,event_ref text,class_ref text,subject uuid,at_time timestamptz) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare n bigint;s integer;d date;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Subscription lifecycle source required';end if;
 if event_ref not in('RENEWAL_OBSERVED','REPLACEMENT_OBSERVED','CANCELLATION_OBSERVED','REVOCATION_OBSERVED','PROMOTION_ACCESS_OBSERVED','RENEWAL_MARKER_OBSERVED','REPLACEMENT_MARKER_OBSERVED') or class_ref not in('LEGACY','UNKNOWN','YEAR_ONE_PROMOTIONAL') then raise invalid_parameter_value using message='Unsupported subscription observation';end if;
 insert into subscription_analytics.observations values(key_ref,event_ref,class_ref,subject,at_time) on conflict(event_key) do nothing;if not found then return;end if;
 d:=(at_time at time zone 'UTC')::date;s:=mod(int8and(hashtextextended(subject::text,7409),9223372036854775807),16)::integer;
 insert into subscription_analytics.observation_owners values(d,event_ref,class_ref,subject,1) on conflict(day,event,classification,user_ref) do update set records=observation_owners.records+1 returning records into n;
 insert into subscription_analytics.observation_cells values(d,event_ref,class_ref,s,1,case when n=1 then 1 else 0 end) on conflict(day,event,classification,shard) do update set records=observation_cells.records+1,owners=observation_cells.owners+excluded.owners;
end$$;
create function subscription_analytics.refresh_owner(subject uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare s integer;r record;prior subscription_analytics.entries;following record;sample timestamptz;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Subscription access source required';end if;
 perform pg_advisory_xact_lock(hashtextextended('subscription-history:'||subject,7409));s:=mod(int8and(hashtextextended(subject::text,7409),9223372036854775807),16)::integer;
 -- Union per-owner intervals BEFORE adding daily edges; independent overlapping grants never double count owners.
 for r in with source as(select classification,tstzrange(starts_at,ends_at,'[)') validity from subscription_analytics.spans where user_ref=subject and(ends_at is null or ends_at>starts_at)),merged as(select 'ALL_ACCESS' classification,range_agg(validity) periods from source union all select classification,range_agg(validity) from source group by classification),ranges as(select classification,unnest(periods) validity from merged),edges as(select (lower(validity) at time zone 'UTC')::date as day,classification,1::bigint delta from ranges union all select (upper(validity) at time zone 'UTC')::date,classification,-1 from ranges where not upper_inf(validity)),combined as(select day,classification,sum(delta)::bigint delta from edges group by day,classification),changes as(select day,classification,-delta delta from subscription_analytics.owner_edges where user_ref=subject union all select * from combined)
 select day,classification,sum(delta)::bigint delta from changes group by day,classification having sum(delta)<>0 order by day,classification loop
  insert into subscription_analytics.trend_cells values(r.day,r.classification,s,r.delta) on conflict(day,classification,shard) do update set delta=trend_cells.delta+excluded.delta;
 end loop;
 delete from subscription_analytics.owner_edges where user_ref=subject;
 insert into subscription_analytics.owner_edges
 with source as(select classification,tstzrange(starts_at,ends_at,'[)') validity from subscription_analytics.spans where user_ref=subject and(ends_at is null or ends_at>starts_at)),merged as(select 'ALL_ACCESS' classification,range_agg(validity) periods from source union all select classification,range_agg(validity) from source group by classification),ranges as(select classification,unnest(periods) validity from merged),edges as(select (lower(validity) at time zone 'UTC')::date as day,classification,1::bigint delta from ranges union all select (upper(validity) at time zone 'UTC')::date,classification,-1 from ranges where not upper_inf(validity)) select subject,day,classification,sum(delta)::bigint from edges group by day,classification having sum(delta)<>0;
 for r in with next as(select (ends_at at time zone 'UTC')::date as day,classification,count(distinct grant_ref)::bigint records from subscription_analytics.spans where user_ref=subject and ended_kind='EXPIRY' and ends_at is not null and ends_at>starts_at group by 1,2),changes as(select day,classification,-records records,-1::bigint owners from subscription_analytics.expiry_owners where user_ref=subject union all select day,classification,records,1 from next)
 select day,classification,sum(records)::bigint records,sum(owners)::bigint owners from changes group by day,classification having sum(records)<>0 or sum(owners)<>0 order by day,classification loop
  if r.records<0 or r.owners<0 then update subscription_analytics.expiry_cells set records=records+r.records,owners=owners+r.owners where day=r.day and classification=r.classification and shard=s;if not found then raise check_violation using message='Subscription expiry projection needs reconciliation';end if;
  else insert into subscription_analytics.expiry_cells values(r.day,r.classification,s,r.records,r.owners) on conflict(day,classification,shard) do update set records=expiry_cells.records+excluded.records,owners=expiry_cells.owners+excluded.owners;end if;
 end loop;
 delete from subscription_analytics.expiry_owners where user_ref=subject;
 insert into subscription_analytics.expiry_owners select subject,(ends_at at time zone 'UTC')::date,classification,count(distinct grant_ref) from subscription_analytics.spans where user_ref=subject and ended_kind='EXPIRY' and ends_at is not null and ends_at>starts_at group by 2,3;
 select * into prior from subscription_analytics.entries where user_ref=subject;
 select starts_at,baseline into following from subscription_analytics.spans where user_ref=subject and(ends_at is null or ends_at>starts_at) order by starts_at,baseline desc,grant_ref,sequence limit 1;
 if prior.user_ref is not null and not prior.baseline then update subscription_analytics.retention_cells set entrants=entrants-1,retained=retained-prior.retained::integer where day=prior.day and shard=s;end if;
 delete from subscription_analytics.entries where user_ref=subject;
 if following.starts_at is not null then
  sample:=((following.starts_at at time zone 'UTC')::date+31)::timestamp at time zone 'UTC';sample:=sample-interval '1 microsecond';
  insert into subscription_analytics.entries values(subject,(following.starts_at at time zone 'UTC')::date,exists(select 1 from subscription_analytics.spans where user_ref=subject and starts_at<=sample and(ends_at is null or ends_at>sample)),following.baseline) returning * into prior;
  if not prior.baseline then insert into subscription_analytics.retention_cells values(prior.day,s,1,prior.retained::integer) on conflict(day,shard) do update set entrants=retention_cells.entrants+1,retained=retention_cells.retained+excluded.retained;end if;
 end if;
end$$;
create function subscription_analytics.membership(grant_ref_arg uuid,baseline_ref boolean default false) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare member record;open_span subscription_analytics.spans;observed timestamptz:=clock_timestamp();start_ref timestamptz;end_ref timestamptz;eligible boolean;next_seq integer;subject uuid;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Membership lifecycle source required';end if;
 select * into member from billing_private.membership_provenance where grant_id=grant_ref_arg;
 if not found then select user_ref into subject from subscription_analytics.spans where grant_ref=grant_ref_arg limit 1;if subject is not null then perform pg_advisory_xact_lock(hashtextextended('subscription-history:'||subject,7409));delete from subscription_analytics.spans where grant_ref=grant_ref_arg;perform subscription_analytics.refresh_owner(subject);end if;return;end if;
 subject:=member.user_id;perform pg_advisory_xact_lock(hashtextextended('subscription-history:'||subject,7409));
 select * into open_span from subscription_analytics.spans where grant_ref=grant_ref_arg order by sequence desc limit 1;
 if open_span.grant_ref is not null and open_span.user_ref<>subject then raise insufficient_privilege using message='Membership source owner is immutable';end if;
 eligible:=member.entitlement='creator_pro' and member.revoked_at is null and(member.expires_at is null or member.expires_at>greatest(observed,member.starts_at));
 if open_span.grant_ref is not null then
  if eligible and open_span.classification=member.classification and(open_span.ends_at is null or open_span.ends_at>=observed) then update subscription_analytics.spans set ends_at=member.expires_at,ended_kind='EXPIRY' where grant_ref=grant_ref_arg and sequence=open_span.sequence;perform subscription_analytics.refresh_owner(subject);return;end if;
  if open_span.ends_at is null or open_span.ends_at>observed then update subscription_analytics.spans set ends_at=greatest(starts_at,observed),ended_kind='OBSERVED_END' where grant_ref=grant_ref_arg and sequence=open_span.sequence;end if;
 end if;
 if eligible then
  start_ref:=greatest(observed,member.starts_at);select coalesce(max(sequence),0)+1 into next_seq from subscription_analytics.spans where grant_ref=grant_ref_arg;
  insert into subscription_analytics.spans values(grant_ref_arg,next_seq,subject,member.classification,start_ref,member.expires_at,'EXPIRY',baseline_ref);
  if not baseline_ref and member.classification='YEAR_ONE_PROMOTIONAL' then perform subscription_analytics.observe('promotion:'||grant_ref_arg,'PROMOTION_ACCESS_OBSERVED',member.classification,subject,observed);end if;
 end if;
 perform subscription_analytics.refresh_owner(subject);
end$$;
create function subscription_analytics.source() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare p record;o record;ref uuid;begin
 if tg_table_name='membership_provenance' then ref:=case when tg_op='DELETE' then old.grant_id else new.grant_id end;perform subscription_analytics.membership(ref,false);
 elsif tg_table_name='subscription_replaced_tokens' then
  perform subscription_analytics.observe('replacement:'||encode(sha256(convert_to(new.token_hash||':'||new.replacement_hash,'UTF8')),'hex'),'REPLACEMENT_OBSERVED','UNKNOWN',new.user_id,clock_timestamp());
 elsif tg_table_name='subscription_events' then
  if new.order_id is not null and new.event_type in('cancelled','revoked') then
   if current_user='castly_api' and (current_setting('castly.subscription_verified',true) is distinct from 'yes' or not exists(select 1 from public.subscription_orders where id=new.order_id and user_id=new.user_id and state=new.event_type)) then raise insufficient_privilege using message='Verified lifecycle source required';end if;
   perform subscription_analytics.observe(case new.event_type when 'cancelled' then 'cancel:' else 'revoke:' end||new.order_id||':'||new.event_key,case new.event_type when 'cancelled' then 'CANCELLATION_OBSERVED' else 'REVOCATION_OBSERVED' end,'UNKNOWN',new.user_id,new.created_at);
  end if;
 elsif tg_table_name='processing_events' and new.event='RENEWAL' then
  select * into p from billing_private.processing where id=new.operation_id;select user_id,provider_order_id,expires_at into o from public.subscription_orders where token_hash=p.provider_ref;
  if o.provider_order_id is not null and o.expires_at is not null and new.code='VERIFIED_PERIOD_EXTENSION' then perform subscription_analytics.observe('renew:'||encode(sha256(convert_to(p.provider_ref||':'||o.provider_order_id||':'||extract(epoch from o.expires_at)::text,'UTF8')),'hex'),'RENEWAL_OBSERVED','UNKNOWN',o.user_id,new.occurred_at);end if;
 end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
create trigger subscription_history after insert or update or delete on billing_private.membership_provenance for each row execute function subscription_analytics.source();
create trigger subscription_history after insert on private.subscription_replaced_tokens for each row execute function subscription_analytics.source();
create trigger subscription_history after insert on public.subscription_events for each row execute function subscription_analytics.source();
create trigger subscription_history after insert on billing_private.processing_events for each row execute function subscription_analytics.source();
revoke all on all functions in schema subscription_analytics from public,anon,authenticated,castly_api;
grant execute on function subscription_analytics.observe(text,text,text,uuid,timestamptz),subscription_analytics.refresh_owner(uuid),subscription_analytics.membership(uuid,boolean) to castly_api;
-- Installation captures only a baseline and actual retained observation timestamps, never guessed earlier access.
do $$declare r record;begin
 for r in select grant_id from billing_private.membership_provenance order by user_id,grant_id loop perform subscription_analytics.membership(r.grant_id,true);end loop;
 for r in select * from public.subscription_events where order_id is not null and event_type in('cancelled','revoked') order by created_at,id loop perform subscription_analytics.observe(case r.event_type when 'cancelled' then 'cancel:' else 'revoke:' end||r.order_id||':'||r.event_key,case r.event_type when 'cancelled' then 'CANCELLATION_OBSERVED' else 'REVOCATION_OBSERVED' end,'UNKNOWN',r.user_id,r.created_at);end loop;
 for r in select e.*,p.subject_user from billing_private.processing_events e join billing_private.processing p on p.id=e.operation_id where e.event in('RENEWAL','REPLACEMENT') and p.subject_user is not null order by e.occurred_at,e.id loop perform subscription_analytics.observe('marker:'||r.id,case r.event when 'RENEWAL' then 'RENEWAL_MARKER_OBSERVED' else 'REPLACEMENT_MARKER_OBSERVED' end,'UNKNOWN',r.subject_user,r.occurred_at);end loop;
end$$;
commit;
