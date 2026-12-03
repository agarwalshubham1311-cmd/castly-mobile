begin;
-- Finance case coordination never authorizes a provider replay, access override or refund.
insert into admin_private.role_permissions(role,permission) values('SUPER_ADMIN','billing.manage'),('FINANCE_ADMIN','billing.manage');
alter table admin_private.support_cases drop constraint support_cases_category_check;
alter table admin_private.support_cases add constraint support_cases_category_check check(category in('user','talent','booking','verification','restriction','appeal','subscription','dispute','report','investigation','billing'));
create unique index billing_one_active_case on admin_private.support_cases(resource_id) where category='billing' and status not in('RESOLVED','CLOSED');
create index billing_case_queue on admin_private.support_cases(status,created_at,id) where category='billing';
alter table support_private.case_access add column access_scope text not null default 'SUPPORT' check(access_scope in('SUPPORT','TRUST','BILLING'));
update support_private.case_access set access_scope='TRUST' where confidential;
grant insert(access_scope),update(access_scope) on support_private.case_access to castly_api;
alter policy access_read on support_private.case_access using(pg_trigger_depth()>0 or
 (access_scope='SUPPORT' and (owner_id=private.request_user_id() or private.admin_permission('support.read') or private.admin_permission('privacy.read'))) or
 (access_scope='TRUST' and private.admin_permission('trust.investigate')) or
 (access_scope='BILLING' and private.admin_permission('finance.read')));
alter policy clock_event_read on support_private.clock_events using((private.admin_permission('support.read') or private.admin_permission('trust.investigate') or private.admin_permission('finance.read')) and exists(select 1 from support_private.case_access a where a.case_id=clock_events.case_id));


create or replace function private.ops_case_permission(category text,write_access boolean) returns boolean language sql stable security invoker set search_path=pg_catalog as $$
 select private.admin_permission(case when category='billing' then case when write_access then 'billing.manage' else 'finance.read' end when category='investigation' then 'trust.investigate' when write_access then 'support.manage' else 'support.read' end) and (category<>'billing' or private.admin_permission('finance.read'))
$$;

create or replace function private.support_case_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare allowed boolean;begin
 if tg_op='INSERT' then
  new.request_priority:=new.priority;
  if new.category='billing' then
   if not private.admin_permission('finance.read') or not exists(select 1 from billing_private.processing where id=new.resource_id) then raise insufficient_privilege using message='Reviewable billing source required';end if;
  elsif new.category in('booking','dispute','report','subscription') then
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
 if new.category='billing' and new.status='WAITING_FOR_USER' then raise check_violation using message='Internal billing cases have no participant reply channel';end if;
 if new.status not in('OPEN','ESCALATED') and new.assigned_to is null then raise check_violation using message='Assignment required';end if;
 if new.assigned_to is not null then
  if not pg_try_advisory_xact_lock(hashtextextended('admin:'||new.assigned_to,0)) then raise exception 'Assignment authority is changing; reload and retry' using errcode='40001';end if;
  if not exists(select 1 from admin_private.authorizations a join admin_private.role_permissions p on p.role=any(a.roles) where a.user_id=new.assigned_to and a.state='active' and p.permission=case when new.category='billing' then 'billing.manage' when new.category='investigation' then 'trust.investigate' else 'support.manage' end) then raise insufficient_privilege using message='Active support administrator required';end if;
  if new.category='billing' and not exists(select 1 from admin_private.authorizations a join admin_private.role_permissions p on p.role=any(a.roles) where a.user_id=new.assigned_to and a.state='active' and p.permission='finance.read') then raise insufficient_privilege using message='Active finance administrator required';end if;
 end if;
 new.updated_at=clock_timestamp();return new;end$$;

create or replace function support_private.project_case() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$
 declare clockrow support_private.case_clock;policy support_private.policy_versions;idx integer;now_at timestamptz:=clock_timestamp();elapsed numeric;
 begin
 perform support_private.lock_case(new.id);
 select * into policy from support_private.policy_versions order by version desc limit 1;
 idx:=case new.priority when 'URGENT' then 1 when 'HIGH' then 2 when 'NORMAL' then 3 else 4 end;
 if tg_op='INSERT' then
  insert into support_private.case_access(case_id,owner_id,assigned_to,confidential,access_scope) values(new.id,case when new.category in('user','talent') then new.resource_id else null end,new.assigned_to,new.category in('investigation','billing'),case new.category when 'billing' then 'BILLING' when 'investigation' then 'TRUST' else 'SUPPORT' end);
  insert into support_private.case_clock(case_id,history_complete,policy_version,priority,status,started_at,first_target_seconds,resolution_target_seconds) values(new.id,new.status='OPEN',policy.version,'P'||(idx-1),new.status,new.created_at,policy.first_response_seconds[idx],policy.resolution_seconds[idx]);
 else
  select * into strict clockrow from support_private.case_clock where case_id=new.id for update;
  elapsed:=extract(epoch from(coalesce(clockrow.resolved_at,now_at)-clockrow.started_at))-clockrow.paused_seconds-case when clockrow.paused_at is not null then extract(epoch from(now_at-clockrow.paused_at)) else 0 end;
  if new.status='WAITING_FOR_USER' and old.status<>new.status then
   if clockrow.last_information_request_at is null then raise check_violation using message='A genuine participant-visible information request is required before pausing';end if;
   clockrow.paused_at:=now_at;
  elsif old.status='WAITING_FOR_USER' and new.status<>old.status and clockrow.paused_at is not null then
   clockrow.paused_seconds:=clockrow.paused_seconds+extract(epoch from(now_at-clockrow.paused_at));clockrow.paused_at:=null;
  end if;
  update support_private.case_access set assigned_to=new.assigned_to where case_id=new.id;
  update support_private.case_clock set
   first_breach=first_breach or (history_complete and new.category not in('investigation','billing') and extract(epoch from(coalesce(first_response_at,resolved_at,now_at)-started_at))>first_target_seconds),
   resolution_breach=resolution_breach or (history_complete and elapsed>resolution_target_seconds),
   paused_at=clockrow.paused_at,paused_seconds=clockrow.paused_seconds,
   resolved_at=case when new.status in('RESOLVED','CLOSED') then coalesce(resolved_at,now_at) else null end,
   closed_at=case when new.status='CLOSED' then coalesce(closed_at,now_at) else null end,
   policy_version=case when old.priority<>new.priority then policy.version else policy_version end,
   first_target_seconds=case when old.priority<>new.priority then policy.first_response_seconds[idx] else first_target_seconds end,
   resolution_target_seconds=case when old.priority<>new.priority then policy.resolution_seconds[idx] else resolution_target_seconds end,
   priority='P'||(idx-1),status=new.status,updated_at=now_at where case_id=new.id;
 end if;
 insert into support_private.clock_events(case_id,event,actor_id,priority,status,paused_seconds,first_breach,resolution_breach)
 select case_id,'case.'||lower(new.status),private.request_user_id(),priority,status,paused_seconds,first_breach,resolution_breach from support_private.case_clock where case_id=new.id;
 return new;end$$;

create or replace function private.ops_permission(kind text) returns text language sql immutable security invoker set search_path=pg_catalog as $$
 select case kind when 'billing_case' then 'finance.read' when 'booking' then 'bookings.read' when 'dispute' then 'bookings.manage' when 'report' then 'reports.review' when 'subscription' then 'subscriptions.read' when 'grant' then 'subscriptions.read' when 'case' then 'support.read' when 'investigation' then 'trust.investigate' else 'analytics.read' end
$$;

create or replace function private.ops_project_case() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare k text;begin
 k:=case when new.category='billing' then 'billing_case' when new.category='investigation' then 'investigation' else 'case' end;
 insert into admin_private.ops_records(kind,id,status,category,created_at,facts) values(k,new.id,new.status,new.category,new.created_at,jsonb_build_object('resource_id',new.resource_id,'priority',new.priority,'assigned',new.assigned_to is not null))
 on conflict(kind,id) do update set status=excluded.status,facts=excluded.facts,updated_at=clock_timestamp();return new;end$$;

alter policy ops_read on admin_private.ops_records using(pg_trigger_depth()>0 or (kind in('booking','dispute','report','subscription','grant','case','investigation','billing_case') and private.admin_permission(private.ops_permission(kind))));
alter policy history_read on admin_private.ops_history using(kind in('booking','dispute','report','subscription','grant','case','investigation','billing_case') and private.admin_permission(private.ops_permission(kind)));
alter table operations_private.case_points drop constraint case_points_scope_check;
alter table operations_private.case_points add constraint case_points_scope_check check(scope in('case','investigation','billing'));
alter table operations_private.time_cells drop constraint time_cells_scope_check;
alter table operations_private.time_cells add constraint time_cells_scope_check check(scope in('case.overdue','case.unassigned','case.critical','case.unknown_history','investigation.overdue','investigation.unassigned','investigation.critical','investigation.unknown_history','billing.overdue','billing.unassigned','billing.critical','billing.unknown_history'));
alter policy times_read on operations_private.time_cells using(pg_trigger_depth()>0 or private.admin_permission(case when scope like 'billing.%' then 'finance.read' when scope like 'investigation.%' then 'trust.investigate' else 'support.read' end));


create or replace function operations_private.case_point(case_ref uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$
 declare c support_private.case_clock;a support_private.case_access;prior operations_private.case_points;following operations_private.case_points;
 active boolean;epoch_value numeric;change record;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Operational source required';end if;
 perform support_private.lock_case(case_ref);
 select * into strict c from support_private.case_clock where case_id=case_ref;
 select * into strict a from support_private.case_access where case_id=case_ref;
 select * into prior from operations_private.case_points where case_id=case_ref for update;
 following.case_id:=case_ref;following.scope:=case when a.access_scope='BILLING' then 'billing' when a.confidential then 'investigation' else 'case' end;
 following.shard:=((hashtextextended(case_ref::text,7315)&9223372036854775807)%16)::integer;
 active:=c.status not in('RESOLVED','CLOSED');
 following.unassigned:=active and a.assigned_to is null;following.critical:=active and c.priority='P0';following.unassessed:=active and not c.history_complete;
 if active and c.history_complete then
  if c.resolution_breach or (not a.confidential and c.first_breach) then following.due_epoch:=0;
  else
   epoch_value:=least(case when not a.confidential and c.first_response_at is null then extract(epoch from c.first_due_at) end,case when c.paused_at is null then extract(epoch from c.resolution_due_at) end);
   if epoch_value is not null then
    if epoch_value<0 or epoch_value>=68719476735 then raise check_violation using message='Counter deadline outside supported time range';end if;
    following.due_epoch:=ceil(epoch_value)::bigint;
   end if;
  end if;
 end if;
 -- Merge old and new paths first, then acquire shared cell locks in fixed scope/node order.
 for change in with recursive points(scope,pos,delta) as(
  select prior.scope||'.overdue',prior.due_epoch+1,-1 where prior.due_epoch is not null
  union all select prior.scope||'.unassigned',1::bigint,-1 where prior.unassigned
  union all select prior.scope||'.critical',1::bigint,-1 where prior.critical
  union all select prior.scope||'.unknown_history',1::bigint,-1 where prior.unassessed
  union all select following.scope||'.overdue',following.due_epoch+1,1 where following.due_epoch is not null
  union all select following.scope||'.unassigned',1::bigint,1 where following.unassigned
  union all select following.scope||'.critical',1::bigint,1 where following.critical
  union all select following.scope||'.unknown_history',1::bigint,1 where following.unassessed
 ),paths(scope,pos,delta) as(select scope,pos,delta from points union all select scope,pos+(pos&(-pos)),delta from paths where pos+(pos&(-pos))<=68719476736)
 select scope,pos,sum(delta)::bigint as delta from paths group by scope,pos having sum(delta)<>0 order by scope,pos loop
  if change.delta>0 then
   insert into operations_private.time_cells(scope,shard,node,value) values(change.scope,following.shard,change.pos,change.delta) on conflict(scope,shard,node) do update set value=time_cells.value+excluded.value,updated_at=clock_timestamp();
  else
   update operations_private.time_cells set value=value+change.delta,updated_at=clock_timestamp() where scope=change.scope and shard=following.shard and node=change.pos;
   if not found then raise check_violation using message='Operational counter requires reconciliation';end if;
  end if;
 end loop;
 insert into operations_private.case_points(case_id,scope,shard,due_epoch,unassigned,critical,unassessed) values(following.case_id,following.scope,following.shard,following.due_epoch,following.unassigned,following.critical,following.unassessed)
 on conflict(case_id) do update set scope=excluded.scope,shard=excluded.shard,due_epoch=excluded.due_epoch,unassigned=excluded.unassigned,critical=excluded.critical,unassessed=excluded.unassessed;
end$$;

create or replace function operations_private.prefix_count(counter_scope text,as_of timestamptz) returns bigint language plpgsql stable security invoker set search_path=pg_catalog as $$declare pos bigint;answer bigint:=0;n bigint;begin
 if counter_scope not in('case.overdue','case.unassigned','case.critical','case.unknown_history','investigation.overdue','investigation.unassigned','investigation.critical','investigation.unknown_history','billing.overdue','billing.unassigned','billing.critical','billing.unknown_history') then raise invalid_parameter_value using message='Unsupported operational counter';end if;
 if not private.admin_permission(case when counter_scope like 'billing.%' then 'finance.read' when counter_scope like 'investigation.%' then 'trust.investigate' else 'support.read' end) then raise insufficient_privilege using message='Scoped operations permission required';end if;
 pos:=floor(extract(epoch from as_of))::bigint+1;
 if pos not between 1 and 68719476736 then raise invalid_parameter_value using message='Unsupported counter observation time';end if;
 while pos>0 loop
  select coalesce(sum(value),0) into n from operations_private.time_cells where scope=counter_scope and node=pos;answer:=answer+n;pos:=pos-(pos&(-pos));
 end loop;return answer;end$$;

-- Existing source-only guards, note-content separation, clock history, legal holds and
-- bounded confidential-content retention remain authoritative. No finance grants on
-- subscription source writes or provider command tables are added.

-- Minimal finance assignee discovery. No account names, emails, roles or private facts.
create table billing_private.case_staff_directory(user_id uuid primary key);
alter table billing_private.case_staff_directory enable row level security;
revoke all on billing_private.case_staff_directory from public,anon,authenticated;
grant select,insert,delete on billing_private.case_staff_directory to castly_api;
create policy staff_read on billing_private.case_staff_directory for select to castly_api using(pg_trigger_depth()>0 or (select private.admin_permission('finance.read')));
create policy staff_insert on billing_private.case_staff_directory for insert to castly_api with check(pg_trigger_depth()>0);
create policy staff_delete on billing_private.case_staff_directory for delete to castly_api using(pg_trigger_depth()>0);
create trigger source_only before insert or delete on billing_private.case_staff_directory for each row execute function engagement_private.operational_metadata_guard();
create index billing_assigned_source on admin_private.support_cases(assigned_to,id) where category='billing' and assigned_to is not null;
insert into billing_private.case_staff_directory(user_id) select a.user_id from admin_private.authorizations a where a.state='active'
 and exists(select 1 from admin_private.role_permissions p where p.role=any(a.roles) and p.permission='finance.read')
 and exists(select 1 from admin_private.role_permissions p where p.role=any(a.roles) and p.permission='billing.manage');
create function billing_private.case_staff_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare eligible boolean;old_request text;old_reason text;old_ip text;old_agent text;begin
 eligible:=new.state='active' and exists(select 1 from admin_private.role_permissions p where p.role=any(new.roles) and p.permission='finance.read')
 and exists(select 1 from admin_private.role_permissions p where p.role=any(new.roles) and p.permission='billing.manage');
 if eligible then insert into billing_private.case_staff_directory(user_id) values(new.user_id) on conflict do nothing;
 else
  delete from billing_private.case_staff_directory where user_id=new.user_id;
  -- Principal publication already owns the same per-principal authority lock. Case
  -- guards use a try-lock, so a competing assignment rolls back rather than deadlocks.
  old_request:=current_setting('request.admin.request_id',true);old_reason:=current_setting('request.admin.reason',true);old_ip:=current_setting('request.admin.ip',true);old_agent:=current_setting('request.admin.agent',true);
  perform set_config('request.admin.request_id',coalesce(nullif(old_request,''),gen_random_uuid()::text),true),set_config('request.admin.reason','Billing assignment removed after source authority change',true),set_config('request.admin.ip',coalesce(nullif(old_ip,''),'source'),true),set_config('request.admin.agent',coalesce(nullif(old_agent,''),'other'),true);
  update admin_private.support_cases set assigned_to=null,status=case when status not in('RESOLVED','CLOSED') then 'ESCALATED' else status end,version=version+1 where category='billing' and assigned_to=new.user_id and status not in('RESOLVED','CLOSED');
  perform set_config('request.admin.request_id',coalesce(old_request,''),true),set_config('request.admin.reason',coalesce(old_reason,''),true),set_config('request.admin.ip',coalesce(old_ip,''),true),set_config('request.admin.agent',coalesce(old_agent,''),true);
 end if;return new;end$$;
revoke all on function billing_private.case_staff_project() from public,anon,authenticated,castly_api;
create trigger billing_case_staff after insert or update on admin_private.authorizations for each row execute function billing_private.case_staff_project();
commit;
