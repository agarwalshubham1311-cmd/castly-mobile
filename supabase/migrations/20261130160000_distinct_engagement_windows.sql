begin;
-- Presence is sourced only from the seven qualifying, consented Phase 6 actions.
-- Administrators can read anonymous cells, never the subject/window deduplication state.
-- Expired Phase 6 source-event deletion also runs the inherited daily projection.
-- Grant only its required columns, behind trigger-only policies. No admin reads.
grant usage on schema admin_private to castly_engagement_worker;
grant select,delete,insert(subject_key,day,event_count),update(event_count) on admin_private.activity_cells to castly_engagement_worker;
grant select(day,kind,status,value),insert(day,kind,status,value),update(value,updated_at) on admin_private.metric_cells to castly_engagement_worker;
create policy activity_worker_read on admin_private.activity_cells for select to castly_engagement_worker using(pg_trigger_depth()>0);
create policy activity_worker_insert on admin_private.activity_cells for insert to castly_engagement_worker with check(pg_trigger_depth()>0);
create policy activity_worker_update on admin_private.activity_cells for update to castly_engagement_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy activity_worker_delete on admin_private.activity_cells for delete to castly_engagement_worker using(pg_trigger_depth()>0);
create policy daily_worker_read on admin_private.metric_cells for select to castly_engagement_worker using(pg_trigger_depth()>0 and kind='engagement');
create policy daily_worker_insert on admin_private.metric_cells for insert to castly_engagement_worker with check(pg_trigger_depth()>0 and kind='engagement');
create policy daily_worker_update on admin_private.metric_cells for update to castly_engagement_worker using(pg_trigger_depth()>0 and kind='engagement') with check(pg_trigger_depth()>0 and kind='engagement');
drop trigger source_only on admin_private.activity_cells;
create trigger source_only before insert or update or delete on admin_private.activity_cells for each row execute function engagement_private.operational_metadata_guard();
drop trigger source_only on admin_private.metric_cells;
create trigger source_only before insert or update or delete on admin_private.metric_cells for each row execute function engagement_private.operational_metadata_guard();
create schema engagement_analytics;
revoke all on schema engagement_analytics from public,anon,authenticated;
grant usage on schema engagement_analytics to castly_api,castly_engagement_worker;
create table engagement_analytics.definitions(version integer primary key check(version=1),installed_at timestamptz not null default clock_timestamp());
insert into engagement_analytics.definitions(version) values(1);
alter table engagement_analytics.definitions enable row level security;
revoke all on engagement_analytics.definitions from public,anon,authenticated;
grant select on engagement_analytics.definitions to castly_api;
create policy definition_read on engagement_analytics.definitions for select to castly_api using(private.admin_permission('analytics.read'));
create table engagement_analytics.subject_windows(
 subject_key text not null check(subject_key ~ '^[a-f0-9]{64}$'),end_day date not null,
 week_days integer not null check(week_days between 0 and 7),month_days integer not null check(month_days between 0 and 30),
 primary key(subject_key,end_day),check(week_days<=month_days));
create table engagement_analytics.window_cells(
 end_day date not null,shard integer not null check(shard between 0 and 15),
 metric text not null check(metric in('weekly_actors','monthly_actors','weekly_returning','monthly_returning','weekly_qualifying_days','monthly_qualifying_days')),
 value bigint not null check(value>=0),updated_at timestamptz not null default clock_timestamp(),primary key(end_day,shard,metric));
alter table engagement_analytics.subject_windows enable row level security;
alter table engagement_analytics.window_cells enable row level security;
revoke all on engagement_analytics.subject_windows,engagement_analytics.window_cells from public,anon,authenticated;
grant select,delete,insert(subject_key,end_day,week_days,month_days),update(week_days,month_days) on engagement_analytics.subject_windows to castly_api,castly_engagement_worker;
grant select,delete,insert(end_day,shard,metric,value),update(value,updated_at) on engagement_analytics.window_cells to castly_api,castly_engagement_worker;
create policy subjects_read on engagement_analytics.subject_windows for select to castly_api,castly_engagement_worker using(pg_trigger_depth()>0);
create policy subjects_insert on engagement_analytics.subject_windows for insert to castly_api,castly_engagement_worker with check(pg_trigger_depth()>0);
create policy subjects_update on engagement_analytics.subject_windows for update to castly_api,castly_engagement_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy subjects_delete on engagement_analytics.subject_windows for delete to castly_api,castly_engagement_worker using(pg_trigger_depth()>0);
create policy cells_read on engagement_analytics.window_cells for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('analytics.read'));
create policy cells_worker_read on engagement_analytics.window_cells for select to castly_engagement_worker using(pg_trigger_depth()>0);
create policy cells_insert on engagement_analytics.window_cells for insert to castly_api,castly_engagement_worker with check(pg_trigger_depth()>0);
create policy cells_update on engagement_analytics.window_cells for update to castly_api,castly_engagement_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy cells_delete on engagement_analytics.window_cells for delete to castly_api,castly_engagement_worker using(pg_trigger_depth()>0);
create trigger source_only before insert or update or delete on engagement_analytics.subject_windows for each row execute function engagement_private.operational_metadata_guard();
create trigger source_only before insert or update or delete on engagement_analytics.window_cells for each row execute function engagement_private.operational_metadata_guard();
create function engagement_analytics.adjust_presence(subject_ref text,day_ref date,delta integer) returns void language plpgsql security invoker set search_path=pg_catalog as $$
 declare offset_days integer;week_delta integer;new_week integer;new_month integer;old_week integer;old_month integer;shard_ref integer;change record;begin
 if current_user in('castly_api','castly_engagement_worker') and pg_trigger_depth()<1 then raise insufficient_privilege using message='Qualifying activity source required';end if;
 if not pg_try_advisory_xact_lock(hashtextextended(subject_ref,7316)) then raise serialization_failure using message='Activity identity changed concurrently; retry';end if;
 if delta not in(-1,1) then raise invalid_parameter_value using message='Invalid presence delta';end if;
 shard_ref:=((hashtextextended(subject_ref,7316)&9223372036854775807)%16)::integer;
 -- Every subject window is locked in ascending day order, including concurrent late events.
 for offset_days in 0..29 loop
  week_delta:=case when offset_days<7 then delta else 0 end;
  if delta=1 then
   insert into engagement_analytics.subject_windows(subject_key,end_day,week_days,month_days) values(subject_ref,day_ref+offset_days,week_delta,1)
   on conflict(subject_key,end_day) do update set week_days=subject_windows.week_days+week_delta,month_days=subject_windows.month_days+1 returning week_days,month_days into new_week,new_month;
  else
   update engagement_analytics.subject_windows set week_days=week_days+week_delta,month_days=month_days-1 where subject_key=subject_ref and end_day=day_ref+offset_days returning week_days,month_days into new_week,new_month;
   if not found then raise check_violation using message='Engagement projection requires reconciliation';end if;
  end if;
  old_week:=new_week-week_delta;old_month:=new_month-delta;
  for change in select * from(values
   ('weekly_qualifying_days',week_delta),
   ('monthly_qualifying_days',delta),
   ('weekly_actors',(new_week>0)::integer-(old_week>0)::integer),
   ('monthly_actors',(new_month>0)::integer-(old_month>0)::integer),
   ('weekly_returning',(new_week>1)::integer-(old_week>1)::integer),
   ('monthly_returning',(new_month>1)::integer-(old_month>1)::integer)
  )v(metric,delta_value) where delta_value<>0 order by metric loop
   if change.delta_value>0 then
    insert into engagement_analytics.window_cells(end_day,shard,metric,value) values(day_ref+offset_days,shard_ref,change.metric,change.delta_value)
    on conflict(end_day,shard,metric) do update set value=window_cells.value+excluded.value,updated_at=clock_timestamp();
   else
    update engagement_analytics.window_cells set value=value+change.delta_value,updated_at=clock_timestamp() where end_day=day_ref+offset_days and shard=shard_ref and metric=change.metric;
    if not found then raise check_violation using message='Engagement cells require reconciliation';end if;
   end if;
  end loop;
  if new_month=0 then delete from engagement_analytics.subject_windows where subject_key=subject_ref and end_day=day_ref+offset_days;end if;
 end loop;
end$$;
revoke all on function engagement_analytics.adjust_presence(text,date,integer) from public,anon,authenticated;
grant execute on function engagement_analytics.adjust_presence(text,date,integer) to castly_api,castly_engagement_worker;
create function engagement_analytics.presence_source() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='DELETE' then perform engagement_analytics.adjust_presence(old.subject_key,old.day,-1);return old;end if;
 perform engagement_analytics.adjust_presence(new.subject_key,new.day,1);return new;end$$;
revoke all on function engagement_analytics.presence_source() from public,anon,authenticated,castly_api,castly_engagement_worker;
-- A second event on the same subject/day updates event_count, not presence.
create trigger distinct_windows after insert or delete on admin_private.activity_cells for each row execute function engagement_analytics.presence_source();
-- Initial source-backed installation; never infer activity from registration or authentication.
do $$declare r record;begin for r in select subject_key,day from admin_private.activity_cells order by subject_key,day loop perform engagement_analytics.adjust_presence(r.subject_key,r.day,1);end loop;end$$;
create function engagement_analytics.presence_truncate() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 delete from engagement_analytics.subject_windows;delete from engagement_analytics.window_cells;return null;end$$;
revoke all on function engagement_analytics.presence_truncate() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger distinct_windows_truncate after truncate on admin_private.activity_cells for each statement execute function engagement_analytics.presence_truncate();
commit;
