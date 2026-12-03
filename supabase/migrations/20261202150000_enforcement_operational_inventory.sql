-- Effective account inventory and reviewed enforcement queues. No M7.2 enforcement policy changes.
begin;
create function operations_private.enforcement_metric_permission(metric text) returns text language plpgsql immutable security invoker set search_path=pg_catalog as $$begin
 if metric in('active_restrictions','temporary_suspensions','permanent_suspensions') then return 'accounts.read';
 elsif metric in('pending_appeals','overdue_appeals') then return 'accounts.appeals';
 elsif metric='pending_permanent_approvals' then return 'accounts.permanent';end if;
 raise invalid_parameter_value using message='Unknown enforcement inventory metric';end$$;
create table operations_private.enforcement_points(source_kind text not null,source_id uuid not null,metric text not null,starts bigint not null,ends bigint,primary key(source_kind,source_id,metric),check(starts between 0 and 68719476735),check(ends is null or ends between 0 and 68719476735));
create table operations_private.enforcement_cells(metric text not null,shard integer not null check(shard between 0 and 15),node bigint not null check(node between 1 and 68719476736),value bigint not null,updated_at timestamptz not null default clock_timestamp(),primary key(metric,shard,node));
alter table operations_private.enforcement_points enable row level security;
alter table operations_private.enforcement_cells enable row level security;
revoke all on operations_private.enforcement_points,operations_private.enforcement_cells from public,anon,authenticated;
grant select,insert,delete on operations_private.enforcement_points to castly_api;
grant select,insert on operations_private.enforcement_cells to castly_api;
grant update(value,updated_at) on operations_private.enforcement_cells to castly_api;
create policy points_read on operations_private.enforcement_points for select to castly_api using(pg_trigger_depth()>0);
create policy points_insert on operations_private.enforcement_points for insert to castly_api with check(pg_trigger_depth()>0);
create policy points_delete on operations_private.enforcement_points for delete to castly_api using(pg_trigger_depth()>0);
create policy cells_read on operations_private.enforcement_cells for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission(operations_private.enforcement_metric_permission(metric)));
create policy cells_insert on operations_private.enforcement_cells for insert to castly_api with check(pg_trigger_depth()>0);
create policy cells_update on operations_private.enforcement_cells for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert or delete on operations_private.enforcement_points for each row execute function private.admin_read_model_guard();
create trigger source_only before insert or update on operations_private.enforcement_cells for each row execute function private.admin_read_model_guard();
create function operations_private.enforcement_project(kind text,ref uuid,following jsonb) returns void language plpgsql security invoker set search_path=pg_catalog as $$
 declare shard_ref integer;change record;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Enforcement inventory source required';end if;
 perform pg_advisory_xact_lock(hashtextextended(kind||':'||ref,7316));
 shard_ref:=((hashtextextended(ref::text,7316)&9223372036854775807)%16)::integer;
 for change in with recursive edges(metric,pos,delta) as(
  select metric,starts+1,-1 from operations_private.enforcement_points where source_kind=kind and source_id=ref
  union all select metric,ends+1,1 from operations_private.enforcement_points where source_kind=kind and source_id=ref and ends is not null
  union all select x.metric,x.starts+1,1 from jsonb_to_recordset(following) x(metric text,starts bigint,ends bigint)
  union all select x.metric,x.ends+1,-1 from jsonb_to_recordset(following) x(metric text,starts bigint,ends bigint) where x.ends is not null
 ),paths(metric,pos,delta) as(select * from edges union all select metric,pos+(pos&(-pos)),delta from paths where pos+(pos&(-pos))<=68719476736)
 select metric,pos,sum(delta)::bigint delta from paths group by metric,pos having sum(delta)<>0 order by metric,pos loop
  perform operations_private.enforcement_metric_permission(change.metric);
  if change.pos not between 1 and 68719476736 then raise check_violation using message='Enforcement metric epoch outside supported range';end if;
  insert into operations_private.enforcement_cells(metric,shard,node,value) values(change.metric,shard_ref,change.pos,change.delta)
  on conflict(metric,shard,node) do update set value=enforcement_cells.value+excluded.value,updated_at=clock_timestamp();
 end loop;
 delete from operations_private.enforcement_points where source_kind=kind and source_id=ref;
 insert into operations_private.enforcement_points(source_kind,source_id,metric,starts,ends) select kind,ref,x.metric,x.starts,x.ends from jsonb_to_recordset(following) x(metric text,starts bigint,ends bigint);
end$$;
create function operations_private.enforcement_approval(ref uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare facts jsonb;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Enforcement approval source required';end if;
 select case when p.state='PENDING' and p.action='PERMANENT' and p.base_version=a.version and (p.appeal_id is null or exists(select 1 from enforcement_private.appeals x where x.id=p.appeal_id and x.status='UNDER_REVIEW')) then '[{"metric":"pending_permanent_approvals","starts":0}]'::jsonb else '[]'::jsonb end into facts from enforcement_private.proposals p join enforcement_private.accounts a on a.user_id=p.user_id where p.id=ref;
 perform operations_private.enforcement_project('proposal',ref,coalesce(facts,'[]'::jsonb));end$$;
create function operations_private.enforcement_inventory_source() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$
 declare ref uuid;facts jsonb:='[]';expiry bigint;metric text;r record;begin
 if tg_table_name='accounts' then
  ref:=case when tg_op='DELETE' then old.user_id else new.user_id end;
  if tg_op<>'DELETE' and new.state<>'ACTIVE' then
   expiry:=case when new.until_at is not null and isfinite(new.until_at) then greatest(0,ceil(extract(epoch from new.until_at))::bigint) end;
   facts:=jsonb_build_array(jsonb_build_object('metric','active_restrictions','starts',0,'ends',expiry));
   metric:=case new.state when 'TEMPORARILY_SUSPENDED' then 'temporary_suspensions' when 'PERMANENTLY_SUSPENDED' then 'permanent_suspensions' end;
   if metric is not null then facts:=facts||jsonb_build_array(jsonb_build_object('metric',metric,'starts',0,'ends',expiry));end if;
  end if;
  perform operations_private.enforcement_project('account',ref,facts);
  for r in select id from enforcement_private.proposals where user_id=ref and state='PENDING' and action='PERMANENT' order by id loop perform operations_private.enforcement_approval(r.id);end loop;
 elsif tg_table_name='appeals' then
  ref:=case when tg_op='DELETE' then old.id else new.id end;
  if tg_op<>'DELETE' then
   if new.status in('SUBMITTED','UNDER_REVIEW') or new.reopen_evidence is not null then facts:=jsonb_build_array(jsonb_build_object('metric','pending_appeals','starts',0));end if;
   if new.status in('SUBMITTED','UNDER_REVIEW') then facts:=facts||jsonb_build_array(jsonb_build_object('metric','overdue_appeals','starts',greatest(0,ceil(extract(epoch from new.due_at))::bigint)));end if;
  end if;
  perform operations_private.enforcement_project('appeal',ref,facts);
  for r in select id from enforcement_private.proposals where appeal_id=ref and state='PENDING' and action='PERMANENT' order by id loop perform operations_private.enforcement_approval(r.id);end loop;
 else
  ref:=case when tg_op='DELETE' then old.id else new.id end;
  if tg_op='DELETE' then perform operations_private.enforcement_project('proposal',ref,'[]'::jsonb);else perform operations_private.enforcement_approval(ref);end if;
 end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
create index enforcement_pending_permanent_account on enforcement_private.proposals(user_id,id) where state='PENDING' and action='PERMANENT';
create index enforcement_pending_permanent_appeal on enforcement_private.proposals(appeal_id,id) where state='PENDING' and action='PERMANENT';
create trigger operations_inventory after insert or update or delete on enforcement_private.accounts for each row execute function operations_private.enforcement_inventory_source();
create trigger operations_inventory after insert or update or delete on enforcement_private.appeals for each row execute function operations_private.enforcement_inventory_source();
create trigger operations_inventory after insert or update or delete on enforcement_private.proposals for each row execute function operations_private.enforcement_inventory_source();
create function operations_private.enforcement_count(metric_name text,as_of timestamptz) returns bigint language plpgsql stable security invoker set search_path=pg_catalog as $$declare pos bigint;answer bigint:=0;n bigint;begin
 if not private.admin_permission(operations_private.enforcement_metric_permission(metric_name)) then raise insufficient_privilege using message='Scoped enforcement inventory permission required';end if;
 pos:=floor(extract(epoch from as_of))::bigint+1;
 if pos not between 1 and 68719476736 then raise invalid_parameter_value using message='Unsupported inventory observation time';end if;
 while pos>0 loop
  select coalesce(sum(value),0) into n from operations_private.enforcement_cells where metric=metric_name and node=pos;answer:=answer+n;pos:=pos-(pos&(-pos));
 end loop;
 if answer<0 then raise check_violation using message='Enforcement inventory requires reconciliation';end if;return answer;end$$;
revoke all on function operations_private.enforcement_metric_permission(text),operations_private.enforcement_project(text,uuid,jsonb),operations_private.enforcement_approval(uuid),operations_private.enforcement_count(text,timestamptz) from public,anon,authenticated;
grant execute on function operations_private.enforcement_metric_permission(text),operations_private.enforcement_project(text,uuid,jsonb),operations_private.enforcement_approval(uuid),operations_private.enforcement_count(text,timestamptz) to castly_api;
revoke all on function operations_private.enforcement_inventory_source() from public,anon,authenticated,castly_api;
-- One-time local-reviewed current-fact initialization. No historical transitions reconstructed.
do $$declare r record;facts jsonb;expiry bigint;metric text;begin
 for r in select * from enforcement_private.accounts order by user_id loop
  facts:='[]';
  if r.state<>'ACTIVE' then
   expiry:=case when r.until_at is not null and isfinite(r.until_at) then greatest(0,ceil(extract(epoch from r.until_at))::bigint) end;
   facts:=jsonb_build_array(jsonb_build_object('metric','active_restrictions','starts',0,'ends',expiry));
   metric:=case r.state when 'TEMPORARILY_SUSPENDED' then 'temporary_suspensions' when 'PERMANENTLY_SUSPENDED' then 'permanent_suspensions' end;
   if metric is not null then facts:=facts||jsonb_build_array(jsonb_build_object('metric',metric,'starts',0,'ends',expiry));end if;
  end if;
  perform operations_private.enforcement_project('account',r.user_id,facts);
 end loop;
 for r in select * from enforcement_private.appeals order by id loop
  facts:='[]';
  if r.status in('SUBMITTED','UNDER_REVIEW') or r.reopen_evidence is not null then facts:=jsonb_build_array(jsonb_build_object('metric','pending_appeals','starts',0));end if;
  if r.status in('SUBMITTED','UNDER_REVIEW') then facts:=facts||jsonb_build_array(jsonb_build_object('metric','overdue_appeals','starts',greatest(0,ceil(extract(epoch from r.due_at))::bigint)));end if;
  perform operations_private.enforcement_project('appeal',r.id,facts);
 end loop;
 for r in select id from enforcement_private.proposals order by id loop perform operations_private.enforcement_approval(r.id);end loop;
end$$;
commit;
