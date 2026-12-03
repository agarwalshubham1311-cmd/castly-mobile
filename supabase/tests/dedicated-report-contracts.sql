begin;
-- Hosted-style restriction is reproduced only inside this disposable rolled-back fixture.
revoke usage on schema auth from castly_api;
create schema dedicated_report_test;
create function dedicated_report_test.ok(v boolean,label text) returns void language plpgsql security invoker as $$begin if v is distinct from true then raise exception 'FAIL %',label;end if;raise notice 'PASS %',label;end$$;
create function dedicated_report_test.denied(statement text,label text) returns void language plpgsql security invoker as $$begin begin execute statement;exception when insufficient_privilege then raise notice 'PASS %',label;return;end;raise exception 'FAIL % unexpectedly permitted',label;end$$;
create function dedicated_report_test.invalid(statement text,label text) returns void language plpgsql security invoker as $$begin begin execute statement;exception when invalid_parameter_value or check_violation then raise notice 'PASS %',label;return;end;raise exception 'FAIL % invalid report accepted',label;end$$;
grant usage on schema dedicated_report_test to castly_api;
grant execute on all functions in schema dedicated_report_test to castly_api;
insert into auth.users(id) values('76600000-0000-0000-0000-000000000001'),('76600000-0000-0000-0000-000000000002'),('76600000-0000-0000-0000-000000000003');
set local castly.admin_bootstrap_reviewed='M7.1-owner-approved';
insert into admin_private.principals(user_id,roles,state) values('76600000-0000-0000-0000-000000000001',array['SUPER_ADMIN'],'active'),('76600000-0000-0000-0000-000000000002',array['FINANCE_ADMIN'],'active');
select set_config('request.jwt.claim.sub','76600000-0000-0000-0000-000000000001',true),set_config('request.admin.aal2','true',true),set_config('request.admin.mfa_at',now()::text,true),set_config('request.admin.auth_session','76600000-0000-0000-0000-000000000099',true),set_config('request.admin.reason','Synthetic dedicated report permission validation',true),set_config('request.admin.request_id',gen_random_uuid()::text,true),set_config('request.admin.ip','fixture',true),set_config('request.admin.agent','other',true);
set local role castly_api;
insert into admin_private.sessions(user_id,auth_session_id,principal_version,ip_fingerprint,agent_family) values(private.request_user_id(),'76600000-0000-0000-0000-000000000099',1,'fixture','other') returning id as admin_session \gset
select set_config('request.admin.session',:'admin_session',true);
do $$declare report_name text;begin
 foreach report_name in array array['user-growth','talent-growth','booking-performance','subscription-performance','verified-financial-metrics','verification-operations','moderation-operations','dispute-operations','support-operations','restrictions-appeals','operational-health','engagement-retention'] loop
  insert into admin_private.report_exports(report,from_day,until_day,row_count) values(report_name,current_date,current_date,0);
  perform dedicated_report_test.ok(exists(select 1 from admin_private.report_exports e join admin_private.audit a on a.target_id=e.id and a.action='report.exported' where e.actor_id=private.request_user_id() and e.report=report_name),'dedicated source/read/export/audit: '||report_name);
 end loop;
end$$;
select dedicated_report_test.invalid($q$select private.report_read_permission('private-messages')$q$,'unknown source report cannot inherit a fallback permission');
select dedicated_report_test.invalid($q$insert into admin_private.report_exports(report,from_day,until_day,row_count) values('user-growth',current_date,current_date,1001)$q$,'existing export row limit remains enforced');
select dedicated_report_test.denied($q$update admin_private.report_exports set row_count=0$q$,'ordinary administrator cannot rewrite export metadata');
select dedicated_report_test.denied($q$delete from admin_private.report_exports$q$,'ordinary administrator cannot erase export audit metadata');
select set_config('request.admin.mfa_at',(now()-interval '6 minutes')::text,true);
select dedicated_report_test.denied($q$insert into admin_private.report_exports(report,from_day,until_day,row_count) values('user-growth',current_date,current_date,0)$q$,'recent MFA is mandatory for dedicated export metadata');
reset role;
select set_config('request.jwt.claim.sub','76600000-0000-0000-0000-000000000002',true),set_config('request.admin.mfa_at',now()::text,true),set_config('request.admin.auth_session','76600000-0000-0000-0000-000000000098',true);
set local role castly_api;
insert into admin_private.sessions(user_id,auth_session_id,principal_version,ip_fingerprint,agent_family) values(private.request_user_id(),'76600000-0000-0000-0000-000000000098',1,'fixture','other') returning id as finance_session \gset
select set_config('request.admin.session',:'finance_session',true);
select dedicated_report_test.denied($q$insert into admin_private.report_exports(report,from_day,until_day,row_count) values('user-growth',current_date,current_date,0)$q$,'finance export permission alone cannot export account analytics');
insert into admin_private.report_exports(report,from_day,until_day,row_count) values('verified-financial-metrics',current_date,current_date,0);
select dedicated_report_test.ok((select count(*)=1 and bool_and(actor_id=private.request_user_id()) from admin_private.report_exports),'export metadata remains actor-only and source-authorized');
reset role;
select set_config('request.jwt.claim.sub','76600000-0000-0000-0000-000000000003',true),set_config('request.admin.session','',true);
set local role castly_api;
select dedicated_report_test.ok(not exists(select 1 from admin_private.report_exports),'ordinary business actor cannot read administrator report metadata');
select dedicated_report_test.denied($q$insert into admin_private.report_exports(report,from_day,until_day,row_count) values('user-growth',current_date,current_date,0)$q$,'ordinary business actor cannot create administrator exports');
reset role;
select dedicated_report_test.ok(not has_schema_privilege('castly_api','auth','USAGE') and not has_function_privilege('authenticated','private.report_read_permission(text)','EXECUTE') and not has_table_privilege('anon','admin_private.report_exports','SELECT'),'report contracts introduce no auth or browser-role privilege');
select dedicated_report_test.ok((select not prosecdef from pg_proc where oid='private.report_read_permission(text)'::regprocedure),'report permission mapping remains security invoker');
rollback;
