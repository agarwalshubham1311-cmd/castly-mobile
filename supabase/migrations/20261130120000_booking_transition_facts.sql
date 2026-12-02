-- Prospective facts and optional cancellation metadata. Original booking authorization is unchanged.
begin;
create schema marketplace_private;
revoke all on schema marketplace_private from public,anon,authenticated;
grant usage on schema marketplace_private to castly_api;
create table marketplace_private.booking_facts(
 booking_id uuid primary key references public.bookings(id) on delete cascade,
 client_id uuid not null,talent_id uuid not null,requested_at timestamptz not null,
 category_at_request text,public_region_at_request text,
 status public.booking_status not null,accepted_at timestamptz,declined_at timestamptz,cancelled_at timestamptz,completed_at timestamptz,
 complete_transition_history boolean not null,observed_at timestamptz not null default clock_timestamp());
create index booking_facts_cohort on marketplace_private.booking_facts(requested_at,booking_id);
create index booking_facts_client_cohort on marketplace_private.booking_facts(client_id,requested_at,booking_id);
create index booking_facts_talent_cohort on marketplace_private.booking_facts(talent_id,requested_at,booking_id);
create table marketplace_private.booking_transitions(
 id bigint generated always as identity primary key,booking_id uuid not null references public.bookings(id) on delete cascade,
 client_id uuid not null,talent_id uuid not null,actor_id uuid,status public.booking_status not null,
 occurred_at timestamptz not null default clock_timestamp(),unique(booking_id,status));
create index booking_transition_history on marketplace_private.booking_transitions(booking_id,id);
create table marketplace_private.cancellation_reasons(
 booking_id uuid primary key references public.bookings(id) on delete cascade,client_id uuid not null,talent_id uuid not null,
 actor_id uuid,code text not null check(code in('SCHEDULE_CONFLICT','CLIENT_REQUEST','TALENT_UNAVAILABLE','REQUIREMENTS_CHANGED','MUTUAL_AGREEMENT','PERSONAL_EMERGENCY','COMMUNICATION_ISSUE','SAFETY_CONCERN','OTHER','NOT_SPECIFIED')),
 explanation text check(explanation is null or length(explanation)<=500),created_at timestamptz not null default clock_timestamp());
alter table marketplace_private.booking_facts enable row level security;
alter table marketplace_private.booking_transitions enable row level security;
alter table marketplace_private.cancellation_reasons enable row level security;
revoke all on all tables in schema marketplace_private from public,anon,authenticated;
grant select on all tables in schema marketplace_private to castly_api;
grant insert on marketplace_private.booking_facts,marketplace_private.booking_transitions,marketplace_private.cancellation_reasons to castly_api;
grant update(status,accepted_at,declined_at,cancelled_at,completed_at,observed_at) on marketplace_private.booking_facts to castly_api;
grant usage on sequence marketplace_private.booking_transitions_id_seq to castly_api;
create policy facts_read on marketplace_private.booking_facts for select to castly_api using(pg_trigger_depth()>0 or (select private.request_user_id()) in(client_id,talent_id) or (select private.admin_permission('bookings.read')) or (select private.admin_permission('analytics.read')));
create policy transitions_read on marketplace_private.booking_transitions for select to castly_api using(private.request_user_id() in(client_id,talent_id) or private.admin_permission('bookings.read'));
-- Explanations are case-private source data, never available through analytics permissions.
create policy reasons_read on marketplace_private.cancellation_reasons for select to castly_api using(private.request_user_id() in(client_id,talent_id) or private.admin_permission('bookings.read'));
create policy facts_source on marketplace_private.booking_facts for insert to castly_api with check(pg_trigger_depth()>0);
create policy facts_update on marketplace_private.booking_facts for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy transitions_source on marketplace_private.booking_transitions for insert to castly_api with check(pg_trigger_depth()>0);
create policy reasons_source on marketplace_private.cancellation_reasons for insert to castly_api with check(pg_trigger_depth()>0);
create function marketplace_private.source_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user='castly_api' and pg_trigger_depth()<2 then raise insufficient_privilege using message='Booking source transition required';end if;return new;end$$;
revoke all on function marketplace_private.source_guard() from public,anon,authenticated,castly_api;
create trigger source_only before insert or update on marketplace_private.booking_facts for each row execute function marketplace_private.source_guard();
create trigger source_only before insert on marketplace_private.booking_transitions for each row execute function marketplace_private.source_guard();
create trigger source_only before insert on marketplace_private.cancellation_reasons for each row execute function marketplace_private.source_guard();
-- Existing creation times are real facts. Historical outcome times and request dimensions are unknown.
insert into marketplace_private.booking_facts(booking_id,client_id,talent_id,requested_at,status,complete_transition_history)
 select id,client_id,talent_id,created_at,status,false from public.bookings;
create function marketplace_private.observe_booking() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$
 declare observed timestamptz:=clock_timestamp();reason_code text;reason_text text;
 begin
 if tg_op='INSERT' then
  insert into marketplace_private.booking_facts(booking_id,client_id,talent_id,requested_at,status,complete_transition_history,category_at_request,public_region_at_request)
  select new.id,new.client_id,new.talent_id,new.created_at,new.status,new.status='requested',p.category_id,p.city from public.talent_profiles p where p.id=new.talent_id and p.published;
  -- Owner fixtures may create historical/invisible profiles; never fabricate request dimensions.
  if not found then insert into marketplace_private.booking_facts(booking_id,client_id,talent_id,requested_at,status,complete_transition_history) values(new.id,new.client_id,new.talent_id,new.created_at,new.status,new.status='requested');end if;
 elsif old.status is not distinct from new.status then return new;
 else
  update marketplace_private.booking_facts set status=new.status,
   accepted_at=case when new.status='accepted' then observed else accepted_at end,
   declined_at=case when new.status='declined' then observed else declined_at end,
   cancelled_at=case when new.status='cancelled' then observed else cancelled_at end,
   completed_at=case when new.status='completed' then observed else completed_at end,observed_at=observed where booking_id=new.id;
 end if;
 insert into marketplace_private.booking_transitions(booking_id,client_id,talent_id,actor_id,status,occurred_at) values(new.id,new.client_id,new.talent_id,private.request_user_id(),new.status,observed);
 if tg_op='UPDATE' and new.status='cancelled' then
  reason_code:=coalesce(nullif(current_setting('request.booking.cancel_code',true),''),'NOT_SPECIFIED');
  reason_text:=nullif(trim(current_setting('request.booking.cancel_explanation',true)),'');
  insert into marketplace_private.cancellation_reasons(booking_id,client_id,talent_id,actor_id,code,explanation) values(new.id,new.client_id,new.talent_id,private.request_user_id(),reason_code,reason_text);
 end if;
 return new;end$$;
revoke all on function marketplace_private.observe_booking() from public,anon,authenticated,castly_api;
create trigger marketplace_observed after insert or update on public.bookings for each row execute function marketplace_private.observe_booking();
commit;
