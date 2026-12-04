-- Reviewed forward-only bounded projection recovery. No login, schedules or SECURITY DEFINER.
-- Contribution facts are authoritative; unavailable historical events are never invented.
begin;
do $$begin if not exists(select 1 from pg_roles where rolname='castly_projection_worker') then create role castly_projection_worker nologin noinherit nosuperuser nocreatedb nocreaterole noreplication nobypassrls;end if;end$$;
-- Prerequisite: prior reviewed archive migration removes PUBLIC TEMPORARY. This role must not manufacture trigger depth.
do $$begin
 if has_database_privilege('castly_projection_worker',current_database(),'TEMP') or has_database_privilege('castly_projection_worker',current_database(),'CREATE') or exists(select 1 from pg_namespace n where has_schema_privilege('castly_projection_worker',n.oid,'CREATE')) then raise insufficient_privilege using message='Projection execution requires no effective TEMP or CREATE privileges';end if;end$$;
create schema recovery_private;
revoke all on schema recovery_private from public,anon,authenticated;
grant usage on schema recovery_private to castly_api,castly_projection_worker,castly_engagement_worker;
create table recovery_private.definitions(family text primary key,version integer not null,source_scope text not null);
insert into recovery_private.definitions values
 ('operations',1,'transactional operational contribution facts'),('totals',1,'transactional operational contribution facts'),
 ('daily',1,'current consent-preserving distinct activity contributions'),('windows',1,'current consent-preserving distinct window contributions'),
 ('registrations',1,'prospective consent-preserving registration contributions'),('inventory',1,'current effective interval contributions'),('lifecycle',1,'recorded lifecycle contribution facts'),('inventory_source',1,'one account of current minimized canonical inventory sources per command');
create table recovery_private.generations(scope text primary key,revision bigint not null default 0);
create table recovery_private.runs(id uuid primary key,family text not null references recovery_private.definitions,definition_version integer not null default 1,bucket jsonb not null,scope text not null,generation bigint not null,cursor text not null default '',expected jsonb not null default '{}',state text not null default 'SCANNING' check(state in('SCANNING','READY','COMPLETED','STALE','FAILED')),dry_run boolean not null,batches integer not null default 0,differences integer not null default 0,repaired_cells integer not null default 0,created_at timestamptz not null default clock_timestamp(),updated_at timestamptz not null default clock_timestamp(),finished_at timestamptz,error_code text);
create table recovery_private.commands(id uuid primary key,action text not null check(action in('START','STEP','PUBLISH','RESTART','FAIL','REFRESH_INVENTORY')),run_id uuid not null,family text,bucket jsonb,dry_run boolean not null default true,batch_limit integer not null default 100 check(batch_limit between 1 and 500),created_at timestamptz not null default clock_timestamp());
create index recovery_recent on recovery_private.runs(updated_at desc,id);
create table recovery_private.events(sequence bigint generated always as identity primary key,run_id uuid not null,event text not null,created_at timestamptz not null default clock_timestamp());
create function recovery_private.scope(f text,b jsonb) returns text language sql immutable security invoker set search_path=pg_catalog as $$select f||':'||case when f in('operations','totals') then b->>'kind' when f='inventory' then (b->>'metric')||':'||(b->>'shard') when f='lifecycle' then b->>'kind' else 'all' end$$;
create function recovery_private.lock_scope(scope_ref text) returns void language plpgsql security invoker set search_path=pg_catalog as $$declare i integer;begin
 for i in 0..15 loop perform pg_advisory_xact_lock(hashtextextended('recovery:'||scope_ref||':'||i,73416));end loop;end$$;
create function recovery_private.generation(scope_ref text) returns bigint language sql volatile security invoker set search_path=pg_catalog as $$select coalesce(sum(revision),0)::bigint from recovery_private.generations where scope in(select scope_ref||':'||i from generate_series(0,15)i)$$;
create function recovery_private.touch(scope_ref text) returns void language plpgsql security invoker set search_path=pg_catalog as $$begin
 if pg_trigger_depth()<1 then raise insufficient_privilege using message='Contribution trigger required';end if;
 perform pg_advisory_xact_lock(hashtextextended('recovery:'||scope_ref,73416));
 insert into recovery_private.generations(scope,revision) values(scope_ref,1) on conflict(scope) do update set revision=generations.revision+1;
end$$;
create function recovery_private.source_change() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r jsonb;k text;sh integer;keys text[]:=array[]::text[];begin
 for r in select x from(values(case when tg_op<>'INSERT' then to_jsonb(old) end),(case when tg_op<>'DELETE' then to_jsonb(new) end))v(x) where x is not null loop
  sh:=mod(int8and(hashtextextended(coalesce(r->>'id',r->>'source_id',r->>'subject_key'),73416),9223372036854775807),16)::integer;
  if tg_argv[0]='ops' then keys:=keys||array['operations:'||(r->>'kind')||':'||sh,'totals:'||(r->>'kind')||':'||sh];
  elsif tg_argv[0]='lifecycle' then keys:=array_append(keys,'lifecycle:'||(r->>'kind')||':'||sh);
  else keys:=array_append(keys,tg_argv[0]||':all:'||sh);end if;
 end loop;
 for k in select distinct v from unnest(keys)v order by v loop perform recovery_private.touch(k);end loop;
 if tg_op='DELETE' then return old;else return new;end if;
end$$;
create trigger recovery_fence before insert or update or delete on admin_private.ops_records for each row execute function recovery_private.source_change('ops');
create trigger recovery_fence before insert or update or delete on admin_private.activity_cells for each row execute function recovery_private.source_change('daily');
create trigger recovery_fence before insert or update or delete on engagement_analytics.subject_windows for each row execute function recovery_private.source_change('windows');
create trigger recovery_fence before insert or update or delete on engagement_analytics.registrations for each row execute function recovery_private.source_change('registrations');
create trigger recovery_fence before insert or update or delete on lifecycle_private.facts for each row execute function recovery_private.source_change('lifecycle');
-- Inventory projects cells BEFORE points. Fence the canonical parent summaries, never the cells.
create function recovery_private.inventory_change() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r jsonb;ref uuid;sh integer;m text;keys text[]:=array[]::text[];begin
 for r in select x from(values(case when tg_op<>'INSERT' then to_jsonb(old) end),(case when tg_op<>'DELETE' then to_jsonb(new) end))v(x) where x is not null loop
  ref:=(r->>'user_id')::uuid;sh:=mod(int8and(hashtextextended(ref::text,73413),9223372036854775807),16)::integer;
  foreach m in array string_to_array(tg_argv[0],',') loop keys:=array_append(keys,'inventory:'||m||':'||sh||':0');end loop;
 end loop;
 for m in select distinct v from unnest(keys)v order by v loop perform recovery_private.touch(m);end loop;
 if tg_op='DELETE' then return old;else return new;end if;
end$$;
create trigger recovery_fence before insert or update or delete on admin_private.user_directory for each row execute function recovery_private.inventory_change('accounts.total,accounts.client,accounts.talent,accounts.unselected');
create trigger recovery_fence before insert or update or delete on admin_private.talent_summaries for each row execute function recovery_private.inventory_change('effectively_verified_talent,published_talent');
create trigger recovery_fence before insert or update or delete on admin_private.badge_summaries for each row execute function recovery_private.inventory_change('effectively_verified_talent');
create trigger recovery_fence before insert or update or delete on admin_private.verification_summaries for each row execute function recovery_private.inventory_change('effectively_verified_talent');
create trigger recovery_fence before insert or update or delete on billing_private.membership_provenance for each row execute function recovery_private.inventory_change('active_creator_access,membership.YEAR_ONE_PROMOTIONAL,membership.LEGACY,membership.UNKNOWN');
create function recovery_private.edge_in_node(edge bigint,node bigint) returns integer language plpgsql immutable security invoker set search_path=pg_catalog as $$declare pos bigint:=edge;begin
 if pos=0 then return (node=0)::integer;end if;
 while pos<=68719476736 loop if pos=node then return 1;end if;pos:=pos+(pos & -pos);end loop;return 0;
end$$;
create function recovery_private.sources(f text,b jsonb,after_key text,bound integer) returns table(k text,v jsonb) language plpgsql stable security invoker set search_path=pg_catalog as $$begin
 if f='operations' then return query select id::text,jsonb_build_object(status,1) from admin_private.ops_records where kind=b->>'kind' and (created_at at time zone 'UTC')::date=(b->>'day')::date and id::text>after_key order by id::text limit bound;
 elsif f='totals' then return query select id::text,jsonb_build_object(status,1) from admin_private.ops_records where kind=b->>'kind' and id::text>after_key order by id::text limit bound;
 elsif f='daily' then return query select subject_key,jsonb_build_object('qualifying_daily_actors',1) from admin_private.activity_cells where day=(b->>'day')::date and subject_key>after_key order by subject_key limit bound;
 elsif f='windows' then return query select subject_key,jsonb_build_object('weekly_actors',(week_days>0)::integer,'monthly_actors',(month_days>0)::integer,'weekly_returning',(week_days>1)::integer,'monthly_returning',(month_days>1)::integer,'weekly_qualifying_days',week_days,'monthly_qualifying_days',month_days) from engagement_analytics.subject_windows where end_day=(b->>'day')::date and mod(int8and(hashtextextended(subject_key,7316),9223372036854775807),16)=(b->>'shard')::integer and subject_key>after_key order by subject_key limit bound;
 elsif f='registrations' then return query select subject_key,jsonb_build_object('enrolled',eligible::integer,'activated',(eligible and activated)::integer,'d1',(eligible and d1)::integer,'d7',(eligible and d7)::integer,'d30',(eligible and d30)::integer) from engagement_analytics.registrations where registered_day=(b->>'day')::date and mod(int8and(hashtextextended(subject_key,7317),9223372036854775807),16)=(b->>'shard')::integer and subject_key>after_key order by subject_key limit bound;
 elsif f='inventory' then return query select kind||':'||source_id||':'||slot,jsonb_build_object('value',recovery_private.edge_in_node(case when starts=0 then 0 else starts+1 end,(b->>'node')::bigint)-case when ends is null then 0 else recovery_private.edge_in_node(ends+1,(b->>'node')::bigint) end) from inventory_private.points where metric=b->>'metric' and mod(int8and(hashtextextended(source_id::text,73413),9223372036854775807),16)=(b->>'shard')::integer and kind||':'||source_id||':'||slot>after_key order by kind||':'||source_id||':'||slot limit bound;
 elsif f='lifecycle' then return query select source_id::text,jsonb_build_object('records',1,'unknown_records',unknown_history::integer,'first_n',(first_seconds is not null)::integer,'first_sum',coalesce(first_seconds,0),'resolution_n',(resolution_seconds is not null)::integer,'resolution_sum',coalesce(resolution_seconds,0),'first_assessed',(first_met is not null)::integer,'first_met',coalesce(first_met::integer,0),'resolution_assessed',(resolution_met is not null)::integer,'resolution_met',coalesce(resolution_met::integer,0)) from lifecycle_private.facts where kind=b->>'kind' and day=(b->>'day')::date and state=b->>'state' and policy_version=(b->>'policy')::bigint and mod(int8and(hashtextextended(source_id::text,73414),9223372036854775807),16)=(b->>'shard')::integer and source_id::text>after_key order by source_id::text limit bound;
 else raise invalid_parameter_value using message='Unknown recovery family';end if;
end$$;
create function recovery_private.target(f text,b jsonb) returns jsonb language plpgsql stable security invoker set search_path=pg_catalog as $$declare result jsonb;begin
 if f='operations' then select jsonb_object_agg(status,value) into result from admin_private.metric_cells where day=(b->>'day')::date and kind=b->>'kind' and value<>0;
 elsif f='totals' then select jsonb_object_agg(status,value) into result from admin_private.ops_totals where kind=b->>'kind' and value<>0;
 elsif f='daily' then select jsonb_build_object('qualifying_daily_actors',value) into result from admin_private.metric_cells where day=(b->>'day')::date and kind='engagement' and status='qualifying_daily_actors' and value<>0;
 elsif f='windows' then select jsonb_object_agg(metric,value) into result from engagement_analytics.window_cells where end_day=(b->>'day')::date and shard=(b->>'shard')::integer and value<>0;
 elsif f='registrations' then select jsonb_object_agg(metric,value) into result from engagement_analytics.registration_cells where day=(b->>'day')::date and shard=(b->>'shard')::integer and value<>0;
 elsif f='inventory' then select jsonb_build_object('value',value) into result from inventory_private.cells where metric=b->>'metric' and shard=(b->>'shard')::integer and node=(b->>'node')::bigint and value<>0;
 elsif f='lifecycle' then select to_jsonb(c)-array['day','kind','state','policy_version','shard','updated_at'] into result from lifecycle_private.cells c where day=(b->>'day')::date and kind=b->>'kind' and state=b->>'state' and policy_version=(b->>'policy')::bigint and shard=(b->>'shard')::integer;
 end if;
 return coalesce((select jsonb_object_agg(key,value) from jsonb_each(coalesce(result,'{}')) where value<>'0'::jsonb),'{}');
end$$;
create function recovery_private.publish(f text,b jsonb,e jsonb) returns integer language plpgsql security invoker set search_path=pg_catalog as $$declare x record;n integer:=0;begin
 if pg_trigger_depth()<1 then raise insufficient_privilege using message='Recovery command required';end if;
 if f in('operations','daily') then
  delete from admin_private.metric_cells where day=(b->>'day')::date and kind=case when f='daily' then 'engagement' else b->>'kind' end;
  for x in select key,value from jsonb_each_text(e) loop insert into admin_private.metric_cells(day,kind,status,value) values((b->>'day')::date,case when f='daily' then 'engagement' else b->>'kind' end,x.key,x.value::bigint);n:=n+1;end loop;
 elsif f='totals' then
  delete from admin_private.ops_totals where kind=b->>'kind';
  for x in select key,value from jsonb_each_text(e) loop insert into admin_private.ops_totals(kind,status,value) values(b->>'kind',x.key,x.value::bigint);n:=n+1;end loop;
 elsif f='windows' then
  delete from engagement_analytics.window_cells where end_day=(b->>'day')::date and shard=(b->>'shard')::integer;
  for x in select key,value from jsonb_each_text(e) loop insert into engagement_analytics.window_cells(end_day,shard,metric,value) values((b->>'day')::date,(b->>'shard')::integer,x.key,x.value::bigint);n:=n+1;end loop;
 elsif f='registrations' then
  delete from engagement_analytics.registration_cells where day=(b->>'day')::date and shard=(b->>'shard')::integer;
  for x in select key,value from jsonb_each_text(e) loop insert into engagement_analytics.registration_cells(day,shard,metric,value) values((b->>'day')::date,(b->>'shard')::integer,x.key,x.value::bigint);n:=n+1;end loop;
 elsif f='inventory' then
  delete from inventory_private.cells where metric=b->>'metric' and shard=(b->>'shard')::integer and node=(b->>'node')::bigint;
  insert into inventory_private.cells(metric,shard,node,value) values(b->>'metric',(b->>'shard')::integer,(b->>'node')::bigint,coalesce((e->>'value')::bigint,0));n:=1;
 elsif f='lifecycle' then
  delete from lifecycle_private.cells where day=(b->>'day')::date and kind=b->>'kind' and state=b->>'state' and policy_version=(b->>'policy')::bigint and shard=(b->>'shard')::integer;
  if e<>'{}' then
   insert into lifecycle_private.cells(day,kind,state,policy_version,shard,records,unknown_records,first_n,first_sum,resolution_n,resolution_sum,first_assessed,first_met,resolution_assessed,resolution_met)
   values((b->>'day')::date,b->>'kind',b->>'state',(b->>'policy')::bigint,(b->>'shard')::integer,coalesce((e->>'records')::bigint,0),coalesce((e->>'unknown_records')::bigint,0),coalesce((e->>'first_n')::bigint,0),coalesce((e->>'first_sum')::numeric,0),coalesce((e->>'resolution_n')::bigint,0),coalesce((e->>'resolution_sum')::numeric,0),coalesce((e->>'first_assessed')::bigint,0),coalesce((e->>'first_met')::bigint,0),coalesce((e->>'resolution_assessed')::bigint,0),coalesce((e->>'resolution_met')::bigint,0));n:=1;
  end if;
 end if;return n;
end$$;
create function recovery_private.command() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare r recovery_private.runs%rowtype;src record;item record;scope_ref text;gen bigint;num integer:=0;e jsonb;actual jsonb;changes integer;ref uuid;sh integer;m text;allowed text[];begin
 if new.bucket is not null and octet_length(new.bucket::text)>512 then raise invalid_parameter_value using message='Recovery bucket exceeds metadata bound';end if;
 if has_database_privilege(current_user,current_database(),'TEMP') or has_database_privilege(current_user,current_database(),'CREATE') or exists(select 1 from pg_namespace n where has_schema_privilege(current_user,n.oid,'CREATE')) then raise insufficient_privilege using message='Unsafe projection execution privileges';end if;
 if current_setting('transaction_isolation')<>'read committed' then raise invalid_parameter_value using message='Recovery requires read committed transactions';end if;
 if tg_table_schema<>'recovery_private' or tg_table_name<>'commands' or current_user<>'castly_projection_worker' then raise insufficient_privilege using message='Restricted maintenance identity required';end if;
 if new.action='REFRESH_INVENTORY' then
  if jsonb_typeof(new.bucket)<>'object' or new.bucket->>'user_id' is null or (select count(*) from jsonb_object_keys(new.bucket))<>1 then raise invalid_parameter_value using message='One canonical inventory account required';end if;
  ref:=(new.bucket->>'user_id')::uuid;sh:=mod(int8and(hashtextextended(ref::text,73413),9223372036854775807),16)::integer;
  foreach m in array array['accounts.client','accounts.talent','accounts.total','accounts.unselected','active_creator_access','effectively_verified_talent','membership.LEGACY','membership.UNKNOWN','membership.YEAR_ONE_PROMOTIONAL','published_talent'] loop
   perform recovery_private.touch('inventory:'||m||':'||sh||':0');
  end loop;
  if not new.dry_run then
   perform inventory_private.refresh_account(ref);perform inventory_private.refresh_publication(ref);perform inventory_private.refresh_verification(ref);perform inventory_private.refresh_access(ref);
  end if;
  insert into recovery_private.runs(id,family,bucket,scope,generation,dry_run,state,batches,finished_at) values(new.run_id,'inventory_source',new.bucket,'inventory-source:'||ref,0,new.dry_run,'COMPLETED',1,clock_timestamp());
 elsif new.action='START' then
  if new.family='inventory_source' or new.family not in(select family from recovery_private.definitions) or jsonb_typeof(new.bucket)<>'object' then raise invalid_parameter_value using message='Reviewed recovery definition required';end if;
  allowed:=case new.family when 'operations' then array['kind','day'] when 'totals' then array['kind'] when 'daily' then array['day'] when 'windows' then array['day','shard'] when 'registrations' then array['day','shard'] when 'inventory' then array['metric','node','shard'] when 'lifecycle' then array['kind','day','state','policy','shard'] end;
  if exists(select 1 from jsonb_object_keys(new.bucket)k where not(k=any(allowed))) then raise invalid_parameter_value using message='Unreviewed recovery metadata key';end if;
  if new.family in('operations','totals') and coalesce(new.bucket->>'kind','') not in('account','talent','verification','booking','case','investigation','restriction','appeal','subscription','grant','report','dispute') then raise invalid_parameter_value using message='Reviewed operational kind required';end if;
  if new.family in('operations','daily','windows','registrations','lifecycle') then perform (new.bucket->>'day')::date;if new.bucket->>'day' is null then raise invalid_parameter_value;end if;end if;
  if new.family in('windows','registrations','inventory','lifecycle') and coalesce((new.bucket->>'shard')::integer,-1) not between 0 and 15 then raise invalid_parameter_value;end if;
  if new.family='inventory' then perform inventory_private.permission(new.bucket->>'metric');if coalesce((new.bucket->>'node')::bigint,-1) not between 0 and 68719476736 then raise invalid_parameter_value;end if;end if;
  if new.family='lifecycle' and (coalesce(new.bucket->>'kind','') not in('verification','moderation','dispute','support','investigation','appeal') or coalesce(length(new.bucket->>'state'),0) not between 1 and 64 or coalesce((new.bucket->>'policy')::bigint,-1)<0) then raise invalid_parameter_value;end if;
  scope_ref:=recovery_private.scope(new.family,new.bucket);
  perform recovery_private.lock_scope(scope_ref);
  gen:=recovery_private.generation(scope_ref);
  insert into recovery_private.runs(id,family,bucket,scope,generation,dry_run) values(new.run_id,new.family,new.bucket,scope_ref,coalesce(gen,0),new.dry_run) on conflict(id) do nothing;
  if not found then raise invalid_parameter_value using message='Run identifier already exists';end if;
 else
  select * into strict r from recovery_private.runs where id=new.run_id for update;
  perform recovery_private.lock_scope(r.scope);
  gen:=recovery_private.generation(r.scope);
  if new.action='FAIL' and r.state in('SCANNING','READY') then
   update recovery_private.runs set state='FAILED',error_code='BATCH_FAILED',finished_at=clock_timestamp(),updated_at=clock_timestamp() where id=r.id;
  elsif new.action='RESTART' and r.state in('STALE','FAILED') then
   update recovery_private.runs set state='SCANNING',cursor='',expected='{}',generation=gen,error_code=null,finished_at=null,updated_at=clock_timestamp() where id=r.id;
  elsif r.state in('COMPLETED','STALE','FAILED') then return new;
  elsif gen<>r.generation then update recovery_private.runs set state='STALE',error_code='SOURCE_CHANGED',updated_at=clock_timestamp(),finished_at=clock_timestamp() where id=r.id;
  elsif new.action='STEP' and r.state='SCANNING' then
   e:=r.expected;
   for src in select * from recovery_private.sources(r.family,r.bucket,r.cursor,new.batch_limit) loop
    for item in select key,value from jsonb_each_text(src.v) loop e:=jsonb_set(e,array[item.key],to_jsonb(coalesce((e->>item.key)::numeric,0)+item.value::numeric));end loop;
    r.cursor:=src.k;num:=num+1;
   end loop;
   if (select count(*) from jsonb_object_keys(e))>100 then raise program_limit_exceeded using message='Recovery target bound exceeded';end if;
   update recovery_private.runs set expected=e,cursor=r.cursor,batches=batches+1,state=case when num<new.batch_limit then 'READY' else 'SCANNING' end,updated_at=clock_timestamp() where id=r.id;
  elsif new.action='PUBLISH' and r.state='READY' then
   e:=coalesce((select jsonb_object_agg(key,value) from jsonb_each(r.expected) where value<>'0'::jsonb),'{}');
   actual:=recovery_private.target(r.family,r.bucket);
   select count(*) into changes from (select key from jsonb_each(e) union select key from jsonb_each(actual))k where (e->k.key) is distinct from (actual->k.key);
   if not r.dry_run and changes>0 then num:=recovery_private.publish(r.family,r.bucket,e);end if;
   update recovery_private.runs set state='COMPLETED',differences=changes,repaired_cells=num,updated_at=clock_timestamp(),finished_at=clock_timestamp() where id=r.id;
  else raise invalid_parameter_value using message='Invalid recovery state transition';end if;
 end if;
 insert into recovery_private.events(run_id,event) select id,new.action||':'||state from recovery_private.runs where id=new.run_id;
 return new;
end$$;
create trigger execute_command after insert on recovery_private.commands for each row execute function recovery_private.command();
-- RLS continues to apply to all source and target relations. The isolated maintenance role
-- has no public business writes, auth access, credentials or identity impersonation grants.
grant select on admin_private.ops_records to castly_projection_worker;
create policy recovery_source on admin_private.ops_records for select to castly_projection_worker using(true);
grant select on admin_private.activity_cells to castly_projection_worker;
create policy recovery_source on admin_private.activity_cells for select to castly_projection_worker using(true);
grant select on engagement_analytics.subject_windows to castly_projection_worker;
create policy recovery_source on engagement_analytics.subject_windows for select to castly_projection_worker using(true);
grant select on engagement_analytics.registrations to castly_projection_worker;
create policy recovery_source on engagement_analytics.registrations for select to castly_projection_worker using(true);
grant select on inventory_private.points to castly_projection_worker;
create policy recovery_source on inventory_private.points for select to castly_projection_worker using(true);
grant select on lifecycle_private.facts to castly_projection_worker;
create policy recovery_source on lifecycle_private.facts for select to castly_projection_worker using(true);
grant select,insert,update,delete on admin_private.metric_cells to castly_projection_worker;
create policy recovery_read on admin_private.metric_cells for select to castly_projection_worker using(true);
create policy recovery_insert on admin_private.metric_cells for insert to castly_projection_worker with check(pg_trigger_depth()>0);
create policy recovery_update on admin_private.metric_cells for update to castly_projection_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy recovery_delete on admin_private.metric_cells for delete to castly_projection_worker using(pg_trigger_depth()>0);
grant select,insert,update,delete on admin_private.ops_totals to castly_projection_worker;
create policy recovery_read on admin_private.ops_totals for select to castly_projection_worker using(true);
create policy recovery_insert on admin_private.ops_totals for insert to castly_projection_worker with check(pg_trigger_depth()>0);
create policy recovery_update on admin_private.ops_totals for update to castly_projection_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy recovery_delete on admin_private.ops_totals for delete to castly_projection_worker using(pg_trigger_depth()>0);
grant select,insert,update,delete on engagement_analytics.window_cells to castly_projection_worker;
create policy recovery_read on engagement_analytics.window_cells for select to castly_projection_worker using(true);
create policy recovery_insert on engagement_analytics.window_cells for insert to castly_projection_worker with check(pg_trigger_depth()>0);
create policy recovery_update on engagement_analytics.window_cells for update to castly_projection_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy recovery_delete on engagement_analytics.window_cells for delete to castly_projection_worker using(pg_trigger_depth()>0);
grant select,insert,update,delete on engagement_analytics.registration_cells to castly_projection_worker;
create policy recovery_read on engagement_analytics.registration_cells for select to castly_projection_worker using(true);
create policy recovery_insert on engagement_analytics.registration_cells for insert to castly_projection_worker with check(pg_trigger_depth()>0);
create policy recovery_update on engagement_analytics.registration_cells for update to castly_projection_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy recovery_delete on engagement_analytics.registration_cells for delete to castly_projection_worker using(pg_trigger_depth()>0);
grant select,insert,update,delete on inventory_private.cells to castly_projection_worker;
create policy recovery_read on inventory_private.cells for select to castly_projection_worker using(true);
create policy recovery_insert on inventory_private.cells for insert to castly_projection_worker with check(pg_trigger_depth()>0);
create policy recovery_update on inventory_private.cells for update to castly_projection_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy recovery_delete on inventory_private.cells for delete to castly_projection_worker using(pg_trigger_depth()>0);
grant select,insert,update,delete on lifecycle_private.cells to castly_projection_worker;
create policy recovery_read on lifecycle_private.cells for select to castly_projection_worker using(true);
create policy recovery_insert on lifecycle_private.cells for insert to castly_projection_worker with check(pg_trigger_depth()>0);
create policy recovery_update on lifecycle_private.cells for update to castly_projection_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy recovery_delete on lifecycle_private.cells for delete to castly_projection_worker using(pg_trigger_depth()>0);
alter table recovery_private.definitions enable row level security;
revoke all on recovery_private.definitions from public,anon,authenticated;
grant select on recovery_private.definitions to castly_projection_worker;
create policy worker_read on recovery_private.definitions for select to castly_projection_worker using(true);
alter table recovery_private.generations enable row level security;
revoke all on recovery_private.generations from public,anon,authenticated;
grant select on recovery_private.generations to castly_projection_worker;
create policy worker_read on recovery_private.generations for select to castly_projection_worker using(true);
grant insert,update on recovery_private.generations to castly_projection_worker;
create policy worker_append on recovery_private.generations for insert to castly_projection_worker with check(pg_trigger_depth()>0);
create policy worker_change on recovery_private.generations for update to castly_projection_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
alter table recovery_private.runs enable row level security;
revoke all on recovery_private.runs from public,anon,authenticated;
grant select on recovery_private.runs to castly_projection_worker;
create policy worker_read on recovery_private.runs for select to castly_projection_worker using(true);
grant insert,update on recovery_private.runs to castly_projection_worker;
create policy worker_append on recovery_private.runs for insert to castly_projection_worker with check(pg_trigger_depth()>0);
create policy worker_change on recovery_private.runs for update to castly_projection_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
alter table recovery_private.commands enable row level security;
revoke all on recovery_private.commands from public,anon,authenticated;
grant select on recovery_private.commands to castly_projection_worker;
create policy worker_read on recovery_private.commands for select to castly_projection_worker using(true);
alter table recovery_private.events enable row level security;
revoke all on recovery_private.events from public,anon,authenticated;
grant select on recovery_private.events to castly_projection_worker;
create policy worker_read on recovery_private.events for select to castly_projection_worker using(true);
grant insert on recovery_private.events to castly_projection_worker;
create policy worker_append on recovery_private.events for insert to castly_projection_worker with check(pg_trigger_depth()>0);

grant insert on recovery_private.commands to castly_projection_worker;
create policy worker_command on recovery_private.commands for insert to castly_projection_worker with check(true);
grant usage,select on sequence recovery_private.events_sequence_seq to castly_projection_worker;
grant select,insert,update on recovery_private.generations to castly_api,castly_engagement_worker;
create policy source_generation_read on recovery_private.generations for select to castly_api,castly_engagement_worker using(pg_trigger_depth()>0);
create policy source_generation_append on recovery_private.generations for insert to castly_api,castly_engagement_worker with check(pg_trigger_depth()>0);
create policy source_generation_change on recovery_private.generations for update to castly_api,castly_engagement_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
grant usage on schema private,admin_private,engagement_analytics,inventory_private,lifecycle_private to castly_projection_worker;
revoke all on all functions in schema recovery_private from public,anon,authenticated;
grant execute on all functions in schema recovery_private to castly_projection_worker;
grant execute on function inventory_private.permission(text),inventory_private.project(text,uuid,jsonb),inventory_private.refresh_account(uuid),inventory_private.refresh_publication(uuid),inventory_private.refresh_verification(uuid),inventory_private.refresh_access(uuid) to castly_projection_worker;
grant usage on schema billing_private to castly_projection_worker;
grant select(user_id,primary_role) on admin_private.user_directory to castly_projection_worker;
grant select(user_id,published,facts_digest) on admin_private.talent_summaries to castly_projection_worker;
grant select(user_id,verified_until,portfolio_reviewed,facts_digest) on admin_private.badge_summaries to castly_projection_worker;
grant select(user_id,status,expires_at) on admin_private.verification_summaries to castly_projection_worker;
grant select(user_id,classification,entitlement,starts_at,expires_at,revoked_at) on billing_private.membership_provenance to castly_projection_worker;
create policy recovery_source on admin_private.user_directory for select to castly_projection_worker using(true);
create policy recovery_source on admin_private.talent_summaries for select to castly_projection_worker using(true);
create policy recovery_source on admin_private.badge_summaries for select to castly_projection_worker using(true);
create policy recovery_source on admin_private.verification_summaries for select to castly_projection_worker using(true);
create policy recovery_source on billing_private.membership_provenance for select to castly_projection_worker using(true);
grant insert,delete on inventory_private.points to castly_projection_worker;
create policy recovery_insert on inventory_private.points for insert to castly_projection_worker with check(pg_trigger_depth()>0);
create policy recovery_delete on inventory_private.points for delete to castly_projection_worker using(pg_trigger_depth()>0);
grant execute on function recovery_private.touch(text),recovery_private.source_change(),recovery_private.inventory_change() to castly_api,castly_engagement_worker;
-- Only safe summary columns are exposed to the administrative status endpoint.
grant select(family,version,source_scope) on recovery_private.definitions to castly_api;
grant select(id,family,definition_version,state,dry_run,batches,differences,repaired_cells,created_at,updated_at,finished_at,error_code) on recovery_private.runs to castly_api;
create policy definitions_read on recovery_private.definitions for select to castly_api using(private.admin_permission('operations.read'));
create policy status_read on recovery_private.runs for select to castly_api using(private.admin_permission('operations.read'));
-- Expression indexes keep every recovery source page bounded; source pages do not rescan OFFSET.
create index recovery_ops_page on admin_private.ops_records(kind,((created_at at time zone 'UTC')::date),(id::text));
create index recovery_totals_page on admin_private.ops_records(kind,(id::text));
create index recovery_daily_page on admin_private.activity_cells(day,subject_key);
create index recovery_window_page on engagement_analytics.subject_windows(end_day,(mod(int8and(hashtextextended(subject_key,7316),9223372036854775807),16)),subject_key);
create index recovery_registration_page on engagement_analytics.registrations(registered_day,(mod(int8and(hashtextextended(subject_key,7317),9223372036854775807),16)),subject_key);
create index recovery_inventory_page on inventory_private.points(metric,(mod(int8and(hashtextextended(source_id::text,73413),9223372036854775807),16)),((kind||':'||source_id||':'||slot)));
create index recovery_lifecycle_page on lifecycle_private.facts(kind,day,state,policy_version,(mod(int8and(hashtextextended(source_id::text,73414),9223372036854775807),16)),(source_id::text));
commit;
