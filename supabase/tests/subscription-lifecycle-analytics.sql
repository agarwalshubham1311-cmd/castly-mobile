begin;
revoke usage on schema auth from castly_api;
create schema subscription_lifecycle_test;
create function subscription_lifecycle_test.ok(v boolean,label text) returns void language plpgsql security invoker as $$begin if v is distinct from true then raise exception 'FAIL %',label;end if;raise notice 'PASS %',label;end$$;
create function subscription_lifecycle_test.denied(statement text,label text) returns void language plpgsql security invoker as $$begin begin execute statement;exception when insufficient_privilege then raise notice 'PASS %',label;return;end;raise exception 'FAIL % unexpectedly permitted',label;end$$;
grant usage on schema subscription_lifecycle_test to castly_api;
grant execute on all functions in schema subscription_lifecycle_test to castly_api;
insert into auth.users(id) values('77800000-0000-0000-0000-000000000001'),('77800000-0000-0000-0000-000000000002');
set local castly.admin_bootstrap_reviewed='M7.1-owner-approved';
insert into admin_private.principals(user_id,roles,state) values('77800000-0000-0000-0000-000000000001',array['FINANCE_ADMIN'],'active');
-- Actual grant source hooks: capture begins now, never at an invented historical access endpoint.
insert into public.subscription_grants(id,user_id,entitlement,source,source_key,starts_at,expires_at) values
('77800000-0000-0000-0000-000000000101','77800000-0000-0000-0000-000000000002','creator_pro','legacy','synthetic-lifecycle-one',clock_timestamp()-interval '1 day',clock_timestamp()+interval '40 days'),
('77800000-0000-0000-0000-000000000102','77800000-0000-0000-0000-000000000002','creator_pro','legacy','synthetic-lifecycle-two',clock_timestamp()-interval '1 day',clock_timestamp()+interval '50 days');
select subscription_lifecycle_test.ok((select count(*)=2 and bool_and(starts_at>clock_timestamp()-interval '1 minute') from subscription_analytics.spans where user_ref='77800000-0000-0000-0000-000000000002'),'source hooks retain prospective observed spans instead of reconstructing history');
select subscription_lifecycle_test.ok((select sum(delta)=1 from subscription_analytics.owner_edges where user_ref='77800000-0000-0000-0000-000000000002' and classification='ALL_ACCESS' and day<=current_date),'overlapping grants count one distinct access owner');
select subscription_lifecycle_test.ok((select count(*)=1 from subscription_analytics.entries where user_ref='77800000-0000-0000-0000-000000000002'),'multiple grants preserve one owner entry cohort');
savepoint expiry_extension;
update public.subscription_grants set expires_at=clock_timestamp()+interval '60 days' where id='77800000-0000-0000-0000-000000000101';
select subscription_lifecycle_test.ok((select count(*)=1 from subscription_analytics.spans where grant_ref='77800000-0000-0000-0000-000000000101'),'same observed access extension does not invent a new entry');
rollback to expiry_extension;
select subscription_lifecycle_test.ok((select ends_at<clock_timestamp()+interval '41 days' from subscription_analytics.spans where grant_ref='77800000-0000-0000-0000-000000000101'),'rolled-back grant extensions restore source and lifecycle projections');
update public.subscription_grants set revoked_at=clock_timestamp() where id='77800000-0000-0000-0000-000000000101';
select subscription_lifecycle_test.ok((select ended_kind='OBSERVED_END' and ends_at<=clock_timestamp() from subscription_analytics.spans where grant_ref='77800000-0000-0000-0000-000000000101'),'observed revocation closes access without calling it natural expiry');
select subscription_lifecycle_test.ok((select sum(delta)=1 from subscription_analytics.owner_edges where user_ref='77800000-0000-0000-0000-000000000002' and classification='ALL_ACCESS' and day<=current_date),'remaining overlap retains exactly one owner after revocation');
-- Synthetic retained observations test canonical event uniqueness and rollback independently of provider calls.
select subscription_analytics.observe('synthetic-unique-renewal','RENEWAL_OBSERVED','UNKNOWN','77800000-0000-0000-0000-000000000002','2020-01-01');
select subscription_analytics.observe('synthetic-unique-renewal','RENEWAL_OBSERVED','UNKNOWN','77800000-0000-0000-0000-000000000002','2020-01-01');
select subscription_lifecycle_test.ok((select count(*)=1 from subscription_analytics.observations where event_key='synthetic-unique-renewal') and(select sum(records)=1 and sum(owners)=1 from subscription_analytics.observation_cells where day='2020-01-01' and event='RENEWAL_OBSERVED'),'repeat canonical observation cannot inflate renewal or owner cohorts');
savepoint observation_rollback;
select subscription_analytics.observe('synthetic-rolledback','CANCELLATION_OBSERVED','UNKNOWN','77800000-0000-0000-0000-000000000002','2020-01-02');
rollback to observation_rollback;
select subscription_lifecycle_test.ok(not exists(select 1 from subscription_analytics.observations where event_key='synthetic-rolledback'),'source observation rollback is atomic');
-- Restricted API transaction bound to a verified provider context: actual source-event triggers.
select set_config('request.jwt.claim.sub','77800000-0000-0000-0000-000000000002',true),set_config('castly.subscription_verified','yes',true);
set local role castly_api;
insert into public.subscription_orders(user_id,token_hash,product_id,provider_order_id,state,expires_at) values(private.request_user_id(),repeat('8',64),'synthetic.creator','synthetic.lifecycle.order','cancelled',clock_timestamp()+interval '20 days') returning id as lifecycle_order \gset
insert into public.subscription_events(user_id,event_key,order_id,event_type) values(private.request_user_id(),'synthetic-cancellation-first',:'lifecycle_order','cancelled');
insert into public.subscription_events(user_id,event_key,order_id,event_type) values(private.request_user_id(),'synthetic-cancellation-first',:'lifecycle_order','cancelled') on conflict(event_key) do nothing;
insert into public.subscription_events(user_id,event_key,order_id,event_type) values(private.request_user_id(),'synthetic-cancellation-later-period',:'lifecycle_order','cancelled');
insert into private.subscription_replaced_tokens(token_hash,replacement_hash,user_id) values(repeat('8',64),repeat('9',64),private.request_user_id());
select set_config('castly.billing.source','google',true),set_config('castly.billing.operation','77800000-0000-0000-0000-000000000301',true),set_config('castly.billing.attempt','77800000-0000-0000-0000-000000000302',true);
insert into billing_private.processing(id,attempt_id,request_key,kind,subject_user,provider_ref,payload_digest) values('77800000-0000-0000-0000-000000000301','77800000-0000-0000-0000-000000000302',repeat('7',64),'VERIFY',private.request_user_id(),repeat('8',64),repeat('6',64));
insert into billing_private.processing_events(operation_id,attempt_id,event,code) values('77800000-0000-0000-0000-000000000301','77800000-0000-0000-0000-000000000302','RENEWAL','VERIFIED_PERIOD_EXTENSION'),('77800000-0000-0000-0000-000000000301','77800000-0000-0000-0000-000000000302','RENEWAL','VERIFIED_PERIOD_EXTENSION');

set local timezone='Pacific/Auckland';
insert into billing_private.processing_events(operation_id,attempt_id,event,code) values('77800000-0000-0000-0000-000000000301','77800000-0000-0000-0000-000000000302','RENEWAL','VERIFIED_PERIOD_EXTENSION');
set local timezone='UTC';
reset role;
select subscription_lifecycle_test.ok((select count(*)=2 from subscription_analytics.observations where event='CANCELLATION_OBSERVED' and user_ref='77800000-0000-0000-0000-000000000002'),'distinct verified cancellation facts survive while repeat event cannot duplicate');
select subscription_lifecycle_test.ok((select count(*)=1 from subscription_analytics.observations where event='REPLACEMENT_OBSERVED' and user_ref='77800000-0000-0000-0000-000000000002'),'actual restricted replacement source projects a single relationship observation');
select subscription_lifecycle_test.ok((select count(*)=1 from subscription_analytics.observations where event='RENEWAL_OBSERVED' and observed_at::date=current_date and user_ref='77800000-0000-0000-0000-000000000002'),'verified period identity deduplicates repeated processing renewal markers');
select set_config('castly.subscription_verified','',true);
select set_config('request.jwt.claim.sub','77800000-0000-0000-0000-000000000001',true),set_config('request.admin.aal2','true',true),set_config('request.admin.mfa_at',now()::text,true),set_config('request.admin.auth_session','77800000-0000-0000-0000-000000000099',true),set_config('request.admin.reason','Synthetic lifecycle boundary review',true),set_config('request.admin.request_id',gen_random_uuid()::text,true),set_config('request.admin.ip','fixture',true),set_config('request.admin.agent','other',true);
set local role castly_api;
insert into admin_private.sessions(user_id,auth_session_id,principal_version,ip_fingerprint,agent_family) values(private.request_user_id(),'77800000-0000-0000-0000-000000000099',1,'fixture','other') returning id as subscription_session \gset
select set_config('request.admin.session',:'subscription_session',true);
select subscription_lifecycle_test.ok((select sum(records)=1 from subscription_analytics.observation_cells where day='2020-01-01'),'finance may read aggregate observations with a bound administrative session');
select subscription_lifecycle_test.ok(not exists(select 1 from subscription_analytics.observations) and not exists(select 1 from subscription_analytics.spans) and not exists(select 1 from subscription_analytics.entries),'finance cannot enumerate subject-linked lifecycle source facts');
select subscription_lifecycle_test.denied($q$select subscription_analytics.observe('forged','RENEWAL_OBSERVED','UNKNOWN','77800000-0000-0000-0000-000000000002',now())$q$,'finance cannot invoke source-only observation writer');
select subscription_lifecycle_test.denied($q$select subscription_analytics.refresh_owner('77800000-0000-0000-0000-000000000002')$q$,'finance cannot invoke source-only owner writer');
select subscription_lifecycle_test.denied($q$select subscription_analytics.membership('77800000-0000-0000-0000-000000000101',true)$q$,'finance cannot forge baseline membership projection');
select subscription_lifecycle_test.denied($q$insert into subscription_analytics.observation_cells values(current_date,'RENEWAL_OBSERVED','UNKNOWN',0,99,99)$q$,'finance cannot forge aggregate observations');
with changed as(update subscription_analytics.retention_cells set retained=0 returning day) select subscription_lifecycle_test.ok((select count(*)=0 from changed),'finance cannot rewrite retained outcomes');
reset role;
select set_config('request.jwt.claim.sub','77800000-0000-0000-0000-000000000002',true),set_config('request.admin.session','',true);
set local role castly_api;
select subscription_lifecycle_test.ok(not exists(select 1 from subscription_analytics.observation_cells) and not exists(select 1 from subscription_analytics.trend_cells),'ordinary account cannot read lifecycle administrative analytics');
reset role;
select subscription_lifecycle_test.ok(not has_schema_privilege('castly_api','auth','USAGE') and not has_schema_privilege('authenticated','subscription_analytics','USAGE') and not has_schema_privilege('anon','subscription_analytics','USAGE'),'lifecycle preserves hosted identity fallback and private schema boundary');
select subscription_lifecycle_test.ok(not exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='subscription_analytics' and p.prosecdef),'all lifecycle functions remain security invoker');
rollback;
