-- M7.3: purpose-limited oversight, never a participant/financial override.
begin;
insert into admin_private.role_permissions(role,permission) values
 ('SUPER_ADMIN','operations.read'),('SUPER_ADMIN','support.read'),('SUPER_ADMIN','support.manage'),('SUPER_ADMIN','trust.investigate'),
 ('OPERATIONS_ADMIN','operations.read'),('OPERATIONS_ADMIN','support.read'),('OPERATIONS_ADMIN','support.manage'),
 ('SUPPORT_AGENT','support.read'),('SUPPORT_AGENT','support.manage'),('MODERATOR','trust.investigate');
create function private.ops_permission(kind text) returns text language sql immutable security invoker set search_path=pg_catalog as $$
 select case kind when 'booking' then 'bookings.read' when 'dispute' then 'bookings.manage' when 'report' then 'reports.review' when 'subscription' then 'subscriptions.read' when 'grant' then 'subscriptions.read' when 'case' then 'support.read' when 'investigation' then 'trust.investigate' else 'analytics.read' end
$$;
revoke all on function private.ops_permission(text) from public,anon,authenticated;
grant execute on function private.ops_permission(text) to castly_api;
create table admin_private.ops_records(
 kind text not null,id uuid not null,status text not null,category text not null,
 created_at timestamptz not null,scheduled_date date,client_id uuid,talent_id uuid,
 facts jsonb not null default '{}',updated_at timestamptz not null default clock_timestamp(),primary key(kind,id));
create index ops_status_keyset on admin_private.ops_records(kind,status,id);
create index ops_created on admin_private.ops_records(kind,created_at,id);
create index ops_category on admin_private.ops_records(kind,category,id);
create index ops_scheduled on admin_private.ops_records(kind,scheduled_date,id);
create index ops_client on admin_private.ops_records(client_id,kind,id);
create index ops_talent on admin_private.ops_records(talent_id,kind,id);
alter table admin_private.ops_records enable row level security;
revoke all on admin_private.ops_records from public,anon,authenticated;
grant select,delete on admin_private.ops_records to castly_api;
grant insert(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts),update(status,category,created_at,scheduled_date,client_id,talent_id,facts,updated_at) on admin_private.ops_records to castly_api;
create policy ops_read on admin_private.ops_records for select to castly_api using(pg_trigger_depth()>0 or (kind in('booking','dispute','report','subscription','grant','case','investigation') and private.admin_permission(private.ops_permission(kind))));
create policy ops_insert on admin_private.ops_records for insert to castly_api with check(pg_trigger_depth()>0);
create policy ops_update on admin_private.ops_records for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy ops_delete on admin_private.ops_records for delete to castly_api using(pg_trigger_depth()>0);
create trigger source_only before insert or update or delete on admin_private.ops_records for each row execute function private.admin_read_model_guard();
create table admin_private.ops_history(id bigint generated always as identity primary key,kind text not null,resource_id uuid not null,status text not null,occurred_at timestamptz not null default clock_timestamp());
create index ops_history_resource on admin_private.ops_history(kind,resource_id,id);
alter table admin_private.ops_history enable row level security;
revoke all on admin_private.ops_history from public,anon,authenticated;
grant select on admin_private.ops_history to castly_api;
grant insert(kind,resource_id,status) on admin_private.ops_history to castly_api;
grant usage on sequence admin_private.ops_history_id_seq to castly_api;
create policy history_read on admin_private.ops_history for select to castly_api using(kind in('booking','dispute','report','subscription','grant','case','investigation') and private.admin_permission(private.ops_permission(kind)));
create policy history_append on admin_private.ops_history for insert to castly_api with check(pg_trigger_depth()>0);
create trigger source_only before insert on admin_private.ops_history for each row execute function private.admin_read_model_guard();
create function private.ops_history_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='INSERT' or new.status is distinct from old.status then
 insert into admin_private.ops_history(kind,resource_id,status) values(new.kind,new.id,new.status);end if;return new;end$$;
revoke all on function private.ops_history_project() from public,anon,authenticated,castly_api;
create trigger history after insert or update on admin_private.ops_records for each row execute function private.ops_history_project();
create function private.ops_project_booking() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r public.bookings;begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='booking' and id=old.id;return old;end if;
 r:=new;
 insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) values('booking',r.id,r.status::text,r.project_type,r.created_at,r.proposed_date,r.client_id,r.talent_id,jsonb_build_object('project_type',r.project_type))
 on conflict(kind,id) do update set status=excluded.status,created_at=excluded.created_at,category=excluded.category,scheduled_date=excluded.scheduled_date,client_id=excluded.client_id,talent_id=excluded.talent_id,facts=excluded.facts,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_booking() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on public.bookings for each row execute function private.ops_project_booking();
insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) select 'booking',r.id,r.status::text,r.project_type,r.created_at,r.proposed_date,r.client_id,r.talent_id,jsonb_build_object('project_type',r.project_type) from public.bookings r;
create function private.ops_project_dispute() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r public.booking_disputes;begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='dispute' and id=old.id;return old;end if;
 r:=new;
 insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) values('dispute',r.id,r.status,'dispute',r.created_at,null::date,r.owner_id,r.counterparty_id,jsonb_build_object('booking_id',r.booking_id))
 on conflict(kind,id) do update set status=excluded.status,created_at=excluded.created_at,category=excluded.category,scheduled_date=excluded.scheduled_date,client_id=excluded.client_id,talent_id=excluded.talent_id,facts=excluded.facts,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_dispute() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on public.booking_disputes for each row execute function private.ops_project_dispute();
insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) select 'dispute',r.id,r.status,'dispute',r.created_at,null::date,r.owner_id,r.counterparty_id,jsonb_build_object('booking_id',r.booking_id) from public.booking_disputes r;
create function private.ops_project_report() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r public.safety_reports;begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='report' and id=old.id;return old;end if;
 r:=new;
 insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) values('report',r.id,r.status,r.category,r.created_at,null::date,r.reporter_id,r.subject_id,jsonb_build_object('target_kind',r.target_kind,'target_id',r.target_id))
 on conflict(kind,id) do update set status=excluded.status,created_at=excluded.created_at,category=excluded.category,scheduled_date=excluded.scheduled_date,client_id=excluded.client_id,talent_id=excluded.talent_id,facts=excluded.facts,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_report() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on public.safety_reports for each row execute function private.ops_project_report();
insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) select 'report',r.id,r.status,r.category,r.created_at,null::date,r.reporter_id,r.subject_id,jsonb_build_object('target_kind',r.target_kind,'target_id',r.target_id) from public.safety_reports r;
create function private.ops_project_subscription() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r public.subscription_orders;begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='subscription' and id=old.id;return old;end if;
 r:=new;
 insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) values('subscription',r.id,r.state,r.product_id,r.created_at,null::date,r.user_id,null::uuid,jsonb_build_object('expires_at',r.expires_at,'auto_renewing',r.auto_renewing,'acknowledged',r.acknowledged,'provider',r.provider))
 on conflict(kind,id) do update set status=excluded.status,created_at=excluded.created_at,category=excluded.category,scheduled_date=excluded.scheduled_date,client_id=excluded.client_id,talent_id=excluded.talent_id,facts=excluded.facts,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_subscription() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on public.subscription_orders for each row execute function private.ops_project_subscription();
insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) select 'subscription',r.id,r.state,r.product_id,r.created_at,null::date,r.user_id,null::uuid,jsonb_build_object('expires_at',r.expires_at,'auto_renewing',r.auto_renewing,'acknowledged',r.acknowledged,'provider',r.provider) from public.subscription_orders r;
create function private.ops_project_grant() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r public.subscription_grants;begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='grant' and id=old.id;return old;end if;
 r:=new;
 insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) values('grant',r.id,case when r.revoked_at is not null then 'revoked' else 'granted' end,r.source,r.created_at,null::date,r.user_id,null::uuid,jsonb_build_object('entitlement',r.entitlement,'starts_at',r.starts_at,'expires_at',r.expires_at,'revoked_at',r.revoked_at))
 on conflict(kind,id) do update set status=excluded.status,created_at=excluded.created_at,category=excluded.category,scheduled_date=excluded.scheduled_date,client_id=excluded.client_id,talent_id=excluded.talent_id,facts=excluded.facts,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_grant() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on public.subscription_grants for each row execute function private.ops_project_grant();
insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) select 'grant',r.id,case when r.revoked_at is not null then 'revoked' else 'granted' end,r.source,r.created_at,null::date,r.user_id,null::uuid,jsonb_build_object('entitlement',r.entitlement,'starts_at',r.starts_at,'expires_at',r.expires_at,'revoked_at',r.revoked_at) from public.subscription_grants r;
create function private.ops_project_account() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r public.users;begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='account' and id=old.id;return old;end if;
 r:=new;
 insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) values('account',r.id,coalesce(r.primary_role::text,'unselected'),'account',r.created_at,null::date,null::uuid,null::uuid,jsonb_build_object('source','users'))
 on conflict(kind,id) do update set status=excluded.status,created_at=excluded.created_at,category=excluded.category,scheduled_date=excluded.scheduled_date,client_id=excluded.client_id,talent_id=excluded.talent_id,facts=excluded.facts,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_account() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on public.users for each row execute function private.ops_project_account();
insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) select 'account',r.id,coalesce(r.primary_role::text,'unselected'),'account',r.created_at,null::date,null::uuid,null::uuid,jsonb_build_object('source','users') from public.users r;
create function private.ops_project_talent() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r public.talent_profiles;begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='talent' and id=old.id;return old;end if;
 r:=new;
 insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) values('talent',r.id,case when r.published then 'published' else 'unpublished' end,r.category_id,r.created_at,null::date,null::uuid,null::uuid,jsonb_build_object('source','talent_profiles'))
 on conflict(kind,id) do update set status=excluded.status,created_at=excluded.created_at,category=excluded.category,scheduled_date=excluded.scheduled_date,client_id=excluded.client_id,talent_id=excluded.talent_id,facts=excluded.facts,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_talent() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on public.talent_profiles for each row execute function private.ops_project_talent();
insert into admin_private.ops_records(kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts) select 'talent',r.id,case when r.published then 'published' else 'unpublished' end,r.category_id,r.created_at,null::date,null::uuid,null::uuid,jsonb_build_object('source','talent_profiles') from public.talent_profiles r;

-- Confidential operational coordination only. No account/booking/billing mutation authority.
create function private.ops_case_permission(category text,write_access boolean) returns boolean language sql stable security invoker set search_path=pg_catalog as $$
 select private.admin_permission(case when category='investigation' then 'trust.investigate' when write_access then 'support.manage' else 'support.read' end)
$$;
revoke all on function private.ops_case_permission(text,boolean) from public,anon,authenticated;
grant execute on function private.ops_case_permission(text,boolean) to castly_api;
create table admin_private.support_cases(
 id uuid primary key default gen_random_uuid(),request_key uuid not null,created_by uuid not null default private.request_user_id(),
 category text not null check(category in('user','talent','booking','verification','restriction','appeal','subscription','dispute','report','investigation')),
 resource_id uuid not null,request_priority text not null,priority text not null check(priority in('LOW','NORMAL','HIGH','URGENT')),
 status text not null default 'OPEN' check(status in('OPEN','ASSIGNED','IN_PROGRESS','WAITING_FOR_USER','ESCALATED','RESOLVED','CLOSED')),
 assigned_to uuid,version bigint not null default 1,created_at timestamptz not null default clock_timestamp(),updated_at timestamptz not null default clock_timestamp(),
 due_at timestamptz,unique(created_by,request_key));
create index support_keyset on admin_private.support_cases(status,id);
create index support_assignment on admin_private.support_cases(assigned_to,status,id);
create index support_resource on admin_private.support_cases(category,resource_id,id);
create index support_overdue on admin_private.support_cases(due_at,id) where status not in('RESOLVED','CLOSED');
alter table admin_private.support_cases enable row level security;
revoke all on admin_private.support_cases from public,anon,authenticated;
grant select on admin_private.support_cases to castly_api;
grant insert(request_key,category,resource_id,priority),update(priority,status,assigned_to,version) on admin_private.support_cases to castly_api;
create policy case_read on admin_private.support_cases for select to castly_api using(private.ops_case_permission(category,false));
create policy case_create on admin_private.support_cases for insert to castly_api with check(private.ops_case_permission(category,true) and private.admin_mfa_recent());
create policy case_update on admin_private.support_cases for update to castly_api using(private.ops_case_permission(category,true) and private.admin_mfa_recent()) with check(private.ops_case_permission(category,true) and private.admin_mfa_recent());
create table admin_private.case_events(
 id bigint generated always as identity primary key,case_id uuid not null references admin_private.support_cases(id),actor_id uuid not null,
 status text not null,assigned_to uuid,version bigint not null,occurred_at timestamptz not null default clock_timestamp(),unique(case_id,version));
create index case_events_lookup on admin_private.case_events(case_id,id);
alter table admin_private.case_events enable row level security;
revoke all on admin_private.case_events from public,anon,authenticated;
grant select on admin_private.case_events to castly_api;
grant insert(case_id,actor_id,status,assigned_to,version) on admin_private.case_events to castly_api;
grant usage on sequence admin_private.case_events_id_seq to castly_api;
create policy case_event_read on admin_private.case_events for select to castly_api using(exists(select 1 from admin_private.support_cases c where c.id=case_id));
create policy case_event_append on admin_private.case_events for insert to castly_api with check(pg_trigger_depth()>0);
create trigger source_only before insert on admin_private.case_events for each row execute function private.admin_read_model_guard();
create table admin_private.case_notes(
 id uuid primary key default gen_random_uuid(),case_id uuid not null references admin_private.support_cases(id),actor_id uuid not null default private.request_user_id(),
 request_key uuid not null,note text not null check(length(trim(note)) between 3 and 2000),created_at timestamptz not null default clock_timestamp(),unique(actor_id,request_key));
create index case_notes_lookup on admin_private.case_notes(case_id,created_at,id);
alter table admin_private.case_notes enable row level security;
revoke all on admin_private.case_notes from public,anon,authenticated;
grant select on admin_private.case_notes to castly_api;
grant insert(case_id,request_key,note) on admin_private.case_notes to castly_api;
create policy note_read on admin_private.case_notes for select to castly_api using(exists(select 1 from admin_private.support_cases c where c.id=case_id));
create policy note_append on admin_private.case_notes for insert to castly_api with check(private.admin_mfa_recent() and actor_id=private.request_user_id() and exists(select 1 from admin_private.support_cases c where c.id=case_id and private.ops_case_permission(c.category,true)));
create function private.support_case_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare allowed boolean;begin
 if tg_op='INSERT' then
  new.request_priority:=new.priority;
  if new.category in('booking','dispute','report','subscription') then
   if not exists(select 1 from admin_private.ops_records where kind=new.category and id=new.resource_id and private.admin_permission(private.ops_permission(kind))) then raise insufficient_privilege using message='Reviewable case reference required';end if;
  elsif new.category in('user','talent') then
   if not private.admin_permission('users.read') or not exists(select 1 from admin_private.user_directory where user_id=new.resource_id) then raise insufficient_privilege using message='Reviewable account required';end if;
  elsif new.category='verification' then
   if not private.admin_permission('users.read') or not exists(select 1 from admin_private.verification_summaries where request_id=new.resource_id) then raise insufficient_privilege using message='Reviewable verification required';end if;
  elsif new.category='restriction' then
   if not private.admin_permission('accounts.read') or not exists(select 1 from enforcement_private.decisions where id=new.resource_id) then raise insufficient_privilege using message='Reviewable restriction required';end if;
  elsif new.category='appeal' then
   if not private.admin_permission('accounts.appeals') or not exists(select 1 from enforcement_private.appeals where id=new.resource_id) then raise insufficient_privilege using message='Reviewable appeal required';end if;
  elsif new.category='investigation' then
   if not private.admin_permission('trust.investigate') or not private.admin_permission('reports.review') or not exists(select 1 from admin_private.ops_records where kind='report' and id=new.resource_id) then raise insufficient_privilege using message='Investigation requires an existing reported allegation';end if;
  else raise check_violation using message='Case reference contract not installed';end if;
 end if;
 if tg_op='UPDATE' then
  if new.version<>old.version+1 then raise exception 'Stale case version' using errcode='40001';end if;
  allowed:=new.status=old.status or (old.status,new.status) in
   (('OPEN','ASSIGNED'),('OPEN','ESCALATED'),('ASSIGNED','IN_PROGRESS'),('ASSIGNED','ESCALATED'),('IN_PROGRESS','WAITING_FOR_USER'),('IN_PROGRESS','ESCALATED'),('IN_PROGRESS','RESOLVED'),('WAITING_FOR_USER','IN_PROGRESS'),('WAITING_FOR_USER','ESCALATED'),('ESCALATED','IN_PROGRESS'),('ESCALATED','RESOLVED'),('RESOLVED','CLOSED'),('RESOLVED','IN_PROGRESS'),('CLOSED','IN_PROGRESS'));
  if not allowed then raise check_violation using message='Unsupported case transition';end if;
 end if;
 if new.status not in('OPEN','ESCALATED') and new.assigned_to is null then raise check_violation using message='Assignment required';end if;
 if new.assigned_to is not null then
  if not pg_try_advisory_xact_lock(hashtextextended('admin:'||new.assigned_to,0)) then raise exception 'Assignment authority is changing; reload and retry' using errcode='40001';end if;
  if not exists(select 1 from admin_private.authorizations a join admin_private.role_permissions p on p.role=any(a.roles) where a.user_id=new.assigned_to and a.state='active' and p.permission=case when new.category='investigation' then 'trust.investigate' else 'support.manage' end) then raise insufficient_privilege using message='Active support administrator required';end if;
 end if;
 new.updated_at=clock_timestamp();return new;end$$;
revoke all on function private.support_case_guard() from public,anon,authenticated,castly_api;
create trigger guard before insert or update on admin_private.support_cases for each row execute function private.support_case_guard();
create function private.support_case_changed() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 insert into admin_private.case_events(case_id,actor_id,status,assigned_to,version) values(new.id,private.request_user_id(),new.status,new.assigned_to,new.version);
 insert into admin_private.audit(actor_id,action,target_id,request_id,reason,outcome,ip_fingerprint,agent_family)
 values(private.request_user_id(),case when tg_table_name='case_notes' then 'support.note.appended' else 'support.case.changed' end,new.id,current_setting('request.admin.request_id')::uuid,current_setting('request.admin.reason'),'success',current_setting('request.admin.ip'),current_setting('request.admin.agent'));
 return new;end$$;
revoke all on function private.support_case_changed() from public,anon,authenticated,castly_api;
create trigger history after insert or update on admin_private.support_cases for each row execute function private.support_case_changed();
create function private.support_note_audit() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 insert into admin_private.audit(actor_id,action,target_id,request_id,reason,outcome,ip_fingerprint,agent_family) values(private.request_user_id(),'support.note.appended',new.case_id,current_setting('request.admin.request_id')::uuid,current_setting('request.admin.reason'),'success',current_setting('request.admin.ip'),current_setting('request.admin.agent'));return new;end$$;
revoke all on function private.support_note_audit() from public,anon,authenticated,castly_api;
create trigger history after insert on admin_private.case_notes for each row execute function private.support_note_audit();
-- Constant-size live operational counters: request paths never COUNT source rows.
create table admin_private.ops_totals(kind text not null,status text not null,value bigint not null check(value>=0),updated_at timestamptz not null default clock_timestamp(),primary key(kind,status));
alter table admin_private.ops_totals enable row level security;
revoke all on admin_private.ops_totals from public,anon,authenticated;
grant select on admin_private.ops_totals to castly_api;
grant insert(kind,status,value),update(value,updated_at) on admin_private.ops_totals to castly_api;
create policy totals_read on admin_private.ops_totals for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission(private.ops_permission(kind)));
create policy totals_insert on admin_private.ops_totals for insert to castly_api with check(pg_trigger_depth()>0);
create policy totals_update on admin_private.ops_totals for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert or update on admin_private.ops_totals for each row execute function private.admin_read_model_guard();
create function private.ops_totals_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='UPDATE' and old.kind=new.kind and old.status=new.status then return new;end if;
 perform pg_advisory_xact_lock(hashtextextended('ops-totals:'||case when tg_op='DELETE' then old.kind else new.kind end,7473));
 if tg_op in('DELETE','UPDATE') then update admin_private.ops_totals set value=value-1,updated_at=clock_timestamp() where kind=old.kind and status=old.status;end if;
 if tg_op in('INSERT','UPDATE') then insert into admin_private.ops_totals(kind,status,value) values(new.kind,new.status,1) on conflict(kind,status) do update set value=ops_totals.value+1,updated_at=clock_timestamp();end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
revoke all on function private.ops_totals_project() from public,anon,authenticated,castly_api;
create trigger live_totals after insert or update or delete on admin_private.ops_records for each row execute function private.ops_totals_project();
insert into admin_private.ops_totals(kind,status,value) select kind,status,count(*) from admin_private.ops_records group by kind,status;
create function private.ops_project_case() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare k text;begin
 k:=case when new.category='investigation' then 'investigation' else 'case' end;
 insert into admin_private.ops_records(kind,id,status,category,created_at,facts) values(k,new.id,new.status,new.category,new.created_at,jsonb_build_object('resource_id',new.resource_id,'priority',new.priority,'assigned',new.assigned_to is not null))
 on conflict(kind,id) do update set status=excluded.status,facts=excluded.facts,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_case() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update on admin_private.support_cases for each row execute function private.ops_project_case();

create function private.ops_project_verification() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='verification' and id=old.id;return old;end if;
 insert into admin_private.ops_records(kind,id,status,category,created_at,facts) values('verification',new.id,new.status,'verification',new.submitted_at,'{}') on conflict(kind,id) do update set status=excluded.status,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_verification() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on public.verification_requests for each row execute function private.ops_project_verification();
insert into admin_private.ops_records(kind,id,status,category,created_at,facts) select 'verification',id,status,'verification',submitted_at,'{}' from public.verification_requests;

create function private.ops_project_appeal() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='appeal' and id=old.id;return old;end if;
 insert into admin_private.ops_records(kind,id,status,category,created_at,facts) values('appeal',new.id,new.status,'appeal',new.submitted_at,'{}') on conflict(kind,id) do update set status=excluded.status,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_appeal() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on enforcement_private.appeals for each row execute function private.ops_project_appeal();
insert into admin_private.ops_records(kind,id,status,category,created_at,facts) select 'appeal',id,status,'appeal',submitted_at,'{}' from enforcement_private.appeals;

create function private.ops_project_restriction() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='restriction' and id=old.id;return old;end if;
 insert into admin_private.ops_records(kind,id,status,category,created_at,facts) values('restriction',new.id,new.state,'restriction',new.notified_at,'{}') on conflict(kind,id) do update set status=excluded.status,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_restriction() from public,anon,authenticated,castly_api;
create trigger m73_project after insert or update or delete on enforcement_private.decisions for each row execute function private.ops_project_restriction();
insert into admin_private.ops_records(kind,id,status,category,created_at,facts) select 'restriction',id,state,'restriction',notified_at,'{}' from enforcement_private.decisions;

create unique index ops_verification_reference on admin_private.verification_summaries(request_id);
create index support_resource_reference on admin_private.support_cases(resource_id,id);
create index support_case_cursor on admin_private.support_cases(id) where category<>'investigation';
create index support_investigation_cursor on admin_private.support_cases(id) where category='investigation';
create index support_case_status_cursor on admin_private.support_cases(status,id) where category<>'investigation';
create index support_investigation_status_cursor on admin_private.support_cases(status,id) where category='investigation';
commit;
