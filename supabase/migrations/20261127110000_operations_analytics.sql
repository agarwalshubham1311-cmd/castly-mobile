-- M7.4 current-state creation-cohort counts, not historical activity or settled revenue.
begin;
insert into admin_private.role_permissions(role,permission) values('SUPER_ADMIN','reports.export'),('ANALYST','reports.export'),('FINANCE_ADMIN','reports.export');
create table admin_private.metric_cells(day date not null,kind text not null,status text not null,value bigint not null check(value>=0),updated_at timestamptz not null default clock_timestamp(),primary key(day,kind,status));
alter table admin_private.metric_cells enable row level security;
revoke all on admin_private.metric_cells from public,anon,authenticated;
grant select,delete on admin_private.metric_cells to castly_api;
grant insert(day,kind,status,value),update(value,updated_at) on admin_private.metric_cells to castly_api;
create policy cells_read on admin_private.metric_cells for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission(case when kind in('subscription','grant') then 'finance.read' else 'analytics.read' end));
create policy cells_insert on admin_private.metric_cells for insert to castly_api with check(pg_trigger_depth()>0);
create policy cells_update on admin_private.metric_cells for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy cells_delete on admin_private.metric_cells for delete to castly_api using(pg_trigger_depth()>0);
create trigger source_only before insert or update or delete on admin_private.metric_cells for each row execute function private.admin_read_model_guard();
create function private.ops_metric_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='UPDATE' and (old.created_at at time zone 'UTC')::date=(new.created_at at time zone 'UTC')::date and old.kind=new.kind and old.status=new.status then return new;end if;
 -- All transactions acquire buckets in the same order when moving between states.
 perform pg_advisory_xact_lock(747411);
 if tg_op in('UPDATE','DELETE') then
  update admin_private.metric_cells set value=value-1,updated_at=clock_timestamp() where day=(old.created_at at time zone 'UTC')::date and kind=old.kind and status=old.status;
 end if;
 if tg_op in('UPDATE','INSERT') then
  insert into admin_private.metric_cells(day,kind,status,value) values((new.created_at at time zone 'UTC')::date,new.kind,new.status,1)
  on conflict(day,kind,status) do update set value=metric_cells.value+1,updated_at=clock_timestamp();
 end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
revoke all on function private.ops_metric_project() from public,anon,authenticated,castly_api;
create trigger metric_project after insert or update or delete on admin_private.ops_records for each row execute function private.ops_metric_project();
-- One reviewed installation backfill; never run from an interactive API or scheduler.
insert into admin_private.metric_cells(day,kind,status,value) select (created_at at time zone 'UTC')::date,kind,status,count(*) from admin_private.ops_records group by 1,2,3;
create table admin_private.report_exports(
 id uuid primary key default gen_random_uuid(),actor_id uuid not null default private.request_user_id(),report text not null check(report in('marketplace','finance','executive','growth','engagement','trust','operations')),
 from_day date not null,until_day date not null,row_count integer not null check(row_count between 0 and 1000),created_at timestamptz not null default clock_timestamp(),expires_at timestamptz not null default clock_timestamp()+interval '5 minutes',
 check(until_day>=from_day and until_day-from_day<=365));
create index report_exports_actor on admin_private.report_exports(actor_id,id);
alter table admin_private.report_exports enable row level security;
revoke all on admin_private.report_exports from public,anon,authenticated;
grant select on admin_private.report_exports to castly_api;
grant insert(report,from_day,until_day,row_count) on admin_private.report_exports to castly_api;
create policy export_read on admin_private.report_exports for select to castly_api using(actor_id=private.request_user_id() and private.admin_permission('reports.export'));
create policy export_append on admin_private.report_exports for insert to castly_api with check(actor_id=private.request_user_id() and private.admin_mfa_recent() and private.admin_permission('reports.export') and private.admin_permission(case when report='finance' then 'finance.read' else 'analytics.read' end));
create function private.report_export_audit() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 insert into admin_private.audit(actor_id,action,target_id,request_id,reason,outcome,ip_fingerprint,agent_family)
 values(private.request_user_id(),'report.exported',new.id,current_setting('request.admin.request_id')::uuid,current_setting('request.admin.reason'),'success',current_setting('request.admin.ip'),current_setting('request.admin.agent'));return new;end$$;
revoke all on function private.report_export_audit() from public,anon,authenticated,castly_api;
create trigger history after insert on admin_private.report_exports for each row execute function private.report_export_audit();
commit;
