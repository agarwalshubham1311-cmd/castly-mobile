begin;
-- Minimized source projection: no recipient, payload, purchase token, provider receipt or stack trace.
create table operations_private.queue_times(id uuid primary key,state text not null,channel text not null,created_at timestamptz not null,updated_at timestamptz not null default clock_timestamp());
create index queue_times_pending on operations_private.queue_times(created_at,id) where state in('queued','retry','sending','ticket');
alter table operations_private.queue_times enable row level security;
revoke all on operations_private.queue_times from public,anon,authenticated;
grant select,insert,delete on operations_private.queue_times to castly_api,castly_engagement_worker;
grant update(state,updated_at) on operations_private.queue_times to castly_api,castly_engagement_worker;
create policy queue_times_api_read on operations_private.queue_times for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('operations.read'));
create policy queue_times_worker_read on operations_private.queue_times for select to castly_engagement_worker using(pg_trigger_depth()>0);
create policy queue_times_source_insert on operations_private.queue_times for insert to castly_api,castly_engagement_worker with check(pg_trigger_depth()>0);
create policy queue_times_source_update on operations_private.queue_times for update to castly_api,castly_engagement_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy queue_times_source_delete on operations_private.queue_times for delete to castly_api,castly_engagement_worker using(pg_trigger_depth()>0);
create function engagement_private.operational_metadata_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user in('castly_api','castly_engagement_worker') and pg_trigger_depth()<2 then raise insufficient_privilege using message='Operational source required';end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
revoke all on function engagement_private.operational_metadata_guard() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger source_only before insert or update or delete on operations_private.queue_times for each row execute function engagement_private.operational_metadata_guard();
insert into operations_private.queue_times(id,state,channel,created_at) select id,case when state='queued' and attempts>0 then 'retry' else state end,channel,created_at from engagement_private.outbox;
create function engagement_private.operational_age_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='DELETE' then delete from operations_private.queue_times where id=old.id;return old;end if;
 insert into operations_private.queue_times(id,state,channel,created_at) values(new.id,case when new.state='queued' and new.attempts>0 then 'retry' else new.state end,new.channel,new.created_at)
 on conflict(id) do update set state=excluded.state,updated_at=clock_timestamp();return new;end$$;
revoke all on function engagement_private.operational_age_project() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger m73_age after insert or update or delete on engagement_private.outbox for each row execute function engagement_private.operational_age_project();
create function engagement_private.operational_age_truncate() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin delete from operations_private.queue_times;return null;end$$;
revoke all on function engagement_private.operational_age_truncate() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger m73_age_truncate after truncate on engagement_private.outbox for each statement execute function engagement_private.operational_age_truncate();

-- Durable, typed scheduler failures. Dedicated worker can append metadata only, never alter history.
create table operations_private.worker_failures(id uuid primary key default gen_random_uuid(),operation text not null check(operation in('schedule.recipient','worker.tick')),code text not null check(code in('SOURCE_AUTHORIZATION','DATABASE_OPERATION','OTHER_FAILURE')),occurred_at timestamptz not null default clock_timestamp());
create index worker_failures_recent on operations_private.worker_failures(occurred_at desc,id);
create table operations_private.failure_counts(day date not null,operation text not null,code text not null,value bigint not null check(value>=0),updated_at timestamptz not null default clock_timestamp(),primary key(day,operation,code));
alter table operations_private.worker_failures enable row level security;
alter table operations_private.failure_counts enable row level security;
revoke all on operations_private.worker_failures,operations_private.failure_counts from public,anon,authenticated;
grant select on operations_private.worker_failures,operations_private.failure_counts to castly_api;
grant insert(operation,code) on operations_private.worker_failures to castly_engagement_worker;
grant select,insert on operations_private.failure_counts to castly_engagement_worker;
grant update(value,updated_at) on operations_private.failure_counts to castly_engagement_worker;
create policy failures_admin on operations_private.worker_failures for select to castly_api using(private.admin_permission('operations.read'));
create policy failures_append on operations_private.worker_failures for insert to castly_engagement_worker with check(true);
create policy failure_counts_admin on operations_private.failure_counts for select to castly_api using(private.admin_permission('operations.read'));
create policy failure_counts_worker_read on operations_private.failure_counts for select to castly_engagement_worker using(pg_trigger_depth()>0);
create policy failure_counts_source_insert on operations_private.failure_counts for insert to castly_engagement_worker with check(pg_trigger_depth()>0);
create policy failure_counts_source_update on operations_private.failure_counts for update to castly_engagement_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert or update on operations_private.failure_counts for each row execute function engagement_private.operational_metadata_guard();
create function engagement_private.failure_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 insert into operations_private.failure_counts(day,operation,code,value) values((new.occurred_at at time zone 'UTC')::date,new.operation,new.code,1)
 on conflict(day,operation,code) do update set value=failure_counts.value+1,updated_at=clock_timestamp();return new;end$$;
revoke all on function engagement_private.failure_project() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger source_projection after insert on operations_private.worker_failures for each row execute function engagement_private.failure_project();
commit;
