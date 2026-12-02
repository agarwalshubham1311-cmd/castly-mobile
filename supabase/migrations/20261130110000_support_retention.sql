-- Dedicated, disabled-by-default retention identity. No ordinary administrator can purge data.
begin;
do $$begin if not exists(select 1 from pg_roles where rolname='castly_retention_worker') then
 create role castly_retention_worker nologin noinherit nosuperuser nobypassrls nocreatedb nocreaterole noreplication;
end if;end$$;
grant usage on schema support_private to castly_retention_worker;
create table support_private.legal_holds(
 id uuid primary key default gen_random_uuid(),case_id uuid not null references support_private.case_access,
 actor_id uuid not null default private.request_user_id(),request_key uuid not null,reason text not null check(length(trim(reason)) between 3 and 1000),
 created_at timestamptz not null default clock_timestamp(),unique(actor_id,request_key));
create index support_holds_case on support_private.legal_holds(case_id,id);
create table support_private.hold_releases(
 id uuid primary key default gen_random_uuid(),hold_id uuid not null unique references support_private.legal_holds,
 actor_id uuid not null default private.request_user_id(),request_key uuid not null,reason text not null check(length(trim(reason)) between 3 and 1000),
 created_at timestamptz not null default clock_timestamp(),unique(actor_id,request_key));
create table support_private.privacy_requests(
 id uuid primary key default gen_random_uuid(),case_id uuid not null references support_private.case_access,
 requester_id uuid not null default private.request_user_id(),request_key uuid not null,
 kind text not null check(kind in('REDACT_CASE_CONTENT','ACCESS_REVIEW')),created_at timestamptz not null default clock_timestamp(),unique(requester_id,request_key));
create index support_privacy_case on support_private.privacy_requests(case_id,id);
create table support_private.privacy_decisions(
 id uuid primary key default gen_random_uuid(),request_id uuid not null unique references support_private.privacy_requests,
 actor_id uuid not null default private.request_user_id(),approved boolean not null,
 code text not null check(code in('APPROVED_CONTENT_ERASURE','ACCESS_PROVIDED','LEGAL_HOLD','ACTIVE_CASE','SOURCE_OBLIGATION','DECLINED_PERMISSION')),
 request_key uuid not null,created_at timestamptz not null default clock_timestamp(),unique(actor_id,request_key));
create table support_private.retention_runs(
 id uuid primary key,requested_case_limit integer not null check(requested_case_limit between 1 and 100),
 requested_row_limit integer not null check(requested_row_limit between 1 and 500),dry_run boolean not null,
 policy_version bigint not null references support_private.policy_versions,created_at timestamptz not null default clock_timestamp(),completed_at timestamptz,
 checked_cases integer not null default 0,candidate_messages integer not null default 0,candidate_notes integer not null default 0,projection_warnings integer not null default 0,redacted_messages integer not null default 0,redacted_notes integer not null default 0,
 previous_cursor uuid,new_cursor uuid,status text not null default 'STARTED' check(status in('STARTED','COMPLETED','SKIPPED_BUSY')));
create table support_private.retention_events(
 id bigint generated always as identity primary key,run_id uuid not null references support_private.retention_runs,
 case_id uuid not null references support_private.case_access,kind text not null check(kind in('message','note')),
 content_id uuid not null,created_at timestamptz not null default clock_timestamp(),unique(kind,content_id));
create index support_retention_case on support_private.retention_events(case_id,id);
create table support_private.content_state(
 case_id uuid primary key references support_private.case_access,messages bigint not null default 0 check(messages>=0),notes bigint not null default 0 check(notes>=0));
create index support_retention_pending on support_private.content_state(case_id) where messages+notes>0;
create table support_private.retention_progress(
 scope text primary key check(scope='case_content'),after_case uuid not null default '00000000-0000-0000-0000-000000000000',
 batches bigint not null default 0,updated_at timestamptz not null default clock_timestamp());
insert into support_private.retention_progress(scope) values('case_content');
-- Existing real content only, no fabricated case history or erasure facts.
insert into support_private.content_state(case_id,messages,notes)
 select a.case_id,coalesce(m.n,0),coalesce(n.n,0) from support_private.case_access a
 left join(select case_id,count(*) n from support_private.message_content where body is not null group by case_id)m using(case_id)
 left join(select case_id,count(*) n from support_private.note_content where body is not null group by case_id)n using(case_id);
create function support_private.content_state_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare delta integer;begin
 delta:=case when tg_op='INSERT' and new.body is not null then 1 when tg_op='UPDATE' and old.body is not null and new.body is null then -1 else 0 end;
 if delta=0 then return new;end if;
 if delta<0 then
 update support_private.content_state set messages=messages+case when tg_table_name='message_content' then delta else 0 end,notes=notes+case when tg_table_name='note_content' then delta else 0 end where case_id=new.case_id;
 if not found then raise check_violation using message='Content projection is missing; reconcile before retention';end if;return new;end if;
 insert into support_private.content_state(case_id,messages,notes) values(new.case_id,case when tg_table_name='message_content' then delta else 0 end,case when tg_table_name='note_content' then delta else 0 end)
 on conflict(case_id) do update set messages=content_state.messages+excluded.messages,notes=content_state.notes+excluded.notes;
 return new;end$$;
revoke all on function support_private.content_state_project() from public,anon,authenticated,castly_api,castly_retention_worker;
create trigger retention_count after insert or update on support_private.message_content for each row execute function support_private.content_state_project();
create trigger retention_count after insert or update on support_private.note_content for each row execute function support_private.content_state_project();
create function support_private.retention_eligible(case_ref uuid) returns boolean language plpgsql volatile security invoker set search_path=pg_catalog as $$declare c_closed timestamptz;is_confidential boolean;days_to_keep integer;source_ref record;booking_ref uuid;begin
 if current_user='castly_retention_worker' then
  for source_ref in select source_kind,source_id from support_private.case_sources where case_id=case_ref loop
   if source_ref.source_kind='booking' then booking_ref:=source_ref.source_id;else select booking_id into booking_ref from support_private.source_obligations where dispute_id=source_ref.source_id;end if;
   if booking_ref is not null then perform pg_advisory_xact_lock(hashtextextended('support-obligation:booking:'||booking_ref,7300));end if;
   if source_ref.source_kind='dispute' then perform pg_advisory_xact_lock(hashtextextended('support-obligation:dispute:'||source_ref.source_id,7300));end if;
  end loop;
 end if;
 select c.closed_at,a.confidential into c_closed,is_confidential from support_private.case_clock c join support_private.case_access a using(case_id) where c.case_id=case_ref;
 if c_closed is null then return false;end if;
 if exists(select 1 from support_private.legal_holds h where h.case_id=case_ref and not exists(select 1 from support_private.hold_releases r where r.hold_id=h.id)) then return false;end if;
 if exists(select 1 from support_private.case_sources s join support_private.source_obligations o on (s.source_kind='dispute' and o.dispute_id=s.source_id) or (s.source_kind='booking' and o.booking_id=s.source_id) where s.case_id=case_ref and (o.blocked or o.appeal_until>clock_timestamp() or o.retain_until>clock_timestamp())) then return false;end if;
 select case when is_confidential then p.investigation_days else p.routine_days end into days_to_keep from support_private.policy_versions p order by version desc limit 1;
 return c_closed<=clock_timestamp()-days_to_keep*interval '1 day' or exists(
  select 1 from support_private.privacy_requests q join support_private.privacy_decisions d on d.request_id=q.id where q.case_id=case_ref and q.kind='REDACT_CASE_CONTENT' and d.approved);
end$$;
revoke all on function support_private.retention_eligible(uuid) from public,anon,authenticated;
grant execute on function support_private.retention_eligible(uuid) to castly_api,castly_retention_worker;
grant execute on function support_private.lock_case(uuid) to castly_retention_worker;
grant select(case_id,confidential) on support_private.case_access to castly_retention_worker;
grant select(case_id,closed_at) on support_private.case_clock to castly_retention_worker;
grant select(version,routine_days,investigation_days,analytics_months,audit_years) on support_private.policy_versions to castly_retention_worker;
create policy retention_access on support_private.case_access for select to castly_retention_worker using(true);
create policy retention_clock on support_private.case_clock for select to castly_retention_worker using(true);
create policy retention_policy on support_private.policy_versions for select to castly_retention_worker using(true);
alter table support_private.legal_holds enable row level security;
alter table support_private.hold_releases enable row level security;
alter table support_private.privacy_requests enable row level security;
alter table support_private.privacy_decisions enable row level security;
alter table support_private.retention_runs enable row level security;
alter table support_private.retention_events enable row level security;
alter table support_private.content_state enable row level security;
alter table support_private.retention_progress enable row level security;
revoke all on all tables in schema support_private from public,anon,authenticated;
grant select on support_private.legal_holds,support_private.hold_releases,support_private.privacy_requests,support_private.privacy_decisions,support_private.retention_runs,support_private.retention_events,support_private.content_state to castly_api;
grant insert(case_id,request_key,reason) on support_private.legal_holds to castly_api;
grant insert(hold_id,request_key,reason) on support_private.hold_releases to castly_api;
grant insert(case_id,request_key,kind) on support_private.privacy_requests to castly_api;
grant insert(request_id,request_key,approved,code) on support_private.privacy_decisions to castly_api;
grant insert(case_id,messages,notes),update(messages,notes) on support_private.content_state to castly_api,castly_retention_worker;
grant select(case_id,messages,notes) on support_private.content_state to castly_retention_worker;
grant select on support_private.retention_progress,support_private.retention_runs,support_private.retention_events to castly_retention_worker;
grant insert(id,requested_case_limit,requested_row_limit,dry_run),update(previous_cursor,completed_at,checked_cases,candidate_messages,candidate_notes,projection_warnings,redacted_messages,redacted_notes,new_cursor,status) on support_private.retention_runs to castly_retention_worker;
grant insert(run_id,case_id,kind,content_id) on support_private.retention_events to castly_retention_worker;
grant usage on sequence support_private.retention_events_id_seq to castly_retention_worker;
grant update(after_case,batches,updated_at) on support_private.retention_progress to castly_retention_worker;
grant select(id,case_id) on support_private.legal_holds to castly_retention_worker;
grant select(hold_id) on support_private.hold_releases to castly_retention_worker;
grant select(id,case_id,kind) on support_private.privacy_requests to castly_retention_worker;
grant select(request_id,approved) on support_private.privacy_decisions to castly_retention_worker;
grant select(message_id,case_id,redacted_at),update(body,redacted_at,redaction_command) on support_private.message_content to castly_retention_worker;
grant select(note_id,case_id,redacted_at),update(body,redacted_at,redaction_command) on support_private.note_content to castly_retention_worker;
create policy hold_read on support_private.legal_holds for select to castly_api using(private.admin_permission('privacy.read') and exists(select 1 from support_private.case_access a where a.case_id=legal_holds.case_id));
create policy hold_append on support_private.legal_holds for insert to castly_api with check(actor_id=private.request_user_id() and private.admin_permission('privacy.manage') and private.admin_mfa_recent());
create policy release_read on support_private.hold_releases for select to castly_api using(exists(select 1 from support_private.legal_holds h where h.id=hold_id));
create policy release_append on support_private.hold_releases for insert to castly_api with check(actor_id=private.request_user_id() and private.admin_permission('privacy.manage') and private.admin_mfa_recent());
create policy request_read on support_private.privacy_requests for select to castly_api using(requester_id=private.request_user_id() or (private.admin_permission('privacy.read') and exists(select 1 from support_private.case_access a where a.case_id=privacy_requests.case_id)));
create policy request_append on support_private.privacy_requests for insert to castly_api with check(requester_id=private.request_user_id() and exists(select 1 from support_private.case_access a where a.case_id=privacy_requests.case_id and a.owner_id=private.request_user_id() and not a.confidential));
create policy decision_read on support_private.privacy_decisions for select to castly_api using(exists(select 1 from support_private.privacy_requests q where q.id=request_id));
create policy decision_append on support_private.privacy_decisions for insert to castly_api with check(actor_id=private.request_user_id() and private.admin_permission('privacy.manage') and private.admin_mfa_recent());
create policy run_read on support_private.retention_runs for select to castly_api using(private.admin_permission('privacy.read'));
create policy event_read on support_private.retention_events for select to castly_api using(private.admin_permission('privacy.read') and exists(select 1 from support_private.case_access a where a.case_id=retention_events.case_id));
create policy state_read on support_private.content_state for select to castly_api using(pg_trigger_depth()>0 or (private.admin_permission('privacy.read') and exists(select 1 from support_private.case_access a where a.case_id=content_state.case_id)));
create policy state_insert on support_private.content_state for insert to castly_api,castly_retention_worker with check(pg_trigger_depth()>0);
create policy state_update on support_private.content_state for update to castly_api,castly_retention_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy worker_state_read on support_private.content_state for select to castly_retention_worker using(true);
create policy worker_holds on support_private.legal_holds for select to castly_retention_worker using(true);
create policy worker_releases on support_private.hold_releases for select to castly_retention_worker using(true);
create policy worker_requests on support_private.privacy_requests for select to castly_retention_worker using(true);
create policy worker_decisions on support_private.privacy_decisions for select to castly_retention_worker using(true);
create policy worker_runs_read on support_private.retention_runs for select to castly_retention_worker using(true);
create policy worker_runs_insert on support_private.retention_runs for insert to castly_retention_worker with check(true);
create policy worker_runs_update on support_private.retention_runs for update to castly_retention_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy worker_events_read on support_private.retention_events for select to castly_retention_worker using(true);
create policy worker_events_insert on support_private.retention_events for insert to castly_retention_worker with check(pg_trigger_depth()>0);
create policy worker_progress_read on support_private.retention_progress for select to castly_retention_worker using(true);
create policy worker_progress_update on support_private.retention_progress for update to castly_retention_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy worker_message_read on support_private.message_content for select to castly_retention_worker using(true);
create policy worker_note_read on support_private.note_content for select to castly_retention_worker using(true);
create policy worker_message_redact on support_private.message_content for update to castly_retention_worker using(support_private.retention_eligible(case_id)) with check(body is null and redacted_at is not null and redaction_command is not null);
create policy worker_note_redact on support_private.note_content for update to castly_retention_worker using(support_private.retention_eligible(case_id)) with check(body is null and redacted_at is not null and redaction_command is not null);
create or replace function support_private.source_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user in('castly_api','castly_retention_worker') and pg_trigger_depth()<2 then raise insufficient_privilege using message='Support source operation required';end if;return new;end$$;
create trigger source_only before insert or update on support_private.content_state for each row execute function support_private.source_guard();
create function support_private.hold_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare case_ref uuid;creator uuid;begin
 if tg_table_name='legal_holds' then case_ref:=new.case_id;
 else select case_id,actor_id into strict case_ref,creator from support_private.legal_holds where id=new.hold_id;
 if creator=private.request_user_id() then raise insufficient_privilege using message='A different authorized administrator must release the hold';end if;end if;
 perform support_private.lock_case(case_ref);
 if not exists(select 1 from support_private.case_access where case_id=case_ref) then raise insufficient_privilege using message='Reviewable case required';end if;
 perform support_private.audit(case when tg_table_name='legal_holds' then 'privacy.hold.created' else 'privacy.hold.released' end,case_ref);
 return new;end$$;
revoke all on function support_private.hold_guard() from public,anon,authenticated,castly_api;
create trigger guard before insert on support_private.legal_holds for each row execute function support_private.hold_guard();
create trigger guard before insert on support_private.hold_releases for each row execute function support_private.hold_guard();
create function support_private.decision_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare q support_private.privacy_requests;begin
 select * into strict q from support_private.privacy_requests where id=new.request_id;
 perform support_private.lock_case(q.case_id);
 if q.requester_id=private.request_user_id() then raise insufficient_privilege using message='Independent privacy review required';end if;
 if (new.approved and ((q.kind='REDACT_CASE_CONTENT' and new.code<>'APPROVED_CONTENT_ERASURE') or (q.kind='ACCESS_REVIEW' and new.code<>'ACCESS_PROVIDED'))) or (not new.approved and new.code in('APPROVED_CONTENT_ERASURE','ACCESS_PROVIDED')) then raise check_violation using message='Approval reason code required';end if;
 perform support_private.audit('privacy.request.reviewed',q.case_id);return new;end$$;
revoke all on function support_private.decision_guard() from public,anon,authenticated,castly_api;
create trigger guard before insert on support_private.privacy_decisions for each row execute function support_private.decision_guard();
create function support_private.redact_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare content_ref uuid;begin
 if current_user='castly_retention_worker' then
 perform support_private.lock_case(old.case_id);
 if not support_private.retention_eligible(old.case_id) or new.body is not null or new.redaction_command is null or not exists(select 1 from support_private.retention_runs r where r.id=new.redaction_command and r.status='STARTED' and not r.dry_run) then raise insufficient_privilege using message='Eligible audited retention command required';end if;
 new.redacted_at:=clock_timestamp();
 if tg_table_name='message_content' then content_ref:=old.message_id;else content_ref:=old.note_id;end if;
 insert into support_private.retention_events(run_id,case_id,kind,content_id) values(new.redaction_command,old.case_id,case when tg_table_name='message_content' then 'message' else 'note' end,content_ref);
 end if;return new;end$$;
revoke all on function support_private.redact_guard() from public,anon,authenticated,castly_api,castly_retention_worker;
create trigger redact before update on support_private.message_content for each row execute function support_private.redact_guard();
create trigger redact before update on support_private.note_content for each row execute function support_private.redact_guard();

create trigger source_only before insert on support_private.retention_events for each row execute function support_private.source_guard();
create trigger source_only before update on support_private.retention_runs for each row execute function support_private.source_guard();
create trigger source_only before update on support_private.retention_progress for each row execute function support_private.source_guard();
create function support_private.retention_prepare() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 perform pg_advisory_xact_lock(730001);
 select version into strict new.policy_version from support_private.policy_versions order by version desc limit 1;
 return new;end$$;
revoke all on function support_private.retention_prepare() from public,anon,authenticated,castly_api,castly_retention_worker;
create trigger prepare before insert on support_private.retention_runs for each row execute function support_private.retention_prepare();
create function support_private.retention_process() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$
 declare progress support_private.retention_progress;candidate record;last_case uuid;remaining integer:=new.requested_row_limit;
 previous_case uuid;checked integer:=0;msgs integer:=0;notes integer:=0;would_msgs integer:=0;would_notes integer:=0;n integer;warnings integer:=0;
 begin
 select * into progress from support_private.retention_progress where scope='case_content' for update skip locked;
 if not found then update support_private.retention_runs set status='SKIPPED_BUSY',completed_at=clock_timestamp() where id=new.id;return new;end if;
 last_case:=progress.after_case;
 for candidate in select cs.case_id,cs.messages,cs.notes from support_private.content_state cs where cs.case_id>progress.after_case and cs.messages+cs.notes>0 order by cs.case_id limit new.requested_case_limit loop
  checked:=checked+1;previous_case:=last_case;last_case:=candidate.case_id;
  if not pg_try_advisory_xact_lock(hashtextextended('support-case:'||candidate.case_id,7300)) then continue;end if;
  if not support_private.retention_eligible(candidate.case_id) then continue;end if;
  select count(*) into n from(select message_id from support_private.message_content where case_id=candidate.case_id and redacted_at is null order by message_id limit remaining)s;
  would_msgs:=would_msgs+n;
  if not new.dry_run then
   update support_private.message_content set body=null,redacted_at=clock_timestamp(),redaction_command=new.id where message_id in(select message_id from support_private.message_content where case_id=candidate.case_id and redacted_at is null order by message_id limit remaining for update skip locked);
   get diagnostics n=row_count;msgs:=msgs+n;
  end if;
  remaining:=remaining-n;
  if remaining>0 then
   select count(*) into n from(select note_id from support_private.note_content where case_id=candidate.case_id and redacted_at is null order by note_id limit remaining)s;
   would_notes:=would_notes+n;
   if not new.dry_run then
    update support_private.note_content set body=null,redacted_at=clock_timestamp(),redaction_command=new.id where note_id in(select note_id from support_private.note_content where case_id=candidate.case_id and redacted_at is null order by note_id limit remaining for update skip locked);
    get diagnostics n=row_count;notes:=notes+n;
   end if;
   remaining:=remaining-n;
  end if;
  if not new.dry_run and not exists(select 1 from support_private.content_state cs where cs.case_id=candidate.case_id and cs.messages+cs.notes>0) then
   insert into support_private.request_fulfillments(request_id,run_id) select q.id,new.id from support_private.privacy_requests q join support_private.privacy_decisions d on d.request_id=q.id where q.case_id=candidate.case_id and d.approved and q.kind='REDACT_CASE_CONTENT' on conflict(request_id) do nothing;
  end if;
  if not new.dry_run and exists(select 1 from support_private.content_state cs where cs.case_id=candidate.case_id and cs.messages+cs.notes>0) and remaining>0 then warnings:=warnings+1;end if;
  if remaining<=0 then
   if not new.dry_run and exists(select 1 from support_private.content_state cs where cs.case_id=candidate.case_id and cs.messages+cs.notes>0) then last_case:=previous_case;end if;
   exit;
  end if;
 end loop;
 if checked=0 then last_case:='00000000-0000-0000-0000-000000000000';end if;
 if not new.dry_run then update support_private.retention_progress set after_case=last_case,batches=batches+1,updated_at=clock_timestamp() where scope='case_content';end if;
 update support_private.retention_runs set status='COMPLETED',completed_at=clock_timestamp(),previous_cursor=progress.after_case,new_cursor=last_case,checked_cases=checked,candidate_messages=would_msgs,candidate_notes=would_notes,projection_warnings=warnings,redacted_messages=msgs,redacted_notes=notes where id=new.id;
 return new;end$$;
revoke all on function support_private.retention_process() from public,anon,authenticated,castly_api,castly_retention_worker;
create trigger process after insert on support_private.retention_runs for each row execute function support_private.retention_process();
create index support_unredacted_messages on support_private.message_content(case_id,message_id) where redacted_at is null;
create index support_unredacted_notes on support_private.note_content(case_id,note_id) where redacted_at is null;
create table support_private.case_sources(case_id uuid primary key references support_private.case_access,source_kind text not null check(source_kind in('booking','dispute')),source_id uuid not null);
create table support_private.source_obligations(dispute_id uuid primary key,booking_id uuid not null,blocked boolean not null,appeal_until timestamptz,retain_until timestamptz not null);
create index support_obligation_booking on support_private.source_obligations(booking_id,dispute_id);
alter table support_private.case_sources enable row level security;
alter table support_private.source_obligations enable row level security;
revoke all on support_private.case_sources,support_private.source_obligations from public,anon,authenticated;
grant select,insert on support_private.case_sources to castly_api;
grant select on support_private.source_obligations to castly_api;
grant insert(dispute_id,booking_id,blocked,appeal_until,retain_until),update(blocked,appeal_until,retain_until) on support_private.source_obligations to castly_api;
grant select on support_private.case_sources,support_private.source_obligations to castly_retention_worker;
create policy case_source_read on support_private.case_sources for select to castly_api using(pg_trigger_depth()>0 or (private.admin_permission('privacy.read') and exists(select 1 from support_private.case_access a where a.case_id=case_sources.case_id)));
create policy obligation_read on support_private.source_obligations for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('privacy.read'));
create policy worker_case_sources on support_private.case_sources for select to castly_retention_worker using(true);
create policy worker_obligations on support_private.source_obligations for select to castly_retention_worker using(true);
create policy case_source_insert on support_private.case_sources for insert to castly_api with check(pg_trigger_depth()>0);
create policy obligation_insert on support_private.source_obligations for insert to castly_api with check(pg_trigger_depth()>0);
create policy obligation_update on support_private.source_obligations for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert on support_private.case_sources for each row execute function support_private.source_guard();
create trigger source_only before insert or update on support_private.source_obligations for each row execute function support_private.source_guard();
insert into support_private.case_sources(case_id,source_kind,source_id) select id,category,resource_id from admin_private.support_cases where category in('booking','dispute');
insert into support_private.source_obligations(dispute_id,booking_id,blocked,appeal_until,retain_until)
 select id,booking_id,status not in('RESOLVED','FINAL_RESOLVED'),case when status='RESOLVED' then resolved_at+interval '30 days' else null end,retention_until from public.booking_disputes;
create function support_private.case_source_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if new.category in('booking','dispute') then insert into support_private.case_sources(case_id,source_kind,source_id) values(new.id,new.category,new.resource_id);end if;return new;end$$;
create function support_private.obligation_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 perform pg_advisory_xact_lock(hashtextextended('support-obligation:booking:'||new.booking_id,7300));
 perform pg_advisory_xact_lock(hashtextextended('support-obligation:dispute:'||new.id,7300));
 insert into support_private.source_obligations(dispute_id,booking_id,blocked,appeal_until,retain_until) values(new.id,new.booking_id,new.status not in('RESOLVED','FINAL_RESOLVED'),case when new.status='RESOLVED' then new.resolved_at+interval '30 days' else null end,new.retention_until)
 on conflict(dispute_id) do update set blocked=excluded.blocked,appeal_until=excluded.appeal_until,retain_until=excluded.retain_until;return new;end$$;
revoke all on function support_private.case_source_project(),support_private.obligation_project() from public,anon,authenticated,castly_api,castly_retention_worker;
create trigger zz_support_source after insert on admin_private.support_cases for each row execute function support_private.case_source_project();
create trigger support_obligation after insert or update on public.booking_disputes for each row execute function support_private.obligation_project();
create table support_private.request_fulfillments(request_id uuid primary key references support_private.privacy_requests,run_id uuid references support_private.retention_runs,completed_at timestamptz not null default clock_timestamp());
alter table support_private.request_fulfillments enable row level security;
revoke all on support_private.request_fulfillments from public,anon,authenticated;
grant select,insert(request_id,run_id) on support_private.request_fulfillments to castly_api,castly_retention_worker;
create policy fulfillment_read on support_private.request_fulfillments for select to castly_api using(exists(select 1 from support_private.privacy_requests q where q.id=request_id));
create policy fulfillment_worker_read on support_private.request_fulfillments for select to castly_retention_worker using(true);
create policy fulfillment_source on support_private.request_fulfillments for insert to castly_api,castly_retention_worker with check(pg_trigger_depth()>0);
create trigger source_only before insert on support_private.request_fulfillments for each row execute function support_private.source_guard();
create function support_private.privacy_request_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 perform support_private.lock_case(new.case_id);return new;end$$;
revoke all on function support_private.privacy_request_guard() from public,anon,authenticated,castly_api;
create trigger guard before insert on support_private.privacy_requests for each row execute function support_private.privacy_request_guard();
create function support_private.privacy_decided() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare case_ref uuid;begin
 if not new.approved then return new;end if;
 select case_id into strict case_ref from support_private.privacy_requests where id=new.request_id;
 if new.code='ACCESS_PROVIDED' or not exists(select 1 from support_private.content_state where case_id=case_ref and messages+notes>0) then insert into support_private.request_fulfillments(request_id) values(new.request_id);end if;
 return new;end$$;
revoke all on function support_private.privacy_decided() from public,anon,authenticated,castly_api;
create trigger fulfillment after insert on support_private.privacy_decisions for each row execute function support_private.privacy_decided();
commit;
