begin;
create schema billing_case_test;
create function billing_case_test.ok(v boolean,label text) returns void language plpgsql security invoker as $$begin if v is distinct from true then raise exception 'FAIL %',label;end if;raise notice 'PASS %',label;end$$;
create function billing_case_test.denied(statement text,label text) returns void language plpgsql security invoker as $$begin begin execute statement;exception when insufficient_privilege then raise notice 'PASS %',label;return;end;raise exception 'FAIL % unexpectedly permitted',label;end$$;
grant usage on schema billing_case_test to castly_api;
grant execute on all functions in schema billing_case_test to castly_api;
insert into auth.users(id) values('75500000-0000-0000-0000-000000000001'),('75500000-0000-0000-0000-000000000002'),('75500000-0000-0000-0000-000000000003');
set local castly.admin_bootstrap_reviewed='M7.1-owner-approved';
insert into admin_private.principals(user_id,roles,state) values('75500000-0000-0000-0000-000000000001',array['FINANCE_ADMIN'],'active'),('75500000-0000-0000-0000-000000000002',array['SUPPORT_AGENT'],'active');
select set_config('request.jwt.claim.sub','75500000-0000-0000-0000-000000000003',true),set_config('castly.billing.source','google',true),set_config('castly.billing.operation','75500000-0000-0000-0000-000000000010',true),set_config('castly.billing.attempt','75500000-0000-0000-0000-000000000011',true);
set local role castly_api;
insert into billing_private.processing(id,attempt_id,request_key,kind,subject_user,provider_ref,payload_digest) values('75500000-0000-0000-0000-000000000010','75500000-0000-0000-0000-000000000011',repeat('e',64),'VERIFY',private.request_user_id(),repeat('f',64),repeat('a',64));
reset role;
select set_config('request.jwt.claim.sub','75500000-0000-0000-0000-000000000001',true),set_config('request.admin.aal2','true',true),set_config('request.admin.mfa_at',now()::text,true),set_config('request.admin.auth_session','75500000-0000-0000-0000-000000000099',true),set_config('request.admin.reason','Synthetic finance-scoped source case review',true),set_config('request.admin.request_id',gen_random_uuid()::text,true),set_config('request.admin.ip','fixture',true),set_config('request.admin.agent','other',true);
set local role castly_api;
insert into admin_private.sessions(user_id,auth_session_id,principal_version,ip_fingerprint,agent_family) values(private.request_user_id(),'75500000-0000-0000-0000-000000000099',1,'fixture','other') returning id as finance_session \gset
select set_config('request.admin.session',:'finance_session',true);
select billing_case_test.ok(private.ops_case_permission('billing',true),'finance coordination permission is distinct from subscription source writes');
insert into admin_private.support_cases(request_key,category,resource_id,priority) values(gen_random_uuid(),'billing','75500000-0000-0000-0000-000000000010','NORMAL') returning id as case_id \gset
insert into admin_private.case_notes(case_id,request_key,note) values(:'case_id',gen_random_uuid(),'Synthetic finance-confidential operational finding');
select billing_case_test.ok((select access_scope='BILLING' and confidential and owner_id is null from support_private.case_access where case_id=:'case_id'),'billing domain is confidential and never gains an owner conversation');
select billing_case_test.ok(not support_private.participant(:'case_id'),'finance case assignment cannot create booking or support participant access');
select billing_case_test.ok((select count(*)=1 from admin_private.ops_records where kind='billing_case' and id=:'case_id'),'billing minimized source row has its own permission domain');
select billing_case_test.ok(operations_private.prefix_count('billing.unassigned',now())>=1,'finance reads exact sharded billing workload counters');
update admin_private.support_cases set assigned_to=private.request_user_id(),status='ASSIGNED',version=version+1 where id=:'case_id';
select billing_case_test.ok((select count(*)=1 from admin_private.case_notes where case_id=:'case_id'),'finance can read only its scoped note metadata');
select billing_case_test.denied($q$insert into private.subscription_admins(user_id) values(private.request_user_id())$q$,'case coordination does not grant membership in entitlement reviewer roster');
select billing_case_test.denied($q$insert into public.subscription_grants(user_id,entitlement,source,source_key) values('75500000-0000-0000-0000-000000000003','creator_pro','legacy','forged:finance-case')$q$,'finance coordination does not grant another account subscription access');
select billing_case_test.denied($q$delete from admin_private.case_events$q$,'finance case history remains immutable');
reset role;
select set_config('request.jwt.claim.sub','75500000-0000-0000-0000-000000000002',true),set_config('request.admin.auth_session','75500000-0000-0000-0000-000000000098',true);
set local role castly_api;
insert into admin_private.sessions(user_id,auth_session_id,principal_version,ip_fingerprint,agent_family) values(private.request_user_id(),'75500000-0000-0000-0000-000000000098',1,'fixture','other') returning id as support_session \gset
select set_config('request.admin.session',:'support_session',true);
select billing_case_test.ok(not exists(select 1 from admin_private.support_cases where category='billing'),'general support cannot enumerate billing cases');
select billing_case_test.ok(not exists(select 1 from admin_private.case_notes where case_id=:'case_id'),'general support cannot read billing note metadata');
select billing_case_test.ok(not exists(select 1 from support_private.note_content b join admin_private.case_notes n on n.id=b.note_id where n.case_id=:'case_id'),'general support cannot read separated finance note bodies');
select billing_case_test.ok(not exists(select 1 from support_private.case_access where access_scope='BILLING'),'general support cannot enumerate billing access cache');
select billing_case_test.ok(not exists(select 1 from admin_private.ops_records where kind='billing_case'),'general support cannot enumerate minimized billing case facts');
select billing_case_test.ok(not exists(select 1 from billing_private.case_staff_directory),'general support cannot enumerate eligible finance staff');
select billing_case_test.denied($q$select operations_private.prefix_count('billing.overdue',now())$q$,'general support cannot read finance-only workload totals');
reset role;
-- Reviewed local source role change; no hosted role or schema is altered.
update admin_private.principals set roles=array['SUPPORT_AGENT'],version=version+1 where user_id='75500000-0000-0000-0000-000000000001';
select billing_case_test.ok((select assigned_to is null and status='ESCALATED' and version=3 from admin_private.support_cases where id=:'case_id'),'source authority revocation removes active billing assignment transactionally');
select billing_case_test.ok(not exists(select 1 from billing_private.case_staff_directory where user_id='75500000-0000-0000-0000-000000000001'),'revoked finance scope disappears from assignment directory');
select billing_case_test.ok((select count(*)=3 from admin_private.case_events where case_id=:'case_id'),'authority invalidation preserves immutable case events');
rollback;
