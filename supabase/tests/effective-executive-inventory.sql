begin;
revoke usage on schema auth from castly_api;
create schema inventory_test;
create function inventory_test.ok(v boolean,label text) returns void language plpgsql security invoker as $$begin if v is distinct from true then raise exception 'FAIL %',label;end if;raise notice 'PASS %',label;end$$;
create function inventory_test.denied(statement text,label text) returns void language plpgsql security invoker as $$begin begin execute statement;exception when insufficient_privilege then raise notice 'PASS %',label;return;end;raise exception 'FAIL % unexpectedly permitted',label;end$$;
grant usage on schema inventory_test to castly_api;
grant execute on all functions in schema inventory_test to castly_api;
insert into auth.users(id) select ('76700000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,5)i;
update public.users set primary_role='talent' where id in('76700000-0000-0000-0000-000000000004','76700000-0000-0000-0000-000000000005');
insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('76700000-0000-0000-0000-000000000004','Synthetic verified inventory','actors','Public Pune',1000,'Synthetic inventory fixture',true);
set local castly.admin_bootstrap_reviewed='M7.1-owner-approved';
insert into admin_private.principals(user_id,roles,state) values('76700000-0000-0000-0000-000000000001',array['SUPER_ADMIN'],'active'),('76700000-0000-0000-0000-000000000002',array['ANALYST'],'active');
select set_config('request.jwt.claim.sub','76700000-0000-0000-0000-000000000001',true),set_config('request.admin.aal2','true',true),set_config('request.admin.mfa_at',now()::text,true),set_config('request.admin.auth_session','76700000-0000-0000-0000-000000000099',true),set_config('request.admin.reason','Synthetic inventory regression',true),set_config('request.admin.request_id',gen_random_uuid()::text,true),set_config('request.admin.ip','fixture',true),set_config('request.admin.agent','other',true);
set local role castly_api;
insert into admin_private.sessions(user_id,auth_session_id,principal_version,ip_fingerprint,agent_family) values(private.request_user_id(),'76700000-0000-0000-0000-000000000099',1,'fixture','other') returning id as super_session \gset
select set_config('request.admin.session',:'super_session',true);
select inventory_private.current_count('active_creator_access',statement_timestamp()) as access_before,inventory_private.current_count('effectively_verified_talent',statement_timestamp()) as verified_before,inventory_private.current_count('active_creator_access',statement_timestamp()+interval '3 days') as gap_before,inventory_private.current_count('active_creator_access',statement_timestamp()+interval '4 days 12 hours') as later_before,inventory_private.current_count('effectively_verified_talent',statement_timestamp()+interval '1 day 5 seconds') as expiry_before \gset
reset role;
insert into public.subscription_grants(id,user_id,entitlement,source,source_key,starts_at,expires_at) values
 ('76700000-0000-0000-0000-000000000010','76700000-0000-0000-0000-000000000003','creator_pro','legacy','inventory:first',now()-interval '1 day',now()+interval '1 day'),
 ('76700000-0000-0000-0000-000000000011','76700000-0000-0000-0000-000000000003','creator_pro','legacy','inventory:overlap',now()-interval '2 days',now()+interval '2 days'),
 ('76700000-0000-0000-0000-000000000012','76700000-0000-0000-0000-000000000003','creator_pro','legacy','inventory:future-gap',now()+interval '4 days',now()+interval '5 days'),
 ('76700000-0000-0000-0000-000000000013','76700000-0000-0000-0000-000000000005','creator_pro','legacy','inventory:future-owner',now()+interval '1 day',now()+interval '2 days');
set local role castly_api;
select inventory_test.ok(inventory_private.current_count('active_creator_access',statement_timestamp())=:'access_before'::bigint+1,'overlapping grants count one currently active owner; future owners excluded');
select inventory_test.ok(inventory_private.current_count('active_creator_access',statement_timestamp()+interval '3 days')=:'gap_before'::bigint,'distinct validity union preserves the real gap');
select inventory_test.ok(inventory_private.current_count('active_creator_access',statement_timestamp()+interval '4 days 12 hours')=:'later_before'::bigint+1,'later disjoint interval resumes one owner without double counting');
select inventory_test.ok(not exists(select 1 from inventory_private.points),'even administrators cannot enumerate source identifiers');
select inventory_test.denied($q$select inventory_private.refresh_access('76700000-0000-0000-0000-000000000003')$q$,'direct refresh cannot fabricate a trigger context');
select inventory_test.denied($q$select inventory_private.project('access','76700000-0000-0000-0000-000000000003','[]')$q$,'direct projection rewrite denied');
with attempted as(update inventory_private.cells set value=999 returning metric) select inventory_test.ok((select count(*)=0 from attempted),'administrator cannot override inventory counters');
reset role;
insert into public.verification_requests(user_id,status,statement,consent_version,expires_at) values('76700000-0000-0000-0000-000000000004','VERIFIED','Synthetic portfolio review statement for inventory','verification-v1',now()+interval '2 days');
insert into public.creator_verification_badges(user_id,verified_until,portfolio_reviewed,profile_facts) select id,now()+interval '1 day',true,trust_private.review_facts(t) from public.talent_profiles t where id='76700000-0000-0000-0000-000000000004';
set local role castly_api;
select inventory_test.ok(inventory_private.current_count('effectively_verified_talent',statement_timestamp())=:'verified_before'::bigint+1,'one matching unexpired reviewed talent counts once, not requests');
select inventory_test.ok(inventory_private.current_count('effectively_verified_talent',statement_timestamp()+interval '1 day 5 seconds')=:'expiry_before'::bigint,'badge expiry removes effective verification before request expiry without a worker');
reset role;
update public.talent_profiles set bio='Synthetic changed facts invalidate public badge' where id='76700000-0000-0000-0000-000000000004';
set local role castly_api;
select inventory_test.ok(inventory_private.current_count('effectively_verified_talent',statement_timestamp())=:'verified_before'::bigint,'profile facts change removes effective verification synchronously');
reset role;
update public.creator_verification_badges b set profile_facts=trust_private.review_facts(t) from public.talent_profiles t where b.user_id=t.id and t.id='76700000-0000-0000-0000-000000000004';
set local role castly_api;
select inventory_test.ok(inventory_private.current_count('effectively_verified_talent',statement_timestamp())=:'verified_before'::bigint+1,'new matching badge restores current effective observation');
reset role;
savepoint source_rollback;
update public.subscription_grants set revoked_at=now() where id in('76700000-0000-0000-0000-000000000010','76700000-0000-0000-0000-000000000011');
set local role castly_api;
select inventory_test.ok(inventory_private.current_count('active_creator_access',statement_timestamp())=:'access_before'::bigint,'revocation removes the present interval while preserving a future gap');
reset role;
rollback to source_rollback;
set local role castly_api;
select inventory_test.ok(inventory_private.current_count('active_creator_access',statement_timestamp())=:'access_before'::bigint+1,'rollback atomically restores source and distinct inventory');
reset role;
select set_config('request.jwt.claim.sub','76700000-0000-0000-0000-000000000002',true),set_config('request.admin.auth_session','76700000-0000-0000-0000-000000000098',true);
set local role castly_api;
insert into admin_private.sessions(user_id,auth_session_id,principal_version,ip_fingerprint,agent_family) values(private.request_user_id(),'76700000-0000-0000-0000-000000000098',1,'fixture','other') returning id as analyst_session \gset
select set_config('request.admin.session',:'analyst_session',true);
select inventory_test.ok(inventory_private.current_count('effectively_verified_talent',statement_timestamp())=:'verified_before'::bigint+1,'analyst can read only minimized verification inventory under its purpose');
select inventory_test.denied($q$select inventory_private.current_count('active_creator_access',statement_timestamp())$q$,'analyst cannot access financial-purpose membership inventory');
reset role;
select set_config('request.jwt.claim.sub','76700000-0000-0000-0000-000000000003',true),set_config('request.admin.session','',true);
set local role castly_api;
select inventory_test.denied($q$select inventory_private.current_count('accounts.total',statement_timestamp())$q$,'ordinary account cannot read executive inventory');
reset role;
select inventory_test.ok(not has_schema_privilege('authenticated','inventory_private','USAGE') and not has_schema_privilege('anon','inventory_private','USAGE') and not has_schema_privilege('castly_api','auth','USAGE'),'inventory retains private and hosted auth-schema boundaries');
select inventory_test.ok(not exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='inventory_private' and p.prosecdef),'all inventory functions remain invoker');
rollback;
