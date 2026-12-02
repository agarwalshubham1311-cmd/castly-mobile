begin;
create schema billing_private;
revoke all on schema billing_private from public,anon,authenticated;
grant usage on schema billing_private to castly_api;
create function billing_private.source_actor(subject_ref uuid,kind_ref text,provider_ref text) returns boolean language sql stable security invoker set search_path=pg_catalog as $$
 select current_setting('castly.billing.source',true)='google' and (
 (subject_ref is not distinct from private.request_user_id() and (kind_ref='RTDN' or subject_ref is not null)) or
 (subject_ref is null and kind_ref='RTDN' and exists(select 1 from private.subscription_purchase_owners p where p.token_hash=provider_ref and p.user_id=private.request_user_id())))
$$;
revoke all on function billing_private.source_actor(uuid,text,text) from public,anon,authenticated;
grant execute on function billing_private.source_actor(uuid,text,text) to castly_api;
create table billing_private.processing(
 id uuid primary key,attempt_id uuid not null,request_key text not null unique check(request_key ~ '^[a-f0-9]{64}$'),
 kind text not null check(kind in('VERIFY','RTDN','RECONCILE')),subject_user uuid,
 provider_ref text not null check(provider_ref ~ '^[a-f0-9]{64}$'),payload_digest text not null check(payload_digest ~ '^[a-f0-9]{64}$'),
 state text not null default 'STARTED' check(state in('STARTED','SUCCEEDED','RETRYABLE_FAILURE','TERMINAL_FAILURE','UNCERTAIN')),
 outcome_code text not null default 'PROCESSING' check(outcome_code in('PROCESSING','VERIFIED_PROCESSING','DATABASE_OUTCOME_UNKNOWN','PROVIDER_UNAVAILABLE','SOURCE_INVALID','AUTHORIZATION_DENIED','SOURCE_CONFLICT','INTERNAL_OUTCOME_UNKNOWN')),
 attempts integer not null default 1 check(attempts between 1 and 1000),
 check((state='STARTED' and outcome_code='PROCESSING') or(state='SUCCEEDED' and outcome_code='VERIFIED_PROCESSING') or(state='RETRYABLE_FAILURE' and outcome_code='PROVIDER_UNAVAILABLE') or(state='TERMINAL_FAILURE' and outcome_code in('SOURCE_INVALID','AUTHORIZATION_DENIED','SOURCE_CONFLICT')) or(state='UNCERTAIN' and outcome_code in('DATABASE_OUTCOME_UNKNOWN','INTERNAL_OUTCOME_UNKNOWN'))),
 created_at timestamptz not null default clock_timestamp(),updated_at timestamptz not null default clock_timestamp(),lease_until timestamptz not null default clock_timestamp()+interval '2 minutes');
create index processing_created on billing_private.processing(created_at desc,id desc);
create index processing_kind_created on billing_private.processing(kind,created_at desc,id desc);
create index processing_queue on billing_private.processing(state,created_at,id);
create index processing_kind_queue on billing_private.processing(kind,state,created_at,id);
create index processing_provider on billing_private.processing(provider_ref,created_at,id);
create table billing_private.processing_events(
 id uuid primary key default gen_random_uuid(),operation_id uuid not null references billing_private.processing(id),attempt_id uuid not null,
 event text not null check(event in('STARTED','SUCCEEDED','RETRYABLE_FAILURE','TERMINAL_FAILURE','UNCERTAIN','DUPLICATE','RENEWAL','REPLACEMENT','REVOCATION','REFUND_OBSERVATION')),
 code text not null check(code in('PROCESSING','VERIFIED_PROCESSING','DATABASE_OUTCOME_UNKNOWN','PROVIDER_UNAVAILABLE','SOURCE_INVALID','AUTHORIZATION_DENIED','SOURCE_CONFLICT','INTERNAL_OUTCOME_UNKNOWN','ALREADY_FINAL','SOURCE_EVENT_DUPLICATE','VERIFIED_RELATIONSHIP','VERIFIED_PERIOD_EXTENSION','AUTHENTICATED_PROVIDER_REVOCATION','AUTHENTICATED_VOIDED_PURCHASE')),
 occurred_at timestamptz not null default clock_timestamp());
create index processing_events_timeline on billing_private.processing_events(operation_id,occurred_at,id);
alter table billing_private.processing enable row level security;
alter table billing_private.processing_events enable row level security;
revoke all on billing_private.processing,billing_private.processing_events from public,anon,authenticated;
grant select on billing_private.processing,billing_private.processing_events to castly_api;
grant insert(id,attempt_id,request_key,kind,subject_user,provider_ref,payload_digest),update(state,outcome_code,attempt_id,attempts,subject_user) on billing_private.processing to castly_api;
grant insert(operation_id,attempt_id,event,code) on billing_private.processing_events to castly_api;
create policy processing_read on billing_private.processing for select to castly_api using((select private.admin_permission('finance.read')) or billing_private.source_actor(subject_user,kind,provider_ref));
create policy processing_insert on billing_private.processing for insert to castly_api with check(billing_private.source_actor(subject_user,kind,provider_ref));
create policy processing_update on billing_private.processing for update to castly_api using(billing_private.source_actor(subject_user,kind,provider_ref)) with check(billing_private.source_actor(subject_user,kind,provider_ref));
create policy events_read on billing_private.processing_events for select to castly_api using(private.admin_permission('finance.read') or exists(select 1 from billing_private.processing p where p.id=operation_id and billing_private.source_actor(p.subject_user,p.kind,p.provider_ref)));
create policy events_insert on billing_private.processing_events for insert to castly_api with check(exists(select 1 from billing_private.processing p where p.id=operation_id and p.attempt_id=processing_events.attempt_id and billing_private.source_actor(p.subject_user,p.kind,p.provider_ref)));
create function billing_private.processing_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if new.id::text is distinct from current_setting('castly.billing.operation',true) or new.attempt_id::text is distinct from current_setting('castly.billing.attempt',true) or not coalesce(billing_private.source_actor(new.subject_user,new.kind,new.provider_ref),false) then raise insufficient_privilege using message='Billing processing source required';end if;
 if tg_op='INSERT' then
  new.state:='STARTED';new.outcome_code:='PROCESSING';new.attempts:=1;new.created_at:=clock_timestamp();new.lease_until:=clock_timestamp()+interval '2 minutes';
 else
  if (new.id,new.request_key,new.kind,new.provider_ref,new.payload_digest,new.created_at) is distinct from(old.id,old.request_key,old.kind,old.provider_ref,old.payload_digest,old.created_at) then raise insufficient_privilege using message='Protected billing processing identity';end if;
  if new.subject_user is distinct from old.subject_user and not(old.subject_user is null and new.kind='RTDN' and new.subject_user=private.request_user_id() and exists(select 1 from private.subscription_purchase_owners p where p.token_hash=new.provider_ref and p.user_id=new.subject_user)) then raise insufficient_privilege using message='Protected billing processing subject';end if;
  if new.state='STARTED' then
   if not pg_try_advisory_xact_lock(hashtextextended(new.id::text,7202)) then raise serialization_failure using message='Billing processing is active';end if;
   if old.state in('SUCCEEDED','TERMINAL_FAILURE') or(old.state='STARTED' and old.lease_until>clock_timestamp()) or new.attempt_id=old.attempt_id or new.attempts<>old.attempts+1 then raise serialization_failure using message='Billing processing attempt changed';end if;
   new.outcome_code:='PROCESSING';new.lease_until:=clock_timestamp()+interval '2 minutes';
  elsif old.state<>'STARTED' or new.attempt_id<>old.attempt_id or new.attempts<>old.attempts then raise insufficient_privilege using message='Billing processing outcome transition denied';end if;
 end if;
 new.updated_at:=clock_timestamp();return new;end$$;
revoke all on function billing_private.processing_guard() from public,anon,authenticated,castly_api;
create trigger processing_guard before insert or update on billing_private.processing for each row execute function billing_private.processing_guard();
create function billing_private.event_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if new.operation_id::text is distinct from current_setting('castly.billing.operation',true) or new.attempt_id::text is distinct from current_setting('castly.billing.attempt',true) then raise insufficient_privilege using message='Billing processing attempt required';end if;
 if new.event in('RENEWAL','REPLACEMENT','REVOCATION','REFUND_OBSERVATION') and current_setting('castly.subscription_verified',true) is distinct from 'yes' then raise insufficient_privilege using message='Verified billing source required';end if;
 if new.event in('STARTED','SUCCEEDED','RETRYABLE_FAILURE','TERMINAL_FAILURE','UNCERTAIN') and not exists(select 1 from billing_private.processing p where p.id=new.operation_id and p.state=new.event) then raise insufficient_privilege using message='Billing event does not match recorded outcome';end if;
 new.occurred_at:=clock_timestamp();return new;end$$;
revoke all on function billing_private.event_guard() from public,anon,authenticated,castly_api;
create trigger event_guard before insert on billing_private.processing_events for each row execute function billing_private.event_guard();
-- Counters contain no account or provider identifiers, and cannot be written directly.
create table billing_private.processing_counts(kind text not null,state text not null,shard integer not null check(shard between 0 and 15),value bigint not null check(value>=0),updated_at timestamptz not null default clock_timestamp(),primary key(kind,state,shard));
alter table billing_private.processing_counts enable row level security;
revoke all on billing_private.processing_counts from public,anon,authenticated;
grant select,insert(kind,state,shard,value),update(value,updated_at) on billing_private.processing_counts to castly_api;
create policy counts_read on billing_private.processing_counts for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('finance.read'));
create policy counts_insert on billing_private.processing_counts for insert to castly_api with check(pg_trigger_depth()>0);
create policy counts_update on billing_private.processing_counts for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert or update on billing_private.processing_counts for each row execute function engagement_private.operational_metadata_guard();
create function billing_private.processing_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare shard_ref integer;r record;begin
 shard_ref:=((hashtextextended(new.id::text,7201)&9223372036854775807)%16)::integer;
 if tg_op='UPDATE' and old.state=new.state then return new;end if;
 for r in select state,sum(delta)::bigint as delta from(values(case when tg_op='UPDATE' then old.state end,-1),(new.state,1))v(state,delta) where state is not null group by state having sum(delta)<>0 order by state loop
  if r.delta>0 then insert into billing_private.processing_counts(kind,state,shard,value) values(new.kind,r.state,shard_ref,r.delta) on conflict(kind,state,shard) do update set value=processing_counts.value+excluded.value,updated_at=clock_timestamp();
  else update billing_private.processing_counts set value=value+r.delta,updated_at=clock_timestamp() where kind=new.kind and state=r.state and shard=shard_ref;if not found then raise check_violation using message='Billing counter requires reconciliation';end if;end if;
 end loop;return new;end$$;
revoke all on function billing_private.processing_project() from public,anon,authenticated,castly_api;
create trigger processing_project after insert or update on billing_private.processing for each row execute function billing_private.processing_project();
commit;
