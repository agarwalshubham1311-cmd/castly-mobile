-- Exact sharded static counts and bounded time-prefix counts. No interactive source COUNT scans.
begin;
create table operations_private.time_cells(
 scope text not null check(scope in('case.overdue','case.unassigned','case.critical','case.unknown_history','investigation.overdue','investigation.unassigned','investigation.critical','investigation.unknown_history')),
 shard integer not null check(shard between 0 and 15),node bigint not null check(node between 1 and 68719476736),
 value bigint not null check(value>=0),updated_at timestamptz not null default clock_timestamp(),primary key(scope,shard,node));
create table operations_private.case_points(case_id uuid primary key references support_private.case_clock(case_id) on delete cascade,
 scope text not null check(scope in('case','investigation')),shard integer not null,due_epoch bigint,unassigned boolean not null,critical boolean not null,unassessed boolean not null);
create table operations_private.booking_days(day date not null,shard integer not null check(shard between 0 and 15),value bigint not null check(value>=0),updated_at timestamptz not null default clock_timestamp(),primary key(day,shard));
alter table operations_private.time_cells enable row level security;
alter table operations_private.case_points enable row level security;
alter table operations_private.booking_days enable row level security;
revoke all on operations_private.time_cells,operations_private.case_points,operations_private.booking_days from public,anon,authenticated;
grant select,insert on operations_private.time_cells,operations_private.case_points,operations_private.booking_days to castly_api;
grant update(value,updated_at) on operations_private.time_cells,operations_private.booking_days to castly_api;
grant update(scope,shard,due_epoch,unassigned,critical,unassessed),delete on operations_private.case_points to castly_api;
create policy times_read on operations_private.time_cells for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission(case when scope like 'investigation.%' then 'trust.investigate' else 'support.read' end));
create policy points_read on operations_private.case_points for select to castly_api using(pg_trigger_depth()>0);
create policy days_read on operations_private.booking_days for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('bookings.read'));
create policy times_insert on operations_private.time_cells for insert to castly_api with check(pg_trigger_depth()>0);
create policy times_update on operations_private.time_cells for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy points_insert on operations_private.case_points for insert to castly_api with check(pg_trigger_depth()>0);
create policy points_update on operations_private.case_points for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy points_delete on operations_private.case_points for delete to castly_api using(pg_trigger_depth()>0);
create policy days_insert on operations_private.booking_days for insert to castly_api with check(pg_trigger_depth()>0);
create policy days_update on operations_private.booking_days for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert or update on operations_private.time_cells for each row execute function engagement_private.operational_metadata_guard();
create trigger source_only before insert or update or delete on operations_private.case_points for each row execute function engagement_private.operational_metadata_guard();
create trigger source_only before insert or update on operations_private.booking_days for each row execute function engagement_private.operational_metadata_guard();
create function operations_private.case_point(case_ref uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$
 declare c support_private.case_clock;a support_private.case_access;prior operations_private.case_points;following operations_private.case_points;
 active boolean;epoch_value numeric;change record;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Operational source required';end if;
 perform support_private.lock_case(case_ref);
 select * into strict c from support_private.case_clock where case_id=case_ref;
 select * into strict a from support_private.case_access where case_id=case_ref;
 select * into prior from operations_private.case_points where case_id=case_ref for update;
 following.case_id:=case_ref;following.scope:=case when a.confidential then 'investigation' else 'case' end;
 following.shard:=((hashtextextended(case_ref::text,7315)&9223372036854775807)%16)::integer;
 active:=c.status not in('RESOLVED','CLOSED');
 following.unassigned:=active and a.assigned_to is null;following.critical:=active and c.priority='P0';following.unassessed:=active and not c.history_complete;
 if active and c.history_complete then
  if c.resolution_breach or (not a.confidential and c.first_breach) then following.due_epoch:=0;
  else
   epoch_value:=least(case when not a.confidential and c.first_response_at is null then extract(epoch from c.first_due_at) end,case when c.paused_at is null then extract(epoch from c.resolution_due_at) end);
   if epoch_value is not null then
    if epoch_value<0 or epoch_value>=68719476735 then raise check_violation using message='Counter deadline outside supported time range';end if;
    following.due_epoch:=ceil(epoch_value)::bigint;
   end if;
  end if;
 end if;
 -- Merge old and new paths first, then acquire shared cell locks in fixed scope/node order.
 for change in with recursive points(scope,pos,delta) as(
  select prior.scope||'.overdue',prior.due_epoch+1,-1 where prior.due_epoch is not null
  union all select prior.scope||'.unassigned',1::bigint,-1 where prior.unassigned
  union all select prior.scope||'.critical',1::bigint,-1 where prior.critical
  union all select prior.scope||'.unknown_history',1::bigint,-1 where prior.unassessed
  union all select following.scope||'.overdue',following.due_epoch+1,1 where following.due_epoch is not null
  union all select following.scope||'.unassigned',1::bigint,1 where following.unassigned
  union all select following.scope||'.critical',1::bigint,1 where following.critical
  union all select following.scope||'.unknown_history',1::bigint,1 where following.unassessed
 ),paths(scope,pos,delta) as(select scope,pos,delta from points union all select scope,pos+(pos&(-pos)),delta from paths where pos+(pos&(-pos))<=68719476736)
 select scope,pos,sum(delta)::bigint as delta from paths group by scope,pos having sum(delta)<>0 order by scope,pos loop
  if change.delta>0 then
   insert into operations_private.time_cells(scope,shard,node,value) values(change.scope,following.shard,change.pos,change.delta) on conflict(scope,shard,node) do update set value=time_cells.value+excluded.value,updated_at=clock_timestamp();
  else
   update operations_private.time_cells set value=value+change.delta,updated_at=clock_timestamp() where scope=change.scope and shard=following.shard and node=change.pos;
   if not found then raise check_violation using message='Operational counter requires reconciliation';end if;
  end if;
 end loop;
 insert into operations_private.case_points(case_id,scope,shard,due_epoch,unassigned,critical,unassessed) values(following.case_id,following.scope,following.shard,following.due_epoch,following.unassigned,following.critical,following.unassessed)
 on conflict(case_id) do update set scope=excluded.scope,shard=excluded.shard,due_epoch=excluded.due_epoch,unassigned=excluded.unassigned,critical=excluded.critical,unassessed=excluded.unassessed;
end$$;
revoke all on function operations_private.case_point(uuid) from public,anon,authenticated;
grant execute on function operations_private.case_point(uuid) to castly_api;
create function operations_private.clock_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin perform operations_private.case_point(new.case_id);return new;end$$;
revoke all on function operations_private.clock_project() from public,anon,authenticated,castly_api;
create trigger operational_point after insert or update on support_private.case_clock for each row execute function operations_private.clock_project();
-- One-time, reviewed migration backfill, never executed on an interactive API request.
do $$declare r record;begin for r in select case_id from support_private.case_clock order by case_id loop perform operations_private.case_point(r.case_id);end loop;end$$;
create function operations_private.prefix_count(counter_scope text,as_of timestamptz) returns bigint language plpgsql stable security invoker set search_path=pg_catalog as $$declare pos bigint;answer bigint:=0;n bigint;begin
 if counter_scope not in('case.overdue','case.unassigned','case.critical','case.unknown_history','investigation.overdue','investigation.unassigned','investigation.critical','investigation.unknown_history') then raise invalid_parameter_value using message='Unsupported operational counter';end if;
 if not private.admin_permission(case when counter_scope like 'investigation.%' then 'trust.investigate' else 'support.read' end) then raise insufficient_privilege using message='Scoped operations permission required';end if;
 pos:=floor(extract(epoch from as_of))::bigint+1;
 if pos not between 1 and 68719476736 then raise invalid_parameter_value using message='Unsupported counter observation time';end if;
 while pos>0 loop
  select coalesce(sum(value),0) into n from operations_private.time_cells where scope=counter_scope and node=pos;answer:=answer+n;pos:=pos-(pos&(-pos));
 end loop;return answer;end$$;
revoke all on function operations_private.prefix_count(text,timestamptz) from public,anon,authenticated;
grant execute on function operations_private.prefix_count(text,timestamptz) to castly_api;

create function operations_private.booking_day_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare old_day date;new_day date;shard_ref integer;change record;begin
 if tg_op in('UPDATE','DELETE') and old.status='accepted' then old_day:=old.proposed_date;end if;
 if tg_op in('UPDATE','INSERT') and new.status='accepted' then new_day:=new.proposed_date;end if;
 if old_day is not distinct from new_day then if tg_op='DELETE' then return old;end if;return new;end if;
 shard_ref:=((hashtextextended(case when tg_op='DELETE' then old.id::text else new.id::text end,7315)&9223372036854775807)%16)::integer;
 for change in select d,sum(delta)::bigint as delta from(values(old_day,-1),(new_day,1))v(d,delta) where d is not null group by d having sum(delta)<>0 order by d loop
  if change.delta>0 then insert into operations_private.booking_days(day,shard,value) values(change.d,shard_ref,change.delta) on conflict(day,shard) do update set value=booking_days.value+excluded.value,updated_at=clock_timestamp();
  else update operations_private.booking_days set value=value+change.delta,updated_at=clock_timestamp() where day=change.d and shard=shard_ref;if not found then raise check_violation using message='Booking counter requires reconciliation';end if;end if;
 end loop;if tg_op='DELETE' then return old;end if;return new;end$$;
revoke all on function operations_private.booking_day_project() from public,anon,authenticated,castly_api;
insert into operations_private.booking_days(day,shard,value) select proposed_date,((hashtextextended(id::text,7315)&9223372036854775807)%16)::integer,count(*) from public.bookings where status='accepted' group by 1,2;
create trigger operational_days after insert or update or delete on public.bookings for each row execute function operations_private.booking_day_project();
create index support_clock_resolution_due on support_private.case_clock(resolution_due_at,case_id) where history_complete and resolved_at is null and paused_at is null and status not in('RESOLVED','CLOSED');
create index support_clock_sticky_breach on support_private.case_clock(case_id) where history_complete and (first_breach or resolution_breach) and status not in('RESOLVED','CLOSED');
-- Source deletion and local fixture truncation must not leave ghost counts.
create function operations_private.point_removed() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare change record;begin
 for change in with recursive points(scope,pos) as(
  select old.scope||'.overdue',old.due_epoch+1 where old.due_epoch is not null union all select old.scope||'.unassigned',1::bigint where old.unassigned union all select old.scope||'.critical',1::bigint where old.critical union all select old.scope||'.unknown_history',1::bigint where old.unassessed
 ),paths(scope,pos) as(select scope,pos from points union all select scope,pos+(pos&(-pos)) from paths where pos+(pos&(-pos))<=68719476736)
 select scope,pos,count(*)::bigint as amount from paths group by scope,pos order by scope,pos loop
  update operations_private.time_cells set value=value-change.amount,updated_at=clock_timestamp() where scope=change.scope and shard=old.shard and node=change.pos;
  if not found then raise check_violation using message='Deleted case counter requires reconciliation';end if;
 end loop;return old;end$$;
revoke all on function operations_private.point_removed() from public,anon,authenticated,castly_api;
create trigger source_removed after delete on operations_private.case_points for each row execute function operations_private.point_removed();
create function operations_private.counter_truncated() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_table_name='bookings' then delete from operations_private.booking_days;else delete from operations_private.time_cells;end if;return null;end$$;
revoke all on function operations_private.counter_truncated() from public,anon,authenticated,castly_api;
create trigger counters_truncated after truncate on public.bookings for each statement execute function operations_private.counter_truncated();
create trigger counters_truncated after truncate on support_private.case_clock for each statement execute function operations_private.counter_truncated();
commit;
