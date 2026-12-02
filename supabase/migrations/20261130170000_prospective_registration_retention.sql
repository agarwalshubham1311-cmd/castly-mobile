begin;
-- Deliberately a consent-at-registration subset, not retention of every registered account.
create table engagement_analytics.registrations(
 subject_key text primary key check(subject_key ~ '^[a-f0-9]{64}$'),user_id uuid not null unique references public.users(id) on delete cascade,
 registered_day date not null,eligible boolean not null,activated boolean not null default false,
 d1 boolean not null default false,d7 boolean not null default false,d30 boolean not null default false);
create table engagement_analytics.registration_cells(
 day date not null,shard integer not null check(shard between 0 and 15),metric text not null check(metric in('enrolled','activated','d1','d7','d30')),
 value bigint not null check(value>=0),updated_at timestamptz not null default clock_timestamp(),primary key(day,shard,metric));
alter table engagement_analytics.registrations enable row level security;
alter table engagement_analytics.registration_cells enable row level security;
revoke all on engagement_analytics.registrations,engagement_analytics.registration_cells from public,anon,authenticated;
grant select,delete,insert(subject_key,user_id,registered_day,eligible),update(activated,d1,d7,d30) on engagement_analytics.registrations to castly_api,castly_engagement_worker;
grant select,delete,insert(day,shard,metric,value),update(value,updated_at) on engagement_analytics.registration_cells to castly_api,castly_engagement_worker;
create policy registration_source_read on engagement_analytics.registrations for select to castly_api,castly_engagement_worker using(pg_trigger_depth()>0);
create policy registration_source_insert on engagement_analytics.registrations for insert to castly_api with check(pg_trigger_depth()>0);
create policy registration_source_update on engagement_analytics.registrations for update to castly_api,castly_engagement_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy registration_source_delete on engagement_analytics.registrations for delete to castly_api,castly_engagement_worker using(pg_trigger_depth()>0);
create policy registration_cells_read on engagement_analytics.registration_cells for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('analytics.read'));
create policy registration_cells_worker_read on engagement_analytics.registration_cells for select to castly_engagement_worker using(pg_trigger_depth()>0);
create policy registration_cells_insert on engagement_analytics.registration_cells for insert to castly_api,castly_engagement_worker with check(pg_trigger_depth()>0);
create policy registration_cells_update on engagement_analytics.registration_cells for update to castly_api,castly_engagement_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy registration_cells_delete on engagement_analytics.registration_cells for delete to castly_api,castly_engagement_worker using(pg_trigger_depth()>0);
create trigger source_only before insert or update or delete on engagement_analytics.registrations for each row execute function engagement_private.operational_metadata_guard();
create trigger source_only before insert or update or delete on engagement_analytics.registration_cells for each row execute function engagement_private.operational_metadata_guard();
create function engagement_analytics.registration_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare old_flags boolean[];new_flags boolean[];keys text[]:=array['enrolled','activated','d1','d7','d30'];ref_day date;ref_subject text;shard_ref integer;i integer;delta integer;begin
 old_flags:=array[false,false,false,false,false];new_flags:=old_flags;
 if tg_op<>'INSERT' then old_flags:=array[old.eligible,old.eligible and old.activated,old.eligible and old.d1,old.eligible and old.d7,old.eligible and old.d30];ref_day:=old.registered_day;ref_subject:=old.subject_key;end if;
 if tg_op<>'DELETE' then new_flags:=array[new.eligible,new.eligible and new.activated,new.eligible and new.d1,new.eligible and new.d7,new.eligible and new.d30];ref_day:=new.registered_day;ref_subject:=new.subject_key;end if;
 shard_ref:=((hashtextextended(ref_subject,7317)&9223372036854775807)%16)::integer;
 -- Same fixed lock order for enrollment, activity, withdrawal and account deletion.
 for i in 1..5 loop delta:=new_flags[i]::integer-old_flags[i]::integer;
  if delta>0 then insert into engagement_analytics.registration_cells(day,shard,metric,value) values(ref_day,shard_ref,keys[i],delta) on conflict(day,shard,metric) do update set value=registration_cells.value+excluded.value,updated_at=clock_timestamp();
  elsif delta<0 then update engagement_analytics.registration_cells set value=value+delta,updated_at=clock_timestamp() where day=ref_day and shard=shard_ref and metric=keys[i];if not found then raise check_violation using message='Registration projection requires reconciliation';end if;end if;
 end loop;
 if tg_op='DELETE' then return old;end if;return new;end$$;
revoke all on function engagement_analytics.registration_project() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger registration_cells after insert or update or delete on engagement_analytics.registrations for each row execute function engagement_analytics.registration_project();
-- Transaction-scoped source proof for erasing pseudonymous events on account deletion.
-- Rows exist only inside the source trigger and are removed before the statement completes.
create table engagement_analytics.withdrawals(subject_key text primary key check(subject_key ~ '^[a-f0-9]{64}$'));
alter table engagement_analytics.withdrawals enable row level security;
revoke all on engagement_analytics.withdrawals from public,anon,authenticated;
grant select,insert,delete on engagement_analytics.withdrawals to castly_api;
create policy withdrawal_source_read on engagement_analytics.withdrawals for select to castly_api using(pg_trigger_depth()>0);
create policy withdrawal_source_insert on engagement_analytics.withdrawals for insert to castly_api with check(pg_trigger_depth()>0);
create policy withdrawal_source_delete on engagement_analytics.withdrawals for delete to castly_api using(pg_trigger_depth()>0);
create trigger source_only before insert or delete on engagement_analytics.withdrawals for each row execute function engagement_private.operational_metadata_guard();
create policy consent_source_event_read on engagement_private.events for select to castly_api using(pg_trigger_depth()>0 and exists(select 1 from engagement_analytics.withdrawals w where w.subject_key=events.subject_key));
create policy consent_source_event_delete on engagement_private.events for delete to castly_api using(pg_trigger_depth()>0 and exists(select 1 from engagement_analytics.withdrawals w where w.subject_key=events.subject_key));
create function engagement_analytics.erase_registration_activity() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if not pg_try_advisory_xact_lock(hashtextextended(old.subject_key,7316)) then raise serialization_failure using message='Analytics deletion changed concurrently; retry';end if;
 insert into engagement_analytics.withdrawals(subject_key) values(old.subject_key);
 delete from engagement_private.events where subject_key=old.subject_key;
 delete from engagement_analytics.withdrawals where subject_key=old.subject_key;
 return old;end$$;
revoke all on function engagement_analytics.erase_registration_activity() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger erase_registration_activity after delete on engagement_analytics.registrations for each row execute function engagement_analytics.erase_registration_activity();
create function engagement_analytics.registration_consent() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare k text;created timestamptz;installed timestamptz;begin
 select subject_key into k from engagement_analytics.registrations where user_id=case when tg_op='DELETE' then old.user_id else new.user_id end;
 if k is not null and not pg_try_advisory_xact_lock(hashtextextended(k,7316)) then raise serialization_failure using message='Analytics consent changed concurrently; retry';end if;
 if tg_op='DELETE' then delete from engagement_analytics.registrations where user_id=old.user_id;return old;end if;
 if not new.analytics then delete from engagement_analytics.registrations where user_id=new.user_id;return new;end if;
 if tg_op='UPDATE' and old.analytics and new.analytics then return new;end if;
 if current_setting('castly.phase6.analytics',true) is distinct from 'true' or new.user_id is distinct from private.request_user_id() then return new;end if;
 k:=current_setting('castly.phase6.subject',true);if k is null or k !~ '^[a-f0-9]{64}$' then return new;end if;
 if not pg_try_advisory_xact_lock(hashtextextended(k,7316)) then raise serialization_failure using message='Analytics consent changed concurrently; retry';end if;
 select created_at into strict created from public.users where id=new.user_id;
 -- Definitions are immutable to callers. This source-only read does not expose account/subject mappings.
 select installed_at into strict installed from engagement_analytics.definitions where version=1;
 insert into engagement_analytics.registrations(subject_key,user_id,registered_day,eligible)
 values(k,new.user_id,(created at time zone 'UTC')::date,created>=installed and (created at time zone 'UTC')::date=(statement_timestamp() at time zone 'UTC')::date) on conflict(subject_key) do nothing;
 if not exists(select 1 from engagement_analytics.registrations where subject_key=k and user_id=new.user_id) then raise insufficient_privilege using message='Analytics identity binding mismatch';end if;
 return new;end$$;
revoke all on function engagement_analytics.registration_consent() from public,anon,authenticated,castly_api,castly_engagement_worker;
-- Source-only definition read; ordinary administrative access is still analytics.read.
alter policy definition_read on engagement_analytics.definitions using(pg_trigger_depth()>0 or private.admin_permission('analytics.read'));
create trigger registration_consent after insert or update or delete on public.engagement_preferences for each row execute function engagement_analytics.registration_consent();
create function engagement_analytics.registration_activity() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare k text;ref_day date;begin
 if tg_op='DELETE' then k:=old.subject_key;ref_day:=old.day;else k:=new.subject_key;ref_day:=new.day;end if;
 update engagement_analytics.registrations r set
 activated=exists(select 1 from admin_private.activity_cells a where a.subject_key=k and a.day between r.registered_day and r.registered_day+30),
 d1=exists(select 1 from admin_private.activity_cells a where a.subject_key=k and a.day=r.registered_day+1),
 d7=exists(select 1 from admin_private.activity_cells a where a.subject_key=k and a.day=r.registered_day+7),
 d30=exists(select 1 from admin_private.activity_cells a where a.subject_key=k and a.day=r.registered_day+30)
 where r.subject_key=k and r.eligible and ref_day between r.registered_day and r.registered_day+30;
 if tg_op='DELETE' then return old;end if;return new;end$$;
revoke all on function engagement_analytics.registration_activity() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger registration_activity after insert or delete on admin_private.activity_cells for each row execute function engagement_analytics.registration_activity();
commit;
