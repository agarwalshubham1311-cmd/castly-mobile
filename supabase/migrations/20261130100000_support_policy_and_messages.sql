-- Approved LOCAL development support contract. Production activation needs separate review.
begin;
create schema support_private;
revoke all on schema support_private from public,anon,authenticated;
grant usage on schema support_private to castly_api;
create table support_private.policy_versions(
 version bigint generated always as identity primary key,
 created_at timestamptz not null default clock_timestamp(),created_by uuid,
 first_response_seconds bigint[] not null default array[3600,14400,86400,172800]::bigint[],
 resolution_seconds bigint[] not null default array[86400,172800,259200,604800]::bigint[],
 routine_days integer not null default 180,investigation_days integer not null default 365,
 evidence_days integer not null default 30,analytics_months integer not null default 24,
 export_hours integer not null default 24,audit_years integer not null default 3,
 reason text not null check(length(trim(reason)) between 3 and 1000),
 check(array_length(first_response_seconds,1)=4 and array_length(resolution_seconds,1)=4),
 check(0<all(first_response_seconds) and 0<all(resolution_seconds) and 31536000>=all(first_response_seconds) and 31536000>=all(resolution_seconds)),
 check(first_response_seconds[1]<=resolution_seconds[1] and first_response_seconds[2]<=resolution_seconds[2] and first_response_seconds[3]<=resolution_seconds[3] and first_response_seconds[4]<=resolution_seconds[4]),
 check(routine_days between 1 and 3650 and investigation_days between 1 and 3650 and evidence_days between 1 and 3650 and analytics_months between 1 and 120 and export_hours between 1 and 168 and audit_years between 1 and 20));
insert into support_private.policy_versions(reason) values('Owner-approved synthetic/local defaults; no production retention activation');
create table support_private.case_access(
 case_id uuid primary key references admin_private.support_cases(id),owner_id uuid references public.users(id),
 assigned_to uuid,confidential boolean not null,created_at timestamptz not null default clock_timestamp());
create index case_access_owner on support_private.case_access(owner_id,case_id);
create table support_private.case_staff(
 case_id uuid not null references support_private.case_access,staff_id uuid not null,
 authorized_by uuid not null default private.request_user_id(),created_at timestamptz not null default clock_timestamp(),revoked_at timestamptz,primary key(case_id,staff_id));
create function support_private.staff(case_ref uuid) returns boolean language sql stable security invoker set search_path=pg_catalog as $$
 select private.admin_permission('support.manage') and exists(select 1 from support_private.case_access a where a.case_id=case_ref and not a.confidential and
 (a.assigned_to=private.request_user_id() or exists(select 1 from support_private.case_staff s where s.case_id=a.case_id and s.staff_id=private.request_user_id() and s.revoked_at is null)))
$$;
create function support_private.participant(case_ref uuid) returns boolean language sql stable security invoker set search_path=pg_catalog as $$
 select exists(select 1 from support_private.case_access a where a.case_id=case_ref and not a.confidential and a.owner_id=private.request_user_id()) or support_private.staff(case_ref)
$$;
revoke all on function support_private.staff(uuid),support_private.participant(uuid) from public,anon,authenticated;
grant execute on function support_private.staff(uuid),support_private.participant(uuid) to castly_api;
create table support_private.case_clock(
 case_id uuid primary key references support_private.case_access,policy_version bigint not null references support_private.policy_versions,
 history_complete boolean not null default true,
 priority text not null check(priority in('P0','P1','P2','P3')),status text not null,
 started_at timestamptz not null,first_response_at timestamptz,resolved_at timestamptz,closed_at timestamptz,
 paused_at timestamptz,paused_seconds numeric not null default 0 check(paused_seconds>=0),
 last_information_request_at timestamptz,first_target_seconds bigint not null,resolution_target_seconds bigint not null,
 first_breach boolean not null default false,resolution_breach boolean not null default false,
 first_due_at timestamptz not null,resolution_due_at timestamptz not null,
 updated_at timestamptz not null default clock_timestamp());
create index case_clock_first_due on support_private.case_clock(first_due_at,case_id) where history_complete and first_response_at is null and status not in('RESOLVED','CLOSED');
create index case_clock_resolution on support_private.case_clock(status,priority,case_id);
create index case_clock_retention on support_private.case_clock(closed_at,case_id) where closed_at is not null;
create function support_private.clock_deadlines() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 new.first_due_at:=new.started_at+new.first_target_seconds*interval '1 second';
 new.resolution_due_at:=new.started_at+(new.resolution_target_seconds+new.paused_seconds)*interval '1 second';
 return new;end$$;
revoke all on function support_private.clock_deadlines() from public,anon,authenticated,castly_api;
create trigger deadlines before insert or update on support_private.case_clock for each row execute function support_private.clock_deadlines();
create table support_private.clock_events(
 id bigint generated always as identity primary key,case_id uuid not null references support_private.case_access,
 event text not null,actor_id uuid,occurred_at timestamptz not null default clock_timestamp(),
 priority text not null,status text not null,paused_seconds numeric not null,
 first_breach boolean not null,resolution_breach boolean not null);
create index clock_events_case on support_private.clock_events(case_id,id);
create table support_private.messages(
 id uuid primary key default gen_random_uuid(),case_id uuid not null references support_private.case_access,
 sender_id uuid not null default private.request_user_id(),request_key uuid not null,
 from_staff boolean not null,information_request boolean not null default false,
 body_digest bytea not null,created_at timestamptz not null default clock_timestamp(),unique(case_id,sender_id,request_key));
create index support_messages_cursor on support_private.messages(case_id,created_at,id);
create table support_private.message_content(
 message_id uuid primary key references support_private.messages,case_id uuid not null references support_private.case_access,
 body text,redacted_at timestamptz,redaction_command uuid,
 check((body is not null and redacted_at is null) or (body is null and redacted_at is not null)));
create table support_private.note_content(
 note_id uuid primary key references admin_private.case_notes(id) deferrable initially deferred,
 case_id uuid not null references support_private.case_access,body text,redacted_at timestamptz,redaction_command uuid,
 check((body is not null and redacted_at is null) or (body is null and redacted_at is not null)));
create table support_private.reads(
 case_id uuid not null references support_private.case_access,user_id uuid not null default private.request_user_id(),
 read_at timestamptz not null default clock_timestamp(),primary key(case_id,user_id));
create table support_private.alerts(
 id uuid primary key default gen_random_uuid(),case_id uuid not null references support_private.case_access,
 message_id uuid not null references support_private.messages,recipient_id uuid not null,
 created_at timestamptz not null default clock_timestamp(),read_at timestamptz,unique(message_id,recipient_id));
create index support_alerts_recipient on support_private.alerts(recipient_id,created_at,id);
create function support_private.source_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user='castly_api' and pg_trigger_depth()<2 then raise insufficient_privilege using message='Support source operation required';end if;
 return new;end$$;
revoke all on function support_private.source_guard() from public,anon,authenticated,castly_api;
-- No direct business database access for public Supabase roles. All clients use Spring.
alter table support_private.policy_versions enable row level security;
alter table support_private.case_access enable row level security;
alter table support_private.case_staff enable row level security;
alter table support_private.case_clock enable row level security;
alter table support_private.clock_events enable row level security;
alter table support_private.messages enable row level security;
alter table support_private.message_content enable row level security;
alter table support_private.note_content enable row level security;
alter table support_private.reads enable row level security;
alter table support_private.alerts enable row level security;
revoke all on all tables in schema support_private from public,anon,authenticated;
grant select on support_private.policy_versions,support_private.case_access,support_private.case_staff,support_private.case_clock,support_private.clock_events,support_private.messages,support_private.message_content,support_private.note_content,support_private.reads,support_private.alerts to castly_api;
grant insert(first_response_seconds,resolution_seconds,routine_days,investigation_days,evidence_days,analytics_months,export_hours,audit_years,reason,created_by) on support_private.policy_versions to castly_api;
grant usage on sequence support_private.policy_versions_version_seq,support_private.clock_events_id_seq to castly_api;
create policy policy_read on support_private.policy_versions for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('support.read') or private.admin_permission('privacy.read'));
create policy policy_append on support_private.policy_versions for insert to castly_api with check(private.admin_permission('privacy.manage') and private.admin_mfa_recent() and created_by=private.request_user_id());
create policy access_read on support_private.case_access for select to castly_api using(pg_trigger_depth()>0 or (not confidential and (owner_id=private.request_user_id() or private.admin_permission('support.read') or private.admin_permission('privacy.read'))) or (confidential and private.admin_permission('trust.investigate')));
create policy staff_read on support_private.case_staff for select to castly_api using((staff_id=private.request_user_id() or private.admin_permission('support.read')) and exists(select 1 from support_private.case_access a where a.case_id=case_staff.case_id and not a.confidential));
create policy staff_append on support_private.case_staff for insert to castly_api with check(pg_trigger_depth()>0 and private.admin_permission('support.manage') and private.admin_mfa_recent() and authorized_by=private.request_user_id());
create policy clock_read on support_private.case_clock for select to castly_api using(pg_trigger_depth()>0 or exists(select 1 from support_private.case_access a where a.case_id=case_clock.case_id));
create policy clock_event_read on support_private.clock_events for select to castly_api using((private.admin_permission('support.read') or private.admin_permission('trust.investigate')) and exists(select 1 from support_private.case_access a where a.case_id=clock_events.case_id));
create policy message_read on support_private.messages for select to castly_api using(support_private.participant(case_id));
create policy message_append on support_private.messages for insert to castly_api with check(sender_id=private.request_user_id() and support_private.participant(case_id));
create policy content_read on support_private.message_content for select to castly_api using(support_private.participant(case_id));
create policy note_read on support_private.note_content for select to castly_api using(exists(select 1 from admin_private.case_notes n where n.id=note_id));
create policy read_own on support_private.reads for select to castly_api using(user_id=private.request_user_id());
create policy read_append on support_private.reads for insert to castly_api with check(user_id=private.request_user_id() and support_private.participant(case_id));
create policy read_advance on support_private.reads for update to castly_api using(user_id=private.request_user_id() and support_private.participant(case_id)) with check(user_id=private.request_user_id() and support_private.participant(case_id));
create policy alert_read on support_private.alerts for select to castly_api using(recipient_id=private.request_user_id() and support_private.participant(case_id));
create policy alert_advance on support_private.alerts for update to castly_api using(recipient_id=private.request_user_id() and support_private.participant(case_id)) with check(recipient_id=private.request_user_id() and support_private.participant(case_id));
grant insert(case_id,staff_id),update(revoked_at) on support_private.case_staff to castly_api;
create policy staff_revoke on support_private.case_staff for update to castly_api using(pg_trigger_depth()>0 and private.admin_permission('support.manage') and private.admin_mfa_recent()) with check(pg_trigger_depth()>0 and private.admin_permission('support.manage') and private.admin_mfa_recent());
grant insert(case_id,request_key,information_request) on support_private.messages to castly_api;
grant insert(case_id),update(read_at) on support_private.reads to castly_api;
grant update(read_at) on support_private.alerts to castly_api;
-- Source-only projection writes. Read grants above are still independently purpose scoped.
grant insert(case_id,owner_id,assigned_to,confidential),update(owner_id,assigned_to) on support_private.case_access to castly_api;
grant insert(case_id,history_complete,policy_version,priority,status,started_at,first_target_seconds,resolution_target_seconds),update(policy_version,priority,status,first_response_at,resolved_at,closed_at,paused_at,paused_seconds,last_information_request_at,first_target_seconds,resolution_target_seconds,first_breach,resolution_breach,updated_at) on support_private.case_clock to castly_api;
grant insert on support_private.clock_events,support_private.message_content,support_private.note_content,support_private.alerts to castly_api;
create policy access_source_insert on support_private.case_access for insert to castly_api with check(pg_trigger_depth()>0);
create policy access_source_update on support_private.case_access for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy clock_source_insert on support_private.case_clock for insert to castly_api with check(pg_trigger_depth()>0);
create policy clock_source_update on support_private.case_clock for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy event_source on support_private.clock_events for insert to castly_api with check(pg_trigger_depth()>0);
create policy body_source on support_private.message_content for insert to castly_api with check(pg_trigger_depth()>0);
create policy note_source on support_private.note_content for insert to castly_api with check(pg_trigger_depth()>0);
create policy alerts_source on support_private.alerts for insert to castly_api with check(pg_trigger_depth()>0);
create trigger source_only before insert or update on support_private.case_access for each row execute function support_private.source_guard();
create trigger source_only before insert or update on support_private.case_clock for each row execute function support_private.source_guard();
create trigger source_only before insert on support_private.clock_events for each row execute function support_private.source_guard();
create trigger source_only before insert on support_private.message_content for each row execute function support_private.source_guard();
create trigger source_only before insert on support_private.note_content for each row execute function support_private.source_guard();
create trigger source_only before insert on support_private.alerts for each row execute function support_private.source_guard();
create function support_private.lock_case(case_ref uuid) returns void language sql volatile security invoker set search_path=pg_catalog as $$select pg_advisory_xact_lock(hashtextextended('support-case:'||case_ref,7300))$$;
revoke all on function support_private.lock_case(uuid) from public,anon,authenticated;
grant execute on function support_private.lock_case(uuid) to castly_api;
create function support_private.project_case() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$
 declare clockrow support_private.case_clock;policy support_private.policy_versions;idx integer;now_at timestamptz:=clock_timestamp();elapsed numeric;
 begin
 perform support_private.lock_case(new.id);
 select * into policy from support_private.policy_versions order by version desc limit 1;
 idx:=case new.priority when 'URGENT' then 1 when 'HIGH' then 2 when 'NORMAL' then 3 else 4 end;
 if tg_op='INSERT' then
  insert into support_private.case_access(case_id,owner_id,assigned_to,confidential) values(new.id,case when new.category in('user','talent') then new.resource_id else null end,new.assigned_to,new.category='investigation');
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
   first_breach=first_breach or (history_complete and new.category<>'investigation' and extract(epoch from(coalesce(first_response_at,resolved_at,now_at)-started_at))>first_target_seconds),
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
revoke all on function support_private.project_case() from public,anon,authenticated,castly_api;
create trigger support_policy after insert or update on admin_private.support_cases for each row execute function support_private.project_case();
-- Existing cases get actual creation timestamps, never invented first responses or historical pauses.
insert into support_private.case_access(case_id,owner_id,assigned_to,confidential) select id,case when category in('user','talent') then resource_id else null end,assigned_to,category='investigation' from admin_private.support_cases;
insert into support_private.case_clock(case_id,history_complete,policy_version,priority,status,started_at,first_target_seconds,resolution_target_seconds)
 select c.id,false,p.version,'P'||(case c.priority when 'URGENT' then 0 when 'HIGH' then 1 when 'NORMAL' then 2 else 3 end),c.status,c.created_at,
 p.first_response_seconds[case c.priority when 'URGENT' then 1 when 'HIGH' then 2 when 'NORMAL' then 3 else 4 end],
 p.resolution_seconds[case c.priority when 'URGENT' then 1 when 'HIGH' then 2 when 'NORMAL' then 3 else 4 end]
 from admin_private.support_cases c cross join lateral(select * from support_private.policy_versions order by version desc limit 1)p;
create function support_private.audit(action_name text,target uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$begin
 if pg_trigger_depth()<1 or not private.admin_mfa_recent() then raise insufficient_privilege using message='Authorized recent-MFA source required';end if;
 insert into admin_private.audit(actor_id,action,target_id,request_id,reason,outcome,ip_fingerprint,agent_family)
 values(private.request_user_id(),action_name,target,current_setting('request.admin.request_id')::uuid,current_setting('request.admin.reason'),'success',current_setting('request.admin.ip'),current_setting('request.admin.agent'));
end$$;
revoke all on function support_private.audit(text,uuid) from public,anon,authenticated;
grant execute on function support_private.audit(text,uuid) to castly_api;
create function support_private.staff_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 perform support_private.lock_case(new.case_id);
 if not exists(select 1 from support_private.case_access a where a.case_id=new.case_id and not a.confidential) then raise insufficient_privilege using message='Public support case required';end if;
 if not pg_try_advisory_xact_lock(hashtextextended('admin:'||new.staff_id,0)) then raise exception 'Staff authority is changing' using errcode='40001';end if;
 if new.revoked_at is null and not exists(select 1 from admin_private.authorizations a join admin_private.role_permissions p on p.role=any(a.roles) where a.user_id=new.staff_id and a.state='active' and p.permission='support.manage') then raise insufficient_privilege using message='Active support authority required';end if;
 if (tg_op='INSERT' or (tg_op='UPDATE' and old.revoked_at is not null and new.revoked_at is null)) and (select count(*) from support_private.case_staff where case_id=new.case_id and revoked_at is null)>=20 then raise check_violation using message='Explicit staff limit reached';end if;
 if new.revoked_at is not null then new.revoked_at:=clock_timestamp();end if;
 perform support_private.audit(case when new.revoked_at is null then 'support.staff.authorized' else 'support.staff.revoked' end,new.case_id);
 insert into support_private.clock_events(case_id,event,actor_id,priority,status,paused_seconds,first_breach,resolution_breach)
 select case_id,case when new.revoked_at is null then 'staff.authorized' else 'staff.revoked' end,private.request_user_id(),priority,status,paused_seconds,first_breach,resolution_breach from support_private.case_clock where case_id=new.case_id;
 return new;end$$;
revoke all on function support_private.staff_guard() from public,anon,authenticated,castly_api;
create trigger guard before insert or update on support_private.case_staff for each row execute function support_private.staff_guard();
create function support_private.message_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare payload text;is_owner boolean;begin
 perform support_private.lock_case(new.case_id);
 if not support_private.participant(new.case_id) then raise insufficient_privilege using message='Case participant required';end if;
 if exists(select 1 from support_private.case_clock where case_id=new.case_id and status in('RESOLVED','CLOSED')) then raise check_violation using message='Reopen case before replying';end if;
 if not exists(select 1 from support_private.case_access where case_id=new.case_id and owner_id is not null) then raise check_violation using message='A reviewed case owner is required';end if;
 is_owner:=exists(select 1 from support_private.case_access where case_id=new.case_id and owner_id=private.request_user_id());
 payload:=current_setting('request.support.body',true);
 if payload is null or length(trim(payload)) not between 1 and 4000 then raise check_violation using message='Reply must contain 1 to 4000 characters';end if;
 new.sender_id:=private.request_user_id();new.from_staff:=not is_owner;
 if new.from_staff and not private.admin_mfa_recent() then raise insufficient_privilege using message='Recent MFA required for support staff replies';end if;new.body_digest:=sha256(convert_to(trim(payload),'UTF8'));new.created_at:=clock_timestamp();
 if is_owner and new.information_request then raise insufficient_privilege using message='Only support staff may request information';end if;
 return new;end$$;
revoke all on function support_private.message_guard() from public,anon,authenticated,castly_api;
create trigger guard before insert on support_private.messages for each row execute function support_private.message_guard();
create function support_private.message_created() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare now_at timestamptz:=clock_timestamp();begin
 if new.from_staff then perform support_private.audit('support.reply.sent',new.case_id);end if;
 insert into support_private.message_content(message_id,case_id,body) values(new.id,new.case_id,trim(current_setting('request.support.body')));
 update support_private.case_clock set
 first_response_at=case when new.from_staff then coalesce(first_response_at,new.created_at) else first_response_at end,
 first_breach=first_breach or (history_complete and new.from_staff and first_response_at is null and extract(epoch from(new.created_at-started_at))>first_target_seconds),
 last_information_request_at=case when new.information_request then new.created_at when not new.from_staff then null else last_information_request_at end,
 paused_seconds=paused_seconds+case when not new.from_staff and paused_at is not null then extract(epoch from(now_at-paused_at)) else 0 end,
 paused_at=case when not new.from_staff then null when new.information_request and status='WAITING_FOR_USER' then coalesce(paused_at,now_at) else paused_at end,updated_at=now_at where case_id=new.case_id;
 insert into support_private.clock_events(case_id,event,actor_id,priority,status,paused_seconds,first_breach,resolution_breach) select case_id,case when new.from_staff then 'staff.replied' else 'owner.replied' end,new.sender_id,priority,status,paused_seconds,first_breach,resolution_breach from support_private.case_clock where case_id=new.case_id;
 insert into support_private.alerts(case_id,message_id,recipient_id)
 select new.case_id,new.id,owner_id from support_private.case_access where case_id=new.case_id and new.from_staff and owner_id<>new.sender_id
 union
 select new.case_id,new.id,assigned_to from support_private.case_access where case_id=new.case_id and not new.from_staff and assigned_to is not null and assigned_to<>new.sender_id
 union
 select new.case_id,new.id,staff_id from support_private.case_staff where case_id=new.case_id and revoked_at is null and not new.from_staff and staff_id<>new.sender_id;
 return new;end$$;
revoke all on function support_private.message_created() from public,anon,authenticated,castly_api;
create trigger content_and_notifications after insert on support_private.messages for each row execute function support_private.message_created();
-- Legacy note API stays compatible; sensitive payloads move out of immutable metadata.
insert into support_private.note_content(note_id,case_id,body) select id,case_id,note from admin_private.case_notes;
update admin_private.case_notes set note='[Content stored separately]';
create function support_private.note_separate() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 perform support_private.lock_case(new.case_id);
 if exists(select 1 from support_private.case_clock where case_id=new.case_id and status='CLOSED') then raise check_violation using message='Reopen case before appending notes';end if;
 insert into support_private.note_content(note_id,case_id,body) values(new.id,new.case_id,new.note);
 new.note:='[Content stored separately]';return new;end$$;
revoke all on function support_private.note_separate() from public,anon,authenticated,castly_api;
create trigger separate_content before insert on admin_private.case_notes for each row execute function support_private.note_separate();
insert into admin_private.role_permissions(role,permission) values('SUPER_ADMIN','privacy.read'),('SUPER_ADMIN','privacy.manage'),('OPERATIONS_ADMIN','privacy.read'),('OPERATIONS_ADMIN','privacy.manage');

create table support_private.owner_designations(
 id uuid primary key default gen_random_uuid(),case_id uuid not null references support_private.case_access,
 owner_id uuid not null references public.users(id),actor_id uuid not null default private.request_user_id(),
 request_key uuid not null,created_at timestamptz not null default clock_timestamp(),unique(actor_id,request_key));
alter table support_private.owner_designations enable row level security;
revoke all on support_private.owner_designations from public,anon,authenticated;
grant select on support_private.owner_designations to castly_api;
grant insert(case_id,owner_id,request_key) on support_private.owner_designations to castly_api;
create policy designation_read on support_private.owner_designations for select to castly_api using(private.admin_permission('support.read'));
create policy designation_append on support_private.owner_designations for insert to castly_api with check(private.admin_permission('support.manage') and private.admin_mfa_recent() and actor_id=private.request_user_id());
create function support_private.designate_owner() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare c admin_private.support_cases;valid boolean:=false;begin
 perform support_private.lock_case(new.case_id);
 select * into strict c from admin_private.support_cases where id=new.case_id;
 if c.category='investigation' then raise insufficient_privilege using message='Investigations remain confidential; use a separate support case';end if;
 if exists(select 1 from support_private.case_access where case_id=c.id and owner_id is not null and owner_id<>new.owner_id) then raise check_violation using message='Case owner cannot be transferred';end if;
 if c.category in('user','talent') then valid:=new.owner_id=c.resource_id;
 elsif c.category in('booking','dispute','report','subscription') then
 valid:=exists(select 1 from admin_private.ops_records o where o.kind=c.category and o.id=c.resource_id and new.owner_id in(o.client_id,o.talent_id));
 elsif c.category='verification' then valid:=exists(select 1 from admin_private.verification_summaries v where v.request_id=c.resource_id and v.user_id=new.owner_id);
 elsif c.category='restriction' then valid:=exists(select 1 from enforcement_private.decisions d where d.id=c.resource_id and d.user_id=new.owner_id);
 elsif c.category='appeal' then valid:=exists(select 1 from enforcement_private.appeals a where a.id=c.resource_id and a.user_id=new.owner_id);end if;
 if not valid then raise insufficient_privilege using message='Owner must be an authorized related participant';end if;
 perform support_private.audit('support.owner.designated',c.id);
 update support_private.case_access set owner_id=new.owner_id where case_id=c.id;
 insert into support_private.clock_events(case_id,event,actor_id,priority,status,paused_seconds,first_breach,resolution_breach)
 select case_id,'owner.designated',private.request_user_id(),priority,status,paused_seconds,first_breach,resolution_breach from support_private.case_clock where case_id=c.id;
 return new;end$$;
revoke all on function support_private.designate_owner() from public,anon,authenticated,castly_api;
create trigger designate after insert on support_private.owner_designations for each row execute function support_private.designate_owner();
create function support_private.policy_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 perform pg_advisory_xact_lock(730001);
 if coalesce(current_setting('request.support.policy_version',true),'')<>(select version::text from support_private.policy_versions order by version desc limit 1) then raise exception 'Policy changed; reload' using errcode='40001';end if;
 perform support_private.audit('privacy.policy.versioned',null);return new;end$$;
revoke all on function support_private.policy_guard() from public,anon,authenticated,castly_api;
create trigger guard before insert on support_private.policy_versions for each row execute function support_private.policy_guard();
create table support_private.staff_commands(
 id uuid primary key default gen_random_uuid(),case_id uuid not null references support_private.case_access,
 staff_id uuid not null,revoke boolean not null,actor_id uuid not null default private.request_user_id(),request_key uuid not null,
 created_at timestamptz not null default clock_timestamp(),unique(actor_id,request_key));
alter table support_private.staff_commands enable row level security;
revoke all on support_private.staff_commands from public,anon,authenticated;
grant select on support_private.staff_commands to castly_api;
grant insert(case_id,staff_id,revoke,request_key) on support_private.staff_commands to castly_api;
create policy command_read on support_private.staff_commands for select to castly_api using(private.admin_permission('support.read') and exists(select 1 from support_private.case_access a where a.case_id=staff_commands.case_id));
create policy command_append on support_private.staff_commands for insert to castly_api with check(private.admin_permission('support.manage') and private.admin_mfa_recent() and actor_id=private.request_user_id());
create function support_private.staff_command() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 perform support_private.lock_case(new.case_id);
 if not exists(select 1 from support_private.case_access where case_id=new.case_id and not confidential) then raise insufficient_privilege using message='Reviewable public support case required';end if;
 if new.revoke then update support_private.case_staff set revoked_at=clock_timestamp() where case_id=new.case_id and staff_id=new.staff_id;
 else insert into support_private.case_staff(case_id,staff_id) values(new.case_id,new.staff_id) on conflict(case_id,staff_id) do update set revoked_at=null;end if;
 return new;end$$;
revoke all on function support_private.staff_command() from public,anon,authenticated,castly_api;
create trigger process after insert on support_private.staff_commands for each row execute function support_private.staff_command();
commit;
