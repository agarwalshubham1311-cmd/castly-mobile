begin;
-- A monotonically increasing source revision fences administrative review against
-- a later outcome of the same attempt. Clock time alone is not a source version.
alter table billing_private.processing add column revision bigint not null default 1 check(revision>0);
create or replace function billing_private.processing_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if new.id::text is distinct from current_setting('castly.billing.operation',true) or new.attempt_id::text is distinct from current_setting('castly.billing.attempt',true) or not coalesce(billing_private.source_actor(new.subject_user,new.kind,new.provider_ref),false) then raise insufficient_privilege using message='Billing processing source required';end if;
 if tg_op='INSERT' then
  new.revision:=1;
  new.state:='STARTED';new.outcome_code:='PROCESSING';new.attempts:=1;new.created_at:=clock_timestamp();new.lease_until:=clock_timestamp()+interval '2 minutes';
 else
  perform pg_advisory_xact_lock(hashtextextended(new.id::text,7205));
  new.revision:=old.revision+1;
  if (new.id,new.request_key,new.kind,new.provider_ref,new.payload_digest,new.created_at) is distinct from(old.id,old.request_key,old.kind,old.provider_ref,old.payload_digest,old.created_at) then raise insufficient_privilege using message='Protected billing processing identity';end if;
  if new.subject_user is distinct from old.subject_user and not(old.subject_user is null and new.kind='RTDN' and new.subject_user=private.request_user_id() and exists(select 1 from private.subscription_purchase_owners p where p.token_hash=new.provider_ref and p.user_id=new.subject_user)) then raise insufficient_privilege using message='Protected billing processing subject';end if;
  if new.state='STARTED' then
   if not pg_try_advisory_xact_lock(hashtextextended(new.id::text,7202)) then raise serialization_failure using message='Billing processing is active';end if;
   if old.state in('SUCCEEDED','TERMINAL_FAILURE') or(old.state='STARTED' and old.lease_until>clock_timestamp()) or new.attempt_id=old.attempt_id or new.attempts<>old.attempts+1 then raise serialization_failure using message='Billing processing attempt changed';end if;
   new.outcome_code:='PROCESSING';new.lease_until:=clock_timestamp()+interval '2 minutes';
  elsif old.state<>'STARTED' or new.attempt_id<>old.attempt_id or new.attempts<>old.attempts then raise insufficient_privilege using message='Billing processing outcome transition denied';end if;
 end if;
 new.updated_at:=clock_timestamp();return new;end$$;
create index billing_case_source_cursor on admin_private.support_cases(resource_id,(status not in('RESOLVED','CLOSED')) desc,created_at desc,id desc) where category='billing';
create table billing_private.issue_points(
 operation_id uuid primary key references billing_private.processing(id),active_case uuid,review_case uuid,
 reviewed_revision bigint,due_epoch bigint check(due_epoch between 0 and 68719476735),
 opened_at timestamptz not null,updated_at timestamptz not null default clock_timestamp());
create index issue_oldest on billing_private.issue_points(opened_at,operation_id) where due_epoch is not null;
create index issue_due_cursor on billing_private.issue_points(due_epoch,opened_at,operation_id) where due_epoch is not null;
alter table billing_private.issue_points enable row level security;
revoke all on billing_private.issue_points from public,anon,authenticated;
grant select,insert on billing_private.issue_points to castly_api;
grant update(active_case,review_case,reviewed_revision,due_epoch,opened_at,updated_at) on billing_private.issue_points to castly_api;
create policy issue_read on billing_private.issue_points for select to castly_api using(pg_trigger_depth()>0 or (select private.admin_permission('finance.read')));
create policy issue_insert on billing_private.issue_points for insert to castly_api with check(pg_trigger_depth()>0);
create policy issue_update on billing_private.issue_points for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert or update on billing_private.issue_points for each row execute function engagement_private.operational_metadata_guard();
alter table operations_private.time_cells drop constraint time_cells_scope_check;
alter table operations_private.time_cells add constraint time_cells_scope_check check(scope in('case.overdue','case.unassigned','case.critical','case.unknown_history','investigation.overdue','investigation.unassigned','investigation.critical','investigation.unknown_history','billing.overdue','billing.unassigned','billing.critical','billing.unknown_history','billing_issue.unresolved'));
alter policy times_read on operations_private.time_cells using(pg_trigger_depth()>0 or private.admin_permission(case when scope like 'billing.%' or scope like 'billing_issue.%' then 'finance.read' when scope like 'investigation.%' then 'trust.investigate' else 'support.read' end));
create function billing_private.refresh_issue(op uuid,case_ref uuid default null,case_state text default null) returns void language plpgsql security invoker set search_path=pg_catalog as $$
 declare source billing_private.processing;point billing_private.issue_points;next_epoch bigint;now_at timestamptz:=clock_timestamp();opened timestamptz;active boolean:=false;prior_active boolean;shard_ref integer;change record;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Billing issue source required';end if;
 perform pg_advisory_xact_lock(hashtextextended(op::text,7204));
 select * into strict source from billing_private.processing where id=op;
 select * into point from billing_private.issue_points where operation_id=op for update;
 if point.operation_id is null then point.operation_id:=op;point.opened_at:=now_at;end if;
 if case_ref is not null then
  if case_state in('RESOLVED','CLOSED') then
   if point.active_case is null or point.active_case=case_ref then point.active_case:=null;point.review_case:=case_ref;point.reviewed_revision:=source.revision;end if;
  else point.active_case:=case_ref;point.review_case:=null;point.reviewed_revision:=null;end if;
 end if;
 if point.active_case is not null then
  select c.status not in('RESOLVED','CLOSED') into active from support_private.case_clock c where c.case_id=point.active_case;
 end if;
 prior_active:=point.due_epoch is not null and point.due_epoch<=floor(extract(epoch from now_at));
 if coalesce(active,false) then next_epoch:=0;
 elsif source.state in('RETRYABLE_FAILURE','TERMINAL_FAILURE','UNCERTAIN') and point.reviewed_revision is distinct from source.revision then next_epoch:=0;
 elsif source.state='STARTED' and point.reviewed_revision is distinct from source.revision then
  -- A retry does not hide an unresolved prior failure; only a successful source
  -- outcome or a current-version administrative resolution can clear the issue.
  next_epoch:=case when prior_active then 0 else ceil(extract(epoch from source.lease_until))::bigint end;
 end if;
 if next_epoch=0 then opened:=case when prior_active then point.opened_at else now_at end;
 elsif next_epoch is not null then opened:=source.lease_until;
 else opened:=point.opened_at;end if;
 shard_ref:=((hashtextextended(op::text,7315)&9223372036854775807)%16)::integer;
 for change in with recursive points(pos,delta) as(
  select point.due_epoch+1,-1 where point.due_epoch is not null union all select next_epoch+1,1 where next_epoch is not null
 ),paths(pos,delta) as(select pos,delta from points union all select pos+(pos&(-pos)),delta from paths where pos+(pos&(-pos))<=68719476736)
 select pos,sum(delta)::bigint as delta from paths group by pos having sum(delta)<>0 order by pos loop
  if change.delta>0 then insert into operations_private.time_cells(scope,shard,node,value) values('billing_issue.unresolved',shard_ref,change.pos,change.delta) on conflict(scope,shard,node) do update set value=time_cells.value+excluded.value,updated_at=clock_timestamp();
  else update operations_private.time_cells set value=value+change.delta,updated_at=clock_timestamp() where scope='billing_issue.unresolved' and shard=shard_ref and node=change.pos;if not found then raise check_violation using message='Billing issue counter requires reconciliation';end if;end if;
 end loop;
 insert into billing_private.issue_points(operation_id,active_case,review_case,reviewed_revision,due_epoch,opened_at) values(op,point.active_case,point.review_case,point.reviewed_revision,next_epoch,opened)
 on conflict(operation_id) do update set active_case=excluded.active_case,review_case=excluded.review_case,reviewed_revision=excluded.reviewed_revision,due_epoch=excluded.due_epoch,opened_at=excluded.opened_at,updated_at=clock_timestamp();
end$$;
revoke all on function billing_private.refresh_issue(uuid,uuid,text) from public,anon,authenticated;
grant execute on function billing_private.refresh_issue(uuid,uuid,text) to castly_api;
create function billing_private.processing_issue_source() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin perform billing_private.refresh_issue(new.id);return new;end$$;
create function billing_private.case_issue_source() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin if new.category='billing' then
 if tg_op='UPDATE' and old.status in('RESOLVED','CLOSED') and old.status=new.status then return new;end if;
 perform billing_private.refresh_issue(new.resource_id,new.id,new.status);end if;return new;end$$;
revoke all on function billing_private.processing_issue_source(),billing_private.case_issue_source() from public,anon,authenticated,castly_api;
create trigger z_issue_source after insert or update on billing_private.processing for each row execute function billing_private.processing_issue_source();
-- Run after support_policy has updated the authoritative clock/access projection.
create trigger z_billing_issue_source after insert or update on admin_private.support_cases for each row execute function billing_private.case_issue_source();
-- Reviewed installation snapshot only. Historical failure dates and prior source-version review proofs are not invented; only currently active cases are linked.
do $$declare r record;c record;begin
 for r in select id from billing_private.processing order by id loop perform billing_private.refresh_issue(r.id);end loop;
 for c in select resource_id,id,status from admin_private.support_cases where category='billing' and status not in('RESOLVED','CLOSED') order by created_at,id loop perform billing_private.refresh_issue(c.resource_id,c.id,c.status);end loop;
end$$;

create or replace function operations_private.prefix_count(counter_scope text,as_of timestamptz) returns bigint language plpgsql stable security invoker set search_path=pg_catalog as $$declare pos bigint;answer bigint:=0;n bigint;begin
 if counter_scope not in('case.overdue','case.unassigned','case.critical','case.unknown_history','investigation.overdue','investigation.unassigned','investigation.critical','investigation.unknown_history','billing.overdue','billing.unassigned','billing.critical','billing.unknown_history','billing_issue.unresolved') then raise invalid_parameter_value using message='Unsupported operational counter';end if;
 if not private.admin_permission(case when counter_scope like 'billing.%' or counter_scope like 'billing_issue.%' then 'finance.read' when counter_scope like 'investigation.%' then 'trust.investigate' else 'support.read' end) then raise insufficient_privilege using message='Scoped operations permission required';end if;
 pos:=floor(extract(epoch from as_of))::bigint+1;
 if pos not between 1 and 68719476736 then raise invalid_parameter_value using message='Unsupported counter observation time';end if;
 while pos>0 loop
  select coalesce(sum(value),0) into n from operations_private.time_cells where scope=counter_scope and node=pos;answer:=answer+n;pos:=pos-(pos&(-pos));
 end loop;return answer;end$$;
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
  if new.category='billing' and new.status in('RESOLVED','CLOSED') and old.status<>new.status then
   perform pg_advisory_xact_lock(hashtextextended(new.resource_id::text,7205));
   if nullif(current_setting('castly.billing.review_revision',true),'') is null then raise insufficient_privilege using message='Current billing source review required';end if;
   if not exists(select 1 from billing_private.processing p where p.id=new.resource_id and p.revision=nullif(current_setting('castly.billing.review_revision',true),'')::bigint) then raise serialization_failure using message='Billing source changed; reload before resolving';end if;
  end if;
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
-- Finance-confidential note reads retain recent MFA even through a generic case route.
create policy billing_note_recent_mfa on admin_private.case_notes as restrictive for select to castly_api using(
 not exists(select 1 from admin_private.support_cases c where c.id=case_id and c.category='billing') or private.admin_mfa_recent());
commit;
