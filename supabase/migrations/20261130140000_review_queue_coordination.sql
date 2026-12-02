-- Coordination only. No new reviewer, source decision, account enforcement or evidence permission.
begin;
create schema review_private;
revoke all on schema review_private from public,anon,authenticated;
grant usage on schema review_private to castly_api;
create table review_private.tasks(
 kind text not null check(kind in('report','dispute')),resource_id uuid not null,
 scope text not null check(scope=case when kind='report' then 'moderation' else 'disputes' end),
 source_status text not null,source_created_at timestamptz not null,
 assigned_to uuid,priority text not null default 'NORMAL' check(priority in('LOW','NORMAL','HIGH','URGENT')),
 severity text check(severity in('LOW','MEDIUM','HIGH','CRITICAL')),
 severity_rank smallint generated always as(case severity when 'CRITICAL' then 0 when 'HIGH' then 1 when 'MEDIUM' then 2 when 'LOW' then 3 else 4 end) stored,
 priority_rank smallint generated always as(case priority when 'URGENT' then 0 when 'HIGH' then 1 when 'NORMAL' then 2 else 3 end) stored,
 version bigint not null default 1,reason_case_id uuid references admin_private.support_cases(id),
 updated_at timestamptz not null default clock_timestamp(),primary key(kind,resource_id),
 foreign key(assigned_to,scope) references trust_private.reviewers(user_id,scope) on delete set null(assigned_to));
create index review_queue_order on review_private.tasks(kind,severity_rank,priority_rank,source_created_at,resource_id);
create index review_queue_assignment on review_private.tasks(kind,assigned_to,source_status,resource_id);
create table review_private.history(id bigint generated always as identity primary key,kind text not null,resource_id uuid not null,
 actor_id uuid,assigned_to uuid,priority text not null,severity text,source_status text not null,version bigint not null,
 request_key uuid,action text not null check(action in('SOURCE_OBSERVATION','ADMIN_COORDINATION')),reason_case_id uuid,occurred_at timestamptz not null default clock_timestamp(),foreign key(kind,resource_id) references review_private.tasks,unique(actor_id,request_key));
create index review_history_target on review_private.history(kind,resource_id,id);
alter table review_private.tasks enable row level security;
alter table review_private.history enable row level security;
revoke all on all tables in schema review_private from public,anon,authenticated;
grant select on review_private.tasks,review_private.history to castly_api;
grant insert(kind,resource_id,source_status,source_created_at) on review_private.tasks to castly_api;
grant update(source_status,assigned_to,priority,severity,version,reason_case_id,updated_at) on review_private.tasks to castly_api;
grant insert on review_private.history to castly_api;
grant usage on sequence review_private.history_id_seq to castly_api;
create function review_private.allowed(k text) returns boolean language sql stable security invoker set search_path=pg_catalog as $$
 select private.admin_permission(case when k='report' then 'reports.review' else 'bookings.manage' end)
 and trust_private.is_reviewer(case when k='report' then 'moderation' else 'disputes' end)
$$;
revoke all on function review_private.allowed(text) from public,anon,authenticated;
grant execute on function review_private.allowed(text) to castly_api;
create policy task_read on review_private.tasks for select to castly_api using(pg_trigger_depth()>0 or review_private.allowed(kind));
create policy task_source on review_private.tasks for insert to castly_api with check(pg_trigger_depth()>0);
create policy task_change on review_private.tasks for update to castly_api using(pg_trigger_depth()>0 or (review_private.allowed(kind) and private.admin_mfa_recent())) with check(pg_trigger_depth()>0 or (review_private.allowed(kind) and private.admin_mfa_recent()));
create policy history_read on review_private.history for select to castly_api using(review_private.allowed(kind));
create policy history_source on review_private.history for insert to castly_api with check(pg_trigger_depth()>0);
create function review_private.task_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare required_permission text;begin
 if current_user='castly_api' and pg_trigger_depth()<2 then
  if tg_op='INSERT' then raise insufficient_privilege using message='Existing source report or dispute required';end if;
  if not review_private.allowed(old.kind) or not private.admin_mfa_recent() then raise insufficient_privilege using message='Recent MFA and existing reviewer roster required';end if;
  if (to_jsonb(new)-array['assigned_to','priority','severity','version','reason_case_id','updated_at','scope','severity_rank','priority_rank']) is distinct from (to_jsonb(old)-array['assigned_to','priority','severity','version','reason_case_id','updated_at','scope','severity_rank','priority_rank']) then raise insufficient_privilege using message='Source review facts cannot be changed';end if;
  if new.version<>old.version+1 then raise exception 'Review assignment changed; reload' using errcode='40001';end if;
  if new.reason_case_id is null or not exists(select 1 from admin_private.support_cases c where c.id=new.reason_case_id and c.resource_id=new.resource_id and c.category=case when new.kind='report' then 'investigation' else 'dispute' end and c.status<>'CLOSED')
    or not exists(select 1 from admin_private.case_notes n where n.case_id=new.reason_case_id and n.actor_id=private.request_user_id() and n.request_key=nullif(current_setting('request.review.note_key',true),'')::uuid)
    then raise insufficient_privilege using message='Documented reason in an authorized source case required';end if;
  perform support_private.audit('review.queue.changed',new.resource_id);
  if new.assigned_to is not null then
   if not pg_try_advisory_xact_lock(hashtextextended('admin:'||new.assigned_to,0)) then raise exception 'Reviewer authority is changing; reload and retry' using errcode='40001';end if;
   required_permission:=case when new.kind='report' then 'reports.review' else 'bookings.manage' end;
   if not exists(select 1 from admin_private.authorizations a join admin_private.role_permissions p on p.role=any(a.roles) where a.user_id=new.assigned_to and a.state='active' and p.permission=required_permission) then raise insufficient_privilege using message='Active source-review authority required';end if;
   if (new.kind='report' and exists(select 1 from public.safety_reports r where r.id=new.resource_id and new.assigned_to in(r.reporter_id,r.subject_id))) or (new.kind='dispute' and exists(select 1 from public.booking_disputes d where d.id=new.resource_id and new.assigned_to in(d.owner_id,d.counterparty_id))) then raise insufficient_privilege using message='Independent source reviewer required';end if;
   -- The composite FK also serializes concurrent removal from the original reviewer roster.
  end if;
 else
  if tg_op='UPDATE' then new.version:=old.version+1;end if;
 end if;
 new.scope:=case when new.kind='report' then 'moderation' else 'disputes' end;new.updated_at:=clock_timestamp();return new;end$$;
revoke all on function review_private.task_guard() from public,anon,authenticated,castly_api;
create trigger guard before insert or update on review_private.tasks for each row execute function review_private.task_guard();
create function review_private.task_history() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 insert into review_private.history(kind,resource_id,actor_id,assigned_to,priority,severity,source_status,version,request_key,action,reason_case_id)
 values(new.kind,new.resource_id,private.request_user_id(),new.assigned_to,new.priority,new.severity,new.source_status,new.version,case when pg_trigger_depth()=1 and current_user='castly_api' then nullif(current_setting('request.review.note_key',true),'')::uuid end,case when pg_trigger_depth()=1 and current_user='castly_api' then 'ADMIN_COORDINATION' else 'SOURCE_OBSERVATION' end,new.reason_case_id);return new;end$$;
create function review_private.history_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user='castly_api' and pg_trigger_depth()<2 then raise insufficient_privilege using message='Source review transition required';end if;return new;end$$;
revoke all on function review_private.task_history(),review_private.history_guard() from public,anon,authenticated,castly_api;
create trigger source_only before insert on review_private.history for each row execute function review_private.history_guard();
create trigger history after insert or update on review_private.tasks for each row execute function review_private.task_history();
insert into review_private.tasks(kind,resource_id,source_status,source_created_at) select 'report',id,status,created_at from public.safety_reports;
insert into review_private.tasks(kind,resource_id,source_status,source_created_at) select 'dispute',id,status,created_at from public.booking_disputes;
create function review_private.source_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare k text:=case when tg_table_name='safety_reports' then 'report' else 'dispute' end;begin
 if tg_op='INSERT' then insert into review_private.tasks(kind,resource_id,source_status,source_created_at) values(k,new.id,new.status,new.created_at);
 elsif old.status is distinct from new.status then update review_private.tasks set source_status=new.status where kind=k and resource_id=new.id;end if;return new;end$$;
revoke all on function review_private.source_project() from public,anon,authenticated,castly_api;
create trigger review_coordination after insert or update on public.safety_reports for each row execute function review_private.source_project();
create trigger review_coordination after insert or update on public.booking_disputes for each row execute function review_private.source_project();
-- Revocation/removal of a source-review permission cannot leave an apparently assigned task.
create function review_private.authority_changed() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if old.state is distinct from new.state or old.roles is distinct from new.roles then
  update review_private.tasks t set assigned_to=null where t.assigned_to=new.user_id and (new.state<>'active' or not exists(select 1 from admin_private.role_permissions p where p.role=any(new.roles) and p.permission=case when t.kind='report' then 'reports.review' else 'bookings.manage' end));
 end if;return new;end$$;
revoke all on function review_private.authority_changed() from public,anon,authenticated,castly_api;
create trigger review_authority after update on admin_private.authorizations for each row execute function review_private.authority_changed();
commit;
