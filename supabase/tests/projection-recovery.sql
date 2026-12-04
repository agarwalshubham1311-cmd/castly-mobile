begin;
create schema recovery_test;
create function recovery_test.ok(v boolean,label text) returns void language plpgsql security invoker as $$begin if v is distinct from true then raise exception 'FAIL %',label;end if;raise notice 'PASS %',label;end$$;
create function recovery_test.denied(statement text,label text) returns void language plpgsql security invoker as $$begin begin execute statement;exception when insufficient_privilege then raise notice 'PASS %',label;return;end;raise exception 'FAIL % unexpectedly permitted',label;end$$;
create function recovery_test.run(f text,b jsonb,d boolean) returns uuid language plpgsql security invoker as $$declare r uuid:=gen_random_uuid();i integer:=0;s text;begin
 insert into recovery_private.commands(id,action,run_id,family,bucket,dry_run,batch_limit) values(gen_random_uuid(),'START',r,f,b,d,2);
 loop select state into s from recovery_private.runs where id=r;exit when s<>'SCANNING';i:=i+1;if i>100 then raise exception 'test source bound';end if;insert into recovery_private.commands(id,action,run_id,batch_limit) values(gen_random_uuid(),'STEP',r,2);end loop;
 if s='READY' then insert into recovery_private.commands(id,action,run_id) values(gen_random_uuid(),'PUBLISH',r);end if;return r;end$$;
grant usage on schema recovery_test to castly_api,castly_projection_worker;
grant execute on all functions in schema recovery_test to castly_api,castly_projection_worker;
select recovery_test.ok((select not rolcanlogin and not rolsuper and not rolbypassrls and not rolcreatedb and not rolcreaterole from pg_roles where rolname='castly_projection_worker'),'projection identity is disabled and nonprivileged by default');
select recovery_test.ok(not exists(select 1 from pg_auth_members where member=(select oid from pg_roles where rolname='castly_projection_worker')),'projection identity has no role membership');
select recovery_test.ok(not has_schema_privilege('castly_projection_worker','auth','USAGE') and not has_table_privilege('castly_projection_worker','public.bookings','UPDATE'),'projection identity cannot access auth or mutate business bookings');
select recovery_test.ok(not exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='recovery_private' and p.prosecdef),'recovery contains no security definer functions');
select recovery_test.ok(not has_schema_privilege('authenticated','recovery_private','USAGE') and not has_schema_privilege('anon','recovery_private','USAGE'),'browser database identities cannot access recovery');
insert into auth.users(id) values('78700000-0000-0000-0000-000000000001');
-- A real user source generated the canonical account contribution. Deliberately corrupt only disposable projection cells.
insert into admin_private.ops_records(kind,id,status,category,created_at) values('case','78700000-0000-0000-0000-000000000002','OPEN','support','2020-06-01');
update admin_private.metric_cells set value=value+777 where day='2020-06-01' and kind='case' and status='OPEN';
set local role castly_projection_worker;
select recovery_test.denied($q$create temporary table forged_trigger_source(id integer)$q$,'projection identity cannot manufacture temporary triggers');
select recovery_test.denied($q$select recovery_private.publish('operations','{"day":"2020-06-01","kind":"case"}','{}')$q$,'direct projection publication cannot forge command trigger context');
select recovery_test.denied($q$insert into admin_private.metric_cells(day,kind,status,value) values('2020-06-02','case','OPEN',99)$q$,'dedicated worker cannot directly fabricate aggregate cells');
select recovery_test.run('operations','{"day":"2020-06-01","kind":"case"}',true) as dry_run \gset
select recovery_test.ok((select state='COMPLETED' and differences=1 and repaired_cells=0 from recovery_private.runs where id=:'dry_run'),'dry run detects drift and persists bounded observation');
select recovery_test.ok((select value=778 from admin_private.metric_cells where day='2020-06-01' and kind='case' and status='OPEN'),'dry run does not mutate targets');
select recovery_test.run('operations','{"day":"2020-06-01","kind":"case"}',false) as repaired \gset
select recovery_test.ok((select state='COMPLETED' and differences=1 and repaired_cells=1 from recovery_private.runs where id=:'repaired'),'bounded repair publishes expected contribution count atomically');
select recovery_test.ok((select value=1 from admin_private.metric_cells where day='2020-06-01' and kind='case' and status='OPEN'),'repair restores correct source count');
select recovery_test.run('operations','{"day":"2020-06-01","kind":"case"}',false) as duplicate \gset
select recovery_test.ok((select differences=0 and repaired_cells=0 from recovery_private.runs where id=:'duplicate'),'repeated reconciliation is idempotent');
select gen_random_uuid() as stale_run \gset
insert into recovery_private.commands(id,action,run_id,family,bucket,dry_run,batch_limit) values(gen_random_uuid(),'START',:'stale_run','operations','{"day":"2020-06-01","kind":"case"}',false,2);
insert into recovery_private.commands(id,action,run_id,batch_limit) values(gen_random_uuid(),'STEP',:'stale_run',2);
reset role;
delete from admin_private.ops_records where id='78700000-0000-0000-0000-000000000002';
set local role castly_projection_worker;
insert into recovery_private.commands(id,action,run_id) values(gen_random_uuid(),'PUBLISH',:'stale_run');
select recovery_test.ok((select state='STALE' and error_code='SOURCE_CHANGED' from recovery_private.runs where id=:'stale_run'),'source deletion invalidates staged publication');
select recovery_test.ok(not exists(select 1 from admin_private.metric_cells where day='2020-06-01' and kind='case' and value>0),'staged deleted contribution is not resurrected');
insert into recovery_private.commands(id,action,run_id) values(gen_random_uuid(),'RESTART',:'stale_run');
insert into recovery_private.commands(id,action,run_id) values(gen_random_uuid(),'STEP',:'stale_run');
insert into recovery_private.commands(id,action,run_id) values(gen_random_uuid(),'PUBLISH',:'stale_run');
select recovery_test.ok((select state='COMPLETED' and differences=0 from recovery_private.runs where id=:'stale_run'),'restart recaptures generation and recovers a deleted source');
select gen_random_uuid() as failed_run \gset
insert into recovery_private.commands(id,action,run_id,family,bucket) values(gen_random_uuid(),'START',:'failed_run','totals','{"kind":"case"}');
insert into recovery_private.commands(id,action,run_id) values(gen_random_uuid(),'FAIL',:'failed_run');
select recovery_test.ok((select state='FAILED' and error_code='BATCH_FAILED' from recovery_private.runs where id=:'failed_run'),'failure records a fixed code without SQL or payload details');
insert into recovery_private.commands(id,action,run_id) values(gen_random_uuid(),'RESTART',:'failed_run');
select recovery_test.ok((select state='SCANNING' and error_code is null and cursor='' and expected='{}' from recovery_private.runs where id=:'failed_run'),'failure restart resets staging and captures source revision');
select recovery_test.run('daily','{"day":"2020-06-01"}',false) as daily_empty \gset
select recovery_test.run('windows','{"day":"2020-06-01","shard":0}',false) as window_empty \gset
select recovery_test.run('registrations','{"day":"2020-06-01","shard":0}',false) as registrations_empty \gset
select recovery_test.run('inventory','{"metric":"accounts.total","node":0,"shard":0}',true) as inventory_empty \gset
select recovery_test.run('lifecycle','{"kind":"support","day":"2020-06-01","state":"RESOLVED","policy":1,"shard":0}',false) as lifecycle_empty \gset
select recovery_test.ok((select count(*)=5 from recovery_private.runs where id in(:'daily_empty',:'window_empty',:'registrations_empty',:'inventory_empty',:'lifecycle_empty') and state='COMPLETED'),'all reviewed contribution families support bounded empty recovery without invented history');
select recovery_test.denied($q$select display_name from admin_private.user_directory$q$,'inventory maintenance cannot read private directory display names');
select gen_random_uuid() as refresh_run \gset
insert into recovery_private.commands(id,action,run_id,bucket,dry_run) values(gen_random_uuid(),'REFRESH_INVENTORY',:'refresh_run','{"user_id":"78700000-0000-0000-0000-000000000001"}',false);
select recovery_test.ok((select state='COMPLETED' and family='inventory_source' and batches=1 from recovery_private.runs where id=:'refresh_run'),'canonical inventory refresh is restricted to one account per explicit command');
select recovery_test.ok((select count(*)>=1 from recovery_private.events where run_id=:'refresh_run'),'maintenance outcomes are recorded append-only');
select recovery_test.denied($q$update recovery_private.events set event='forged'$q$,'maintenance cannot rewrite immutable event history');
reset role;
select set_config('request.jwt.claim.sub','78700000-0000-0000-0000-000000000001',true);
set local role castly_api;
select recovery_test.ok(not exists(select 1 from recovery_private.runs) and not exists(select 1 from recovery_private.definitions),'ordinary accounts cannot read maintenance observations');
select recovery_test.denied($q$insert into recovery_private.commands(id,action,run_id) values(gen_random_uuid(),'STEP',gen_random_uuid())$q$,'application role cannot execute maintenance even with arbitrary claims');
select recovery_test.denied($q$select recovery_private.sources('totals','{"kind":"account"}','',500)$q$,'application role cannot enumerate raw recovery contribution sources');
reset role;
rollback;
