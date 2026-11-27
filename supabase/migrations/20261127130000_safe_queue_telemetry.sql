-- M7.3 derived queue-state counters. Never raw jobs, recipients, receipts or tokens.
begin;
create schema operations_private;
revoke all on schema operations_private from public,anon,authenticated;
grant usage on schema operations_private to castly_api,castly_engagement_worker;
create table operations_private.queue_counts(state text not null check(state in('queued','retry','sending','ticket','delivered','suppressed','dead','uncertain')),channel text not null check(channel in('push','email')),value bigint not null check(value>=0),updated_at timestamptz not null default clock_timestamp(),primary key(state,channel));
alter table operations_private.queue_counts enable row level security;
revoke all on operations_private.queue_counts from public,anon,authenticated;
grant select on operations_private.queue_counts to castly_api,castly_engagement_worker;
grant insert(state,channel,value),update(value,updated_at) on operations_private.queue_counts to castly_api,castly_engagement_worker;
create policy admin_read on operations_private.queue_counts for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('operations.read'));
create policy worker_source_read on operations_private.queue_counts for select to castly_engagement_worker using(pg_trigger_depth()>0);
create policy source_insert on operations_private.queue_counts for insert to castly_api,castly_engagement_worker with check(pg_trigger_depth()>0);
create policy source_update on operations_private.queue_counts for update to castly_api,castly_engagement_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create function engagement_private.operational_count_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user in('castly_api','castly_engagement_worker') and pg_trigger_depth()<2 then raise insufficient_privilege using message='Queue source required';end if;return new;end$$;
revoke all on function engagement_private.operational_count_guard() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger source_only before insert or update on operations_private.queue_counts for each row execute function engagement_private.operational_count_guard();
create function engagement_private.operational_queue_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare prior text;following text;begin
 if tg_op in('UPDATE','DELETE') then prior:=case when old.state='queued' and old.attempts>0 then 'retry' else old.state end;end if;
 if tg_op in('UPDATE','INSERT') then following:=case when new.state='queued' and new.attempts>0 then 'retry' else new.state end;end if;
 if tg_op='UPDATE' and prior=following and old.channel=new.channel then return new;end if;
 perform pg_advisory_xact_lock(747613);
 if tg_op in('UPDATE','DELETE') then update operations_private.queue_counts set value=value-1,updated_at=clock_timestamp() where state=prior and channel=old.channel;end if;
 if tg_op in('UPDATE','INSERT') then insert into operations_private.queue_counts(state,channel,value) values(following,new.channel,1) on conflict(state,channel) do update set value=queue_counts.value+1,updated_at=clock_timestamp();end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
revoke all on function engagement_private.operational_queue_project() from public,anon,authenticated,castly_api,castly_engagement_worker;
insert into operations_private.queue_counts(state,channel,value) select case when state='queued' and attempts>0 then 'retry' else state end,channel,count(*) from engagement_private.outbox group by 1,2;
create trigger m73_telemetry after insert or update or delete on engagement_private.outbox for each row execute function engagement_private.operational_queue_project();
create function engagement_private.operational_queue_truncate() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin delete from operations_private.queue_counts;return null;end$$;
revoke all on function engagement_private.operational_queue_truncate() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger m73_telemetry_truncate after truncate on engagement_private.outbox for each statement execute function engagement_private.operational_queue_truncate();
commit;
