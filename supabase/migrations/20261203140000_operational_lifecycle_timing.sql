-- Recorded source durations and versioned support SLA aggregates. Forward-only local proposal.
begin;
create schema lifecycle_private;
revoke all on schema lifecycle_private from public,anon,authenticated;
grant usage on schema lifecycle_private to castly_api;
create table lifecycle_private.facts(kind text not null check(kind in('verification','moderation','dispute','support','investigation')),source_id uuid not null,day date not null,state text not null,policy_version bigint not null default 0,
 first_seconds numeric,resolution_seconds numeric,first_met boolean,resolution_met boolean,unknown_history boolean not null,
 primary key(kind,source_id),check(first_seconds is null or first_seconds>=0),check(resolution_seconds is null or resolution_seconds>=0));
create index lifecycle_source_cohort on lifecycle_private.facts(kind,day,source_id);
create table lifecycle_private.cells(day date not null,kind text not null,state text not null,policy_version bigint not null,shard integer not null check(shard between 0 and 15),records bigint not null,unknown_records bigint not null,
 first_n bigint not null,first_sum numeric not null,resolution_n bigint not null,resolution_sum numeric not null,first_assessed bigint not null,first_met bigint not null,resolution_assessed bigint not null,resolution_met bigint not null,
 updated_at timestamptz not null default clock_timestamp(),primary key(day,kind,state,policy_version,shard),check(records>=0 and unknown_records between 0 and records and first_n between 0 and records and resolution_n between 0 and records and first_assessed between 0 and records and first_met between 0 and first_assessed and resolution_assessed between 0 and records and resolution_met between 0 and resolution_assessed and first_sum>=0 and resolution_sum>=0));
alter table lifecycle_private.facts enable row level security;
alter table lifecycle_private.cells enable row level security;
revoke all on lifecycle_private.facts,lifecycle_private.cells from public,anon,authenticated;
grant select,insert,delete on lifecycle_private.facts to castly_api;
grant update(day,state,policy_version,first_seconds,resolution_seconds,first_met,resolution_met,unknown_history) on lifecycle_private.facts to castly_api;
grant select,insert on lifecycle_private.cells to castly_api;
grant update(records,unknown_records,first_n,first_sum,resolution_n,resolution_sum,first_assessed,first_met,resolution_assessed,resolution_met,updated_at) on lifecycle_private.cells to castly_api;
create policy source_read on lifecycle_private.facts for select to castly_api using(pg_trigger_depth()>0);
create policy source_append on lifecycle_private.facts for insert to castly_api with check(pg_trigger_depth()>0);
create policy source_update on lifecycle_private.facts for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy source_remove on lifecycle_private.facts for delete to castly_api using(pg_trigger_depth()>0);
create policy aggregate_read on lifecycle_private.cells for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('analytics.read'));
create policy aggregate_append on lifecycle_private.cells for insert to castly_api with check(pg_trigger_depth()>0);
create policy aggregate_update on lifecycle_private.cells for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert or update or delete on lifecycle_private.facts for each row execute function private.admin_read_model_guard();
create trigger source_only before insert or update on lifecycle_private.cells for each row execute function private.admin_read_model_guard();
create function lifecycle_private.cells_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare shard_ref integer;key text;begin
 shard_ref:=mod(int8and(hashtextextended((case when tg_op='DELETE' then old.source_id else new.source_id end)::text,73414),9223372036854775807),16)::integer;
 for key in select distinct k from(values(case when tg_op<>'INSERT' then old.day||':'||old.kind||':'||old.state||':'||old.policy_version||':'||shard_ref end),(case when tg_op<>'DELETE' then new.day||':'||new.kind||':'||new.state||':'||new.policy_version||':'||shard_ref end)) keys(k) where k is not null order by k loop perform pg_advisory_xact_lock(hashtextextended('lifecycle.cell:'||key,73414));end loop;
 if tg_op<>'INSERT' then
  update lifecycle_private.cells set records=records-1,unknown_records=unknown_records-old.unknown_history::integer,
   first_n=first_n-(old.first_seconds is not null)::integer,first_sum=first_sum-coalesce(old.first_seconds,0),resolution_n=resolution_n-(old.resolution_seconds is not null)::integer,resolution_sum=resolution_sum-coalesce(old.resolution_seconds,0),
   first_assessed=first_assessed-(old.first_met is not null)::integer,first_met=first_met-coalesce(old.first_met::integer,0),resolution_assessed=resolution_assessed-(old.resolution_met is not null)::integer,resolution_met=resolution_met-coalesce(old.resolution_met::integer,0),updated_at=clock_timestamp()
   where day=old.day and kind=old.kind and state=old.state and policy_version=old.policy_version and shard=shard_ref;
  if not found then raise check_violation using message='Lifecycle projection needs reviewed reconciliation';end if;
 end if;
 if tg_op<>'DELETE' then
  insert into lifecycle_private.cells(day,kind,state,policy_version,shard,records,unknown_records,first_n,first_sum,resolution_n,resolution_sum,first_assessed,first_met,resolution_assessed,resolution_met)
  values(new.day,new.kind,new.state,new.policy_version,shard_ref,1,new.unknown_history::integer,(new.first_seconds is not null)::integer,coalesce(new.first_seconds,0),(new.resolution_seconds is not null)::integer,coalesce(new.resolution_seconds,0),(new.first_met is not null)::integer,coalesce(new.first_met::integer,0),(new.resolution_met is not null)::integer,coalesce(new.resolution_met::integer,0))
  on conflict(day,kind,state,policy_version,shard) do update set records=cells.records+excluded.records,unknown_records=cells.unknown_records+excluded.unknown_records,first_n=cells.first_n+excluded.first_n,first_sum=cells.first_sum+excluded.first_sum,resolution_n=cells.resolution_n+excluded.resolution_n,resolution_sum=cells.resolution_sum+excluded.resolution_sum,first_assessed=cells.first_assessed+excluded.first_assessed,first_met=cells.first_met+excluded.first_met,resolution_assessed=cells.resolution_assessed+excluded.resolution_assessed,resolution_met=cells.resolution_met+excluded.resolution_met,updated_at=clock_timestamp();
 end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
create trigger aggregate_source after insert or update or delete on lifecycle_private.facts for each row execute function lifecycle_private.cells_project();
create function lifecycle_private.project(k text,ref uuid,cohort timestamptz,current_state text,policy bigint,first_duration numeric,resolution_duration numeric,first_ok boolean,resolution_ok boolean,unknown boolean) returns void language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Lifecycle source required';end if;
 perform pg_advisory_xact_lock(hashtextextended('lifecycle:'||k||':'||ref,73414));
 if cohort is null then delete from lifecycle_private.facts where kind=k and source_id=ref;return;end if;
 insert into lifecycle_private.facts(kind,source_id,day,state,policy_version,first_seconds,resolution_seconds,first_met,resolution_met,unknown_history)
 values(k,ref,(cohort at time zone 'UTC')::date,current_state,policy,first_duration,resolution_duration,first_ok,resolution_ok,unknown)
 on conflict(kind,source_id) do update set day=excluded.day,state=excluded.state,policy_version=excluded.policy_version,first_seconds=excluded.first_seconds,resolution_seconds=excluded.resolution_seconds,first_met=excluded.first_met,resolution_met=excluded.resolution_met,unknown_history=excluded.unknown_history
 where (facts.day,facts.state,facts.policy_version,facts.first_seconds,facts.resolution_seconds,facts.first_met,facts.resolution_met,facts.unknown_history) is distinct from(excluded.day,excluded.state,excluded.policy_version,excluded.first_seconds,excluded.resolution_seconds,excluded.first_met,excluded.resolution_met,excluded.unknown_history);
end$$;
create function lifecycle_private.refresh(k text,ref uuid) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare source record;ending timestamptz;final_at timestamptz;first_duration numeric;resolution_duration numeric;first_ok boolean;resolution_ok boolean;unknown boolean:=false;actual_kind text:=k;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Lifecycle source required';end if;
 perform pg_advisory_xact_lock(hashtextextended('lifecycle:'||k||':'||ref,73414));
 if k='verification' then
  select submitted_at as started,status as state,revision from public.verification_requests where id=ref into source;
  if not found then perform lifecycle_private.project(k,ref,null,null,0,null,null,null,null,false);return;end if;
  select min(created_at) into ending from public.verification_decisions where request_id=ref and revision=source.revision and decision in('VERIFIED','REJECTED') and created_at>=source.started;
  resolution_duration:=extract(epoch from(ending-source.started));unknown:=source.state in('VERIFIED','REJECTED','REVOKED','EXPIRED') and ending is null;
 elsif k='moderation' then
  select created_at as started,status as state from public.safety_reports where id=ref into source;
  if not found then perform lifecycle_private.project(k,ref,null,null,0,null,null,null,null,false);return;end if;
  select created_at into ending from public.moderation_actions where report_id=ref and created_at>=source.started;
  resolution_duration:=case when source.state='RESOLVED' then extract(epoch from(ending-source.started)) end;unknown:=source.state='RESOLVED' and ending is null;
 elsif k='dispute' then
  select created_at as started,status as state,resolved_at from public.booking_disputes where id=ref into source;
  if not found then perform lifecycle_private.project(k,ref,null,null,0,null,null,null,null,false);return;end if;
  first_duration:=case when source.resolved_at>=source.started then extract(epoch from(source.resolved_at-source.started)) end;
  select min(created_at) into final_at from public.dispute_decisions where dispute_id=ref and status='FINAL_RESOLVED' and created_at>=source.started;
  resolution_duration:=case when source.state='FINAL_RESOLVED' then extract(epoch from(final_at-source.started)) end;
  unknown:=(source.state in('RESOLVED','APPEALED','ESCALATED','FINAL_RESOLVED') and first_duration is null) or(source.state='FINAL_RESOLVED' and resolution_duration is null);
 elsif k='clock' then
  -- Existing ops_records RLS already authorizes trigger-context metadata reads, including owner replies.
  -- Either producer can run first during insertion: project only once BOTH minimized source rows exist.
  select c.*,r.category from support_private.case_clock c join admin_private.ops_records r on r.id=c.case_id and r.kind in('case','investigation') where c.case_id=ref into source;
  if not found then return;end if;
  if source.category in('billing','subscription') then perform lifecycle_private.project('support',ref,null,null,0,null,null,null,null,false);perform lifecycle_private.project('investigation',ref,null,null,0,null,null,null,null,false);return;end if;
  actual_kind:=case when source.category='investigation' then 'investigation' else 'support' end;
  perform pg_advisory_xact_lock(hashtextextended('lifecycle:'||actual_kind||':'||ref,73414));
  first_duration:=case when source.history_complete and actual_kind='support' and source.first_response_at>=source.started_at then extract(epoch from(source.first_response_at-source.started_at)) end;
  resolution_duration:=case when source.history_complete and source.status in('RESOLVED','CLOSED') and source.resolved_at>=source.started_at and extract(epoch from(source.resolved_at-source.started_at))>=source.paused_seconds then extract(epoch from(source.resolved_at-source.started_at))-source.paused_seconds end;
  first_ok:=case when source.history_complete and actual_kind='support' and source.first_breach then false when first_duration is not null then first_duration<=source.first_target_seconds end;
  resolution_ok:=case when source.history_complete and source.resolution_breach then false when resolution_duration is not null then resolution_duration<=source.resolution_target_seconds end;
  unknown:=not source.history_complete or(source.status in('RESOLVED','CLOSED') and resolution_duration is null);
  perform lifecycle_private.project(actual_kind,ref,source.started_at,source.status,source.policy_version,first_duration,resolution_duration,first_ok,resolution_ok,unknown);return;
 else raise invalid_parameter_value using message='Unsupported lifecycle source';end if;
 perform lifecycle_private.project(k,ref,source.started,source.state,0,first_duration,resolution_duration,null,null,unknown);
end$$;
create function lifecycle_private.source() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare k text;ref uuid;begin
 if tg_table_name='verification_requests' then k:='verification';ref:=case when tg_op='DELETE' then old.id else new.id end;
 elsif tg_table_name='verification_decisions' then k:='verification';ref:=case when tg_op='DELETE' then old.request_id else new.request_id end;
 elsif tg_table_name='safety_reports' then k:='moderation';ref:=case when tg_op='DELETE' then old.id else new.id end;
 elsif tg_table_name='moderation_actions' then k:='moderation';ref:=case when tg_op='DELETE' then old.report_id else new.report_id end;
 elsif tg_table_name='booking_disputes' then k:='dispute';ref:=case when tg_op='DELETE' then old.id else new.id end;
 elsif tg_table_name='dispute_decisions' then k:='dispute';ref:=case when tg_op='DELETE' then old.dispute_id else new.dispute_id end;
 elsif tg_table_name='ops_records' then
  if (case when tg_op='DELETE' then old.kind else new.kind end) not in('case','investigation') then if tg_op='DELETE' then return old;end if;return new;end if;
  k:='clock';ref:=case when tg_op='DELETE' then old.id else new.id end;
 else k:='clock';ref:=case when tg_op='DELETE' then old.case_id else new.case_id end;end if;
 if ref is not null then
  if tg_op='DELETE' and tg_table_name in('case_clock','ops_records') then perform lifecycle_private.project('support',ref,null,null,0,null,null,null,null,false);perform lifecycle_private.project('investigation',ref,null,null,0,null,null,null,null,false);
  else perform lifecycle_private.refresh(k,ref);end if;
 end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
create trigger lifecycle_timing after insert or update or delete on public.verification_requests for each row execute function lifecycle_private.source();
create trigger lifecycle_timing after insert or delete on public.verification_decisions for each row execute function lifecycle_private.source();
create trigger lifecycle_timing after insert or update or delete on public.safety_reports for each row execute function lifecycle_private.source();
create trigger lifecycle_timing after insert or delete on public.moderation_actions for each row execute function lifecycle_private.source();
create trigger lifecycle_timing after insert or update or delete on public.booking_disputes for each row execute function lifecycle_private.source();
create trigger lifecycle_timing after insert or delete on public.dispute_decisions for each row execute function lifecycle_private.source();
create trigger lifecycle_timing after insert or update or delete on support_private.case_clock for each row execute function lifecycle_private.source();
create trigger lifecycle_timing after insert or update or delete on admin_private.ops_records for each row execute function lifecycle_private.source();
create index dispute_final_timing on public.dispute_decisions(dispute_id,created_at) where status='FINAL_RESOLVED';
revoke all on all functions in schema lifecycle_private from public,anon,authenticated,castly_api;
grant execute on function lifecycle_private.project(text,uuid,timestamptz,text,bigint,numeric,numeric,boolean,boolean,boolean),lifecycle_private.refresh(text,uuid) to castly_api;
do $$declare r record;begin
 for r in select id from public.verification_requests order by id loop perform lifecycle_private.refresh('verification',r.id);end loop;
 for r in select id from public.safety_reports order by id loop perform lifecycle_private.refresh('moderation',r.id);end loop;
 for r in select id from public.booking_disputes order by id loop perform lifecycle_private.refresh('dispute',r.id);end loop;
 for r in select case_id from support_private.case_clock order by case_id loop perform lifecycle_private.refresh('clock',r.case_id);end loop;
end$$;
-- Existing current-state verification cohorts must follow the actual CURRENT revision submission.
-- Old timeline event timestamps are immutable and are not rewritten or inferred.
create or replace function private.ops_project_verification() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='DELETE' then delete from admin_private.ops_records where kind='verification' and id=old.id;return old;end if;
 insert into admin_private.ops_records(kind,id,status,category,created_at,facts) values('verification',new.id,new.status,'verification',new.submitted_at,'{}')
 on conflict(kind,id) do update set status=excluded.status,created_at=excluded.created_at,updated_at=clock_timestamp();return new;end$$;
revoke all on function private.ops_project_verification() from public,anon,authenticated,castly_api;
update admin_private.ops_records r set created_at=v.submitted_at,updated_at=clock_timestamp() from public.verification_requests v where r.kind='verification' and r.id=v.id and r.created_at is distinct from v.submitted_at;
-- Appeal review cycles preserve original M7.2 independence, reopen and seven-day due semantics.
-- A reopened review has its own actual submission; previous completed cycles remain history.
alter table lifecycle_private.facts drop constraint facts_kind_check;
alter table lifecycle_private.facts add constraint facts_kind_check check(kind in('verification','moderation','dispute','support','investigation','appeal'));
create table lifecycle_private.appeal_definition(id boolean primary key default true check(id),captured_from timestamptz not null default clock_timestamp(),version integer not null default 1 check(version=1));
insert into lifecycle_private.appeal_definition(id) values(true);
create table lifecycle_private.appeal_cycles(
 cycle_id uuid primary key default gen_random_uuid(),appeal_id uuid not null references enforcement_private.appeals(id) on delete cascade,
 submitted_at timestamptz not null,due_at timestamptz not null,known_from timestamptz not null,state text not null,
 active boolean not null,ended_at timestamptz,unknown_history boolean not null,
 unique(appeal_id,submitted_at),
 overdue_span tstzrange generated always as(case when active then tstzrange(greatest(known_from,due_at),null,'[)') when ended_at is not null then tstzrange(greatest(known_from,due_at),greatest(known_from,due_at,ended_at),'[)') end) stored);
create index appeal_cycle_source on lifecycle_private.appeal_cycles(appeal_id,submitted_at);
create table lifecycle_private.appeal_overdue_cells(shard integer not null check(shard between 0 and 15),node bigint not null check(node between 1 and 68719476736),value bigint not null,updated_at timestamptz not null default clock_timestamp(),primary key(shard,node));
create index appeal_overdue_prefix on lifecycle_private.appeal_overdue_cells(node,shard);
create index appeal_timing_commands on enforcement_private.commands(user_id,created_at,id) where operation in('APPEAL_DECIDE','APPEAL_WITHDRAW','APPROVE');
alter table lifecycle_private.appeal_definition enable row level security;
alter table lifecycle_private.appeal_cycles enable row level security;
alter table lifecycle_private.appeal_overdue_cells enable row level security;
revoke all on lifecycle_private.appeal_definition,lifecycle_private.appeal_cycles,lifecycle_private.appeal_overdue_cells from public,anon,authenticated;
grant select on lifecycle_private.appeal_definition to castly_api;
grant select,insert,delete on lifecycle_private.appeal_cycles to castly_api;
grant update(due_at,state,active,ended_at,unknown_history) on lifecycle_private.appeal_cycles to castly_api;
grant select,insert on lifecycle_private.appeal_overdue_cells to castly_api;
grant update(value,updated_at) on lifecycle_private.appeal_overdue_cells to castly_api;
create policy definition_read on lifecycle_private.appeal_definition for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('analytics.read'));
create policy cycle_read on lifecycle_private.appeal_cycles for select to castly_api using(pg_trigger_depth()>0);
create policy cycle_append on lifecycle_private.appeal_cycles for insert to castly_api with check(pg_trigger_depth()>0);
create policy cycle_update on lifecycle_private.appeal_cycles for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy cycle_remove on lifecycle_private.appeal_cycles for delete to castly_api using(pg_trigger_depth()>0);
create policy overdue_read on lifecycle_private.appeal_overdue_cells for select to castly_api using(pg_trigger_depth()>0 or private.admin_permission('analytics.read'));
create policy overdue_append on lifecycle_private.appeal_overdue_cells for insert to castly_api with check(pg_trigger_depth()>0);
create policy overdue_update on lifecycle_private.appeal_overdue_cells for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create trigger source_only before insert or update or delete on lifecycle_private.appeal_cycles for each row execute function private.admin_read_model_guard();
create trigger source_only before insert or update on lifecycle_private.appeal_overdue_cells for each row execute function private.admin_read_model_guard();
create function lifecycle_private.appeal_cycle_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$
declare ref uuid;shard_ref integer;change record;seconds numeric;begin
 ref:=case when tg_op='DELETE' then old.cycle_id else new.cycle_id end;
 shard_ref:=mod(int8and(hashtextextended(ref::text,73415),9223372036854775807),16)::integer;
 for change in with recursive edges(pos,delta) as(
  select ceil(extract(epoch from lower(old.overdue_span)))::bigint+1,-1 where tg_op<>'INSERT' and old.overdue_span is not null and not isempty(old.overdue_span)
  union all select ceil(extract(epoch from upper(old.overdue_span)))::bigint+1,1 where tg_op<>'INSERT' and old.overdue_span is not null and not isempty(old.overdue_span) and not upper_inf(old.overdue_span)
  union all select ceil(extract(epoch from lower(new.overdue_span)))::bigint+1,1 where tg_op<>'DELETE' and new.overdue_span is not null and not isempty(new.overdue_span)
  union all select ceil(extract(epoch from upper(new.overdue_span)))::bigint+1,-1 where tg_op<>'DELETE' and new.overdue_span is not null and not isempty(new.overdue_span) and not upper_inf(new.overdue_span)
 ),paths(pos,delta) as(select pos,delta from edges where pos between 1 and 68719476736 union all select pos+(pos&(-pos)),delta from paths where pos+(pos&(-pos))<=68719476736)
 select pos,sum(delta)::bigint delta from paths group by pos having sum(delta)<>0 order by pos loop
  insert into lifecycle_private.appeal_overdue_cells(shard,node,value) values(shard_ref,change.pos,change.delta)
  on conflict(shard,node) do update set value=appeal_overdue_cells.value+excluded.value,updated_at=clock_timestamp();
 end loop;
 if tg_op='DELETE' then perform lifecycle_private.project('appeal',ref,null,null,0,null,null,null,null,false);return old;end if;
 seconds:=case when not new.active and new.ended_at>=new.submitted_at then extract(epoch from(new.ended_at-new.submitted_at)) end;
 perform lifecycle_private.project('appeal',ref,new.submitted_at,new.state,0,null,seconds,null,
  case when new.state in('UPHELD','MODIFIED','OVERTURNED') and seconds is not null then new.ended_at<=new.due_at end,new.unknown_history);
 return new;end$$;
create trigger project_cycle after insert or update or delete on lifecycle_private.appeal_cycles for each row execute function lifecycle_private.appeal_cycle_project();
create function lifecycle_private.appeal_sync(ref uuid,closing_transition boolean default false) returns void language plpgsql security invoker set search_path=pg_catalog as $$
declare a record;prior lifecycle_private.appeal_cycles;ending timestamptz;capture timestamptz;is_active boolean;begin
 if current_user='castly_api' and pg_trigger_depth()<1 then raise insufficient_privilege using message='Appeal timing source required';end if;
 perform pg_advisory_xact_lock(hashtextextended('lifecycle.appeal:'||ref,73415));
 select id,user_id,submitted_at,due_at,status from enforcement_private.appeals where id=ref into a;
 if not found then delete from lifecycle_private.appeal_cycles where appeal_id=ref;return;end if;
 select * into prior from lifecycle_private.appeal_cycles where appeal_id=ref and submitted_at=a.submitted_at;
 select captured_from into capture from lifecycle_private.appeal_definition;
 is_active:=a.status in('SUBMITTED','UNDER_REVIEW');
 if not is_active then
  if prior.cycle_id is not null then ending:=prior.ended_at;end if;
  if closing_transition and prior.active then ending:=clock_timestamp();end if;
  if ending is null then
   -- Only a retained command/event relationship for THIS current review is accepted as history.
   -- APPROVE can resolve an appeal through its original dual-approval proposal; no timestamps guessed.
   select min(e.created_at) into ending from enforcement_private.commands c
    join enforcement_private.events e on e.id=case when c.result->>'event_id' ~ '^[0-9]{1,18}$' then (c.result->>'event_id')::bigint end
    left join enforcement_private.proposals p on c.operation='APPROVE' and p.id::text=c.payload->>'proposal_id'
    where c.user_id=a.user_id and e.user_id=a.user_id and e.created_at>=a.submitted_at and e.operation=c.operation
    and ((c.operation in('APPEAL_DECIDE','APPEAL_WITHDRAW') and c.payload->>'appeal_id'=ref::text and e.public_data->>'appeal_status'=a.status)
     or(c.operation='APPROVE' and p.appeal_id=ref and p.state='APPROVED' and p.decided_by=e.actor_id and p.payload->>'outcome'=a.status));
  end if;
  if ending<a.submitted_at then ending:=null;end if;
 end if;
 insert into lifecycle_private.appeal_cycles(appeal_id,submitted_at,due_at,known_from,state,active,ended_at,unknown_history)
 values(ref,a.submitted_at,a.due_at,greatest(capture,a.submitted_at),a.status,is_active,ending,not is_active and ending is null)
 on conflict(appeal_id,submitted_at) do update set due_at=excluded.due_at,state=excluded.state,active=excluded.active,ended_at=excluded.ended_at,unknown_history=excluded.unknown_history
 where (appeal_cycles.due_at,appeal_cycles.state,appeal_cycles.active,appeal_cycles.ended_at,appeal_cycles.unknown_history) is distinct from(excluded.due_at,excluded.state,excluded.active,excluded.ended_at,excluded.unknown_history);
end$$;
create function lifecycle_private.appeal_source() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='DELETE' then perform lifecycle_private.appeal_sync(old.id,false);return old;end if;
 perform lifecycle_private.appeal_sync(new.id,tg_op='UPDATE' and old.status in('SUBMITTED','UNDER_REVIEW') and new.status not in('SUBMITTED','UNDER_REVIEW') and old.submitted_at=new.submitted_at);return new;
end$$;
create trigger lifecycle_timing after insert or update or delete on enforcement_private.appeals for each row execute function lifecycle_private.appeal_source();
create function lifecycle_private.appeal_overdue_count(at_time timestamptz) returns bigint language plpgsql stable security invoker set search_path=pg_catalog as $$declare n bigint;total bigint;begin
 if pg_trigger_depth()=0 and not private.admin_permission('analytics.read') then raise insufficient_privilege using message='Analytics purpose required';end if;
 n:=least(68719476736,greatest(1,floor(extract(epoch from at_time))::bigint+1));
 with recursive path(pos) as(select n union all select pos-(pos&(-pos)) from path where pos-(pos&(-pos))>0)
 select coalesce(sum(c.value),0)::bigint into total from path p join lifecycle_private.appeal_overdue_cells c on c.node=p.pos;return total;end$$;
-- Only a schema-owner fixture/maintenance identity can TRUNCATE; no business role gets that privilege.
-- Keep aggregate history consistent if disposable enforcement fixtures reset their source tables.
create function lifecycle_private.appeal_truncate() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 delete from lifecycle_private.facts where kind='appeal';delete from lifecycle_private.appeal_overdue_cells;return null;end$$;
create trigger lifecycle_truncate after truncate on enforcement_private.appeals for each statement execute function lifecycle_private.appeal_truncate();
revoke all on function lifecycle_private.appeal_cycle_project(),lifecycle_private.appeal_sync(uuid,boolean),lifecycle_private.appeal_source(),lifecycle_private.appeal_overdue_count(timestamptz),lifecycle_private.appeal_truncate() from public,anon,authenticated,castly_api;
grant execute on function lifecycle_private.appeal_sync(uuid,boolean),lifecycle_private.appeal_overdue_count(timestamptz) to castly_api;
do $$declare r record;begin for r in select id from enforcement_private.appeals order by id loop perform lifecycle_private.appeal_sync(r.id,false);end loop;end$$;
commit;
