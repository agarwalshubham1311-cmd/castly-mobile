-- Current source validity inventory, not historical usage, subscribers or revenue.
begin;
create schema inventory_private;
revoke all on schema inventory_private from public,anon,authenticated;
grant usage on schema inventory_private to castly_api;
create function inventory_private.permission(metric text) returns text language plpgsql immutable security invoker set search_path=pg_catalog as $$begin
 if metric in('effectively_verified_talent','accounts.total','accounts.client','accounts.talent','accounts.unselected','published_talent') then return 'analytics.read';end if;
 if metric in('active_creator_access','membership.YEAR_ONE_PROMOTIONAL','membership.LEGACY','membership.UNKNOWN') then return 'finance.read';end if;
 raise invalid_parameter_value using message='Unknown reviewed inventory metric';end$$;
create table inventory_private.points(kind text not null,source_id uuid not null,metric text not null,slot integer not null,starts bigint not null,ends bigint,
 primary key(kind,source_id,metric,slot),check(starts between 0 and 68719476735),check(ends is null or ends between starts and 68719476735));
create table inventory_private.cells(metric text not null,shard integer not null check(shard between 0 and 15),node bigint not null check(node between 0 and 68719476736),value bigint not null,updated_at timestamptz not null default clock_timestamp(),primary key(metric,shard,node));
-- Prefix reads constrain metric/node across all sixteen shards. Keep value unindexed for HOT updates.
create index inventory_prefix_read on inventory_private.cells(metric,node,shard);
alter table inventory_private.points enable row level security;
alter table inventory_private.cells enable row level security;
revoke all on inventory_private.points,inventory_private.cells from public,anon,authenticated;
grant select,insert,delete on inventory_private.points to castly_api;
grant select,insert on inventory_private.cells to castly_api;
grant update(value,updated_at) on inventory_private.cells to castly_api;
create policy points_read on inventory_private.points for select to castly_api using(pg_trigger_depth()>0);
create policy points_append on inventory_private.points for insert to castly_api with check(pg_trigger_depth()>0);
create policy points_remove on inventory_private.points for delete to castly_api using(pg_trigger_depth()>0);
create policy cells_read on inventory_private.cells for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission(inventory_private.permission(metric)));
create policy cells_append on inventory_private.cells for insert to castly_api with check(pg_trigger_depth()>0);
create policy cells_update on inventory_private.cells for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert or delete on inventory_private.points for each row execute function private.admin_read_model_guard();
create trigger source_only before insert or update on inventory_private.cells for each row execute function private.admin_read_model_guard();
create function inventory_private.project(kind_ref text,ref uuid,following jsonb) returns void language plpgsql security invoker set search_path=pg_catalog as $$
 declare shard_ref integer;change record;prior jsonb;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Inventory source required';end if;
 perform pg_advisory_xact_lock(hashtextextended('inventory:'||ref,73413));
 select coalesce(jsonb_agg(jsonb_build_object('metric',metric,'slot',slot,'starts',starts,'ends',ends) order by metric,slot),'[]'::jsonb) into prior from inventory_private.points where kind=kind_ref and source_id=ref;
 if prior=following then return;end if;
 shard_ref:=mod(int8and(hashtextextended(ref::text,73413),9223372036854775807),16)::integer;
 for change in with recursive edges(metric,pos,delta) as(
  select metric,case when starts=0 then 0 else starts+1 end,-1 from inventory_private.points where kind=kind_ref and source_id=ref
  union all select metric,ends+1,1 from inventory_private.points where kind=kind_ref and source_id=ref and ends is not null
  union all select x.metric,case when x.starts=0 then 0 else x.starts+1 end,1 from jsonb_to_recordset(following) x(metric text,slot integer,starts bigint,ends bigint)
  union all select x.metric,x.ends+1,-1 from jsonb_to_recordset(following) x(metric text,slot integer,starts bigint,ends bigint) where x.ends is not null
 ),paths(metric,pos,delta) as(select * from edges union all select metric,pos+(pos&(-pos)),delta from paths where pos>0 and pos+(pos&(-pos))<=68719476736)
 select metric,pos,sum(delta)::bigint delta from paths group by metric,pos having sum(delta)<>0 order by metric,pos loop
  perform inventory_private.permission(change.metric);
  if change.pos not between 0 and 68719476736 then raise check_violation using message='Inventory epoch outside supported range';end if;
  insert into inventory_private.cells(metric,shard,node,value) values(change.metric,shard_ref,change.pos,change.delta)
  on conflict(metric,shard,node) do update set value=cells.value+excluded.value,updated_at=clock_timestamp();
 end loop;
 delete from inventory_private.points where kind=kind_ref and source_id=ref;
 insert into inventory_private.points(kind,source_id,metric,slot,starts,ends) select kind_ref,ref,x.metric,x.slot,x.starts,x.ends from jsonb_to_recordset(following) x(metric text,slot integer,starts bigint,ends bigint);
end$$;
create function inventory_private.refresh_verification(ref uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare facts jsonb;expiry timestamptz;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Verification inventory source required';end if;
 perform pg_advisory_xact_lock(hashtextextended('inventory:'||ref,73413));
 select least(v.expires_at,b.verified_until) into expiry from admin_private.talent_summaries t join admin_private.badge_summaries b using(user_id) join admin_private.verification_summaries v using(user_id)
 where t.user_id=ref and v.status='VERIFIED' and b.portfolio_reviewed and b.facts_digest=t.facts_digest;
 facts:=case when expiry is not null then jsonb_build_array(jsonb_build_object('metric','effectively_verified_talent','slot',1,'starts',0,'ends',case when isfinite(expiry) and extract(epoch from expiry)<68719476735 then greatest(0,ceil(extract(epoch from expiry))::bigint) end)) else '[]'::jsonb end;
 perform inventory_private.project('verification',ref,facts);end$$;
create index membership_inventory_owner on billing_private.membership_provenance(user_id,classification,starts_at,grant_id) where revoked_at is null;
create function inventory_private.refresh_access(ref uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare facts jsonb;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Access inventory source required';end if;
 perform pg_advisory_xact_lock(hashtextextended('inventory:'||ref,73413));
 with source as materialized(select classification,tstzrange(starts_at,expires_at,'[)') as validity from billing_private.membership_provenance where user_id=ref and entitlement='creator_pro' and revoked_at is null and (expires_at is null or expires_at>starts_at)),
 merged as(select 'active_creator_access' as metric,range_agg(validity) as periods from source union all select 'membership.'||classification,range_agg(validity) from source where classification in('YEAR_ONE_PROMOTIONAL','LEGACY','UNKNOWN') group by classification),
 ranges as(select metric,unnest(periods) as validity from merged),
 points as(select metric,row_number() over(partition by metric order by lower(validity),upper(validity))::integer as slot,
 greatest(0,ceil(extract(epoch from lower(validity)))::bigint) as starts,case when not upper_inf(validity) and isfinite(upper(validity)) and extract(epoch from upper(validity))<68719476735 then greatest(0,ceil(extract(epoch from upper(validity)))::bigint) end as ends from ranges where extract(epoch from lower(validity))<68719476735)
 select coalesce(jsonb_agg(jsonb_build_object('metric',metric,'slot',slot,'starts',starts,'ends',ends) order by metric,slot),'[]'::jsonb) into facts from points;
 perform inventory_private.project('access',ref,facts);end$$;
create function inventory_private.refresh_account(ref uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare facts jsonb;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Account inventory source required';end if;
 select jsonb_build_array(jsonb_build_object('metric','accounts.total','slot',1,'starts',0,'ends',null),jsonb_build_object('metric','accounts.'||coalesce(primary_role,'unselected'),'slot',1,'starts',0,'ends',null)) into facts from admin_private.user_directory where user_id=ref;
 select coalesce(jsonb_agg(x order by x->>'metric',(x->>'slot')::integer),'[]'::jsonb) into facts from jsonb_array_elements(coalesce(facts,'[]'::jsonb)) x;
 perform inventory_private.project('account',ref,facts);end$$;
create function inventory_private.refresh_publication(ref uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare facts jsonb;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Publication inventory source required';end if;
 select case when published then '[{"metric":"published_talent","slot":1,"starts":0,"ends":null}]'::jsonb else '[]'::jsonb end into facts from admin_private.talent_summaries where user_id=ref;
 perform inventory_private.project('publication',ref,coalesce(facts,'[]'::jsonb));end$$;
create function inventory_private.source() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare ref uuid;begin
 ref:=case when tg_op='DELETE' then old.user_id else new.user_id end;
 if tg_table_name='membership_provenance' then
  if tg_op='UPDATE' and old.user_id<>new.user_id then perform inventory_private.refresh_access(old.user_id);end if;
  perform inventory_private.refresh_access(ref);
 elsif tg_table_name='user_directory' then perform inventory_private.refresh_account(ref);
 else perform inventory_private.refresh_verification(ref);if tg_table_name='talent_summaries' then perform inventory_private.refresh_publication(ref);end if;end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
create trigger current_inventory after insert or update or delete on admin_private.user_directory for each row execute function inventory_private.source();
create trigger current_inventory after insert or update or delete on admin_private.talent_summaries for each row execute function inventory_private.source();
create trigger current_inventory after insert or update or delete on admin_private.badge_summaries for each row execute function inventory_private.source();
create trigger current_inventory after insert or update or delete on admin_private.verification_summaries for each row execute function inventory_private.source();
create trigger current_inventory after insert or update or delete on billing_private.membership_provenance for each row execute function inventory_private.source();
create function inventory_private.current_count(metric_ref text,at_time timestamptz) returns bigint language plpgsql stable security invoker set search_path=pg_catalog as $$declare n bigint;total bigint;begin
 if pg_trigger_depth()=0 and not private.admin_permission(inventory_private.permission(metric_ref)) then raise insufficient_privilege using message='Inventory purpose permission required';end if;
 n:=least(68719476736,greatest(1,floor(extract(epoch from at_time))::bigint+1));
 with recursive path(pos) as(select n union all select pos-(pos&(-pos)) from path where pos-(pos&(-pos))>0)
 select coalesce(sum(c.value),0)::bigint into total from (select pos from path union all select 0) p join inventory_private.cells c on c.metric=metric_ref and c.node=p.pos;return total;end$$;
revoke all on all functions in schema inventory_private from public,anon,authenticated,castly_api;
grant execute on function inventory_private.permission(text),inventory_private.project(text,uuid,jsonb),inventory_private.refresh_verification(uuid),inventory_private.refresh_access(uuid),inventory_private.refresh_account(uuid),inventory_private.refresh_publication(uuid),inventory_private.current_count(text,timestamptz) to castly_api;
-- Explicit reviewed installation backfill only. No interactive request or scheduler rebuilds the population.
do $$declare r record;begin
 for r in select user_id from admin_private.user_directory order by user_id loop perform inventory_private.refresh_account(r.user_id);end loop;
 for r in select user_id from admin_private.talent_summaries order by user_id loop perform inventory_private.refresh_verification(r.user_id);perform inventory_private.refresh_publication(r.user_id);end loop;
 for r in select distinct user_id from billing_private.membership_provenance order by user_id loop perform inventory_private.refresh_access(r.user_id);end loop;
end$$;
commit;
