-- M7.4: reuse consented Phase6 events, never Auth refreshes, delivery or worker activity.
begin;
create table admin_private.activity_cells(subject_key text not null check(subject_key ~ '^[a-f0-9]{64}$'),day date not null,event_count integer not null check(event_count between 0 and 7),primary key(subject_key,day));
alter table admin_private.activity_cells enable row level security;
revoke all on admin_private.activity_cells from public,anon,authenticated;
grant select,delete on admin_private.activity_cells to castly_api;
grant insert(subject_key,day,event_count),update(event_count) on admin_private.activity_cells to castly_api;
create policy source_read on admin_private.activity_cells for select to castly_api using(pg_trigger_depth()>0);
create policy source_insert on admin_private.activity_cells for insert to castly_api with check(pg_trigger_depth()>0);
create policy source_update on admin_private.activity_cells for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy source_delete on admin_private.activity_cells for delete to castly_api using(pg_trigger_depth()>0);
create trigger source_only before insert or update or delete on admin_private.activity_cells for each row execute function private.admin_read_model_guard();
create function private.ops_activity_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare k text;d date;n integer;delta integer:=0;begin
 if tg_op='INSERT' then
  if new.event not in('search','profile','save','request','accept','message','complete') then return new;end if;
  k:=new.subject_key;d:=new.day;
  insert into admin_private.activity_cells(subject_key,day,event_count) values(k,d,1) on conflict(subject_key,day) do update set event_count=activity_cells.event_count+1 returning event_count into n;
  if n=1 then delta:=1;end if;
 else
  if old.event not in('search','profile','save','request','accept','message','complete') then return old;end if;
  k:=old.subject_key;d:=old.day;
  update admin_private.activity_cells set event_count=event_count-1 where subject_key=k and day=d returning event_count into n;
  if n=0 then delete from admin_private.activity_cells where subject_key=k and day=d;delta:=-1;end if;
 end if;
 if delta=1 then
  insert into admin_private.metric_cells(day,kind,status,value) values(d,'engagement','qualifying_daily_actors',1) on conflict(day,kind,status) do update set value=metric_cells.value+1,updated_at=clock_timestamp();
 elsif delta=-1 then update admin_private.metric_cells set value=value-1,updated_at=clock_timestamp() where day=d and kind='engagement' and status='qualifying_daily_actors';end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
revoke all on function private.ops_activity_project() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger m74_activity after insert or delete on engagement_private.events for each row execute function private.ops_activity_project();
-- Existing events only: do not invent earlier registrations, views or actions.
insert into admin_private.activity_cells(subject_key,day,event_count) select subject_key,day,count(*) from engagement_private.events where event in('search','profile','save','request','accept','message','complete') group by subject_key,day;
insert into admin_private.metric_cells(day,kind,status,value) select day,'engagement','qualifying_daily_actors',count(*) from admin_private.activity_cells group by day;
create function private.ops_activity_truncate() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 delete from admin_private.activity_cells;delete from admin_private.metric_cells where kind='engagement';return null;end$$;
revoke all on function private.ops_activity_truncate() from public,anon,authenticated,castly_api,castly_engagement_worker;
create trigger m74_activity_truncate after truncate on engagement_private.events for each statement execute function private.ops_activity_truncate();
commit;
