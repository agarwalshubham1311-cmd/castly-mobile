begin;
-- Reproduce hosted identity restrictions inside this disposable, rolled-back fixture.
-- Fresh historical replay contains an old auth-USAGE proposal; the index migration changes no grants.
revoke usage on schema auth from castly_api;
create schema source_index_test;
create function source_index_test.ok(v boolean,label text) returns void language plpgsql security invoker as $$begin if v is distinct from true then raise exception 'FAIL %',label;end if;raise notice 'PASS %',label;end$$;
grant usage on schema source_index_test to castly_api;
grant execute on function source_index_test.ok(boolean,text) to castly_api;
select source_index_test.ok((select count(*)=10 and bool_and(i.indisvalid) from pg_class c join pg_namespace n on n.oid=c.relnamespace join pg_index i on i.indexrelid=c.oid where c.relname in('investigation_denial_cursor','investigation_denial_subject','investigation_safety_cancel_cursor','investigation_safety_cancel_client','investigation_safety_cancel_talent','investigation_billing_subject','investigation_enforcement_subject','investigation_compromise_cursor','investigation_enforcement_event_resource','investigation_billing_failure_source')),'all ten bounded source/correlation indexes are valid');
select source_index_test.ok((select indisunique and indisvalid from pg_index where indexrelid='admin_private.investigation_one_active_source'::regclass),'one active investigation per reliable report reference is enforced by a unique index');
select source_index_test.ok(not has_schema_privilege('castly_api','auth','USAGE') and not exists(select 1 from pg_roles where rolname='castly_api' and(rolsuper or rolbypassrls or rolcreaterole)),'source indexes do not alter restricted role or auth schema boundary');
insert into auth.users(id) values('76100000-0000-0000-0000-000000000001'),('76100000-0000-0000-0000-000000000002');
insert into admin_private.audit(actor_id,action,request_id,reason,outcome,ip_fingerprint,agent_family) values('76100000-0000-0000-0000-000000000001','access.denied',gen_random_uuid(),'Synthetic source privacy check','denied','private-fixture-fingerprint','other');
select set_config('request.jwt.claim.sub','76100000-0000-0000-0000-000000000002',true);
set local role castly_api;
select source_index_test.ok(not exists(select 1 from admin_private.audit where actor_id='76100000-0000-0000-0000-000000000001'),'ordinary business actor cannot read privileged denial source after indexing');
select source_index_test.ok(not exists(select 1 from admin_private.talent_summaries) and not exists(select 1 from admin_private.badge_summaries),'source indexes do not widen private profile/badge read models');
select source_index_test.ok(not has_table_privilege('authenticated','admin_private.audit','SELECT') and not has_table_privilege('anon','billing_private.processing','SELECT'),'no browser grants are introduced for audit or billing sources');
reset role;
select source_index_test.ok((select bool_and(relrowsecurity) from pg_class where oid in('admin_private.audit'::regclass,'marketplace_private.cancellation_reasons'::regclass,'admin_private.talent_summaries'::regclass,'admin_private.badge_summaries'::regclass,'billing_private.processing'::regclass,'enforcement_private.decisions'::regclass)),'all original source tables retain RLS');
rollback;
