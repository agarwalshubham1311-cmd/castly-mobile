-- Disposable local metadata fixtures. No provider call, entitlement or financial fact.
begin;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000002',true),set_config('castly.billing.source','google',true),set_config('castly.billing.operation','75300000-0000-0000-0000-000000000001',true),set_config('castly.billing.attempt','75300000-0000-0000-0000-000000000002',true);
set local role castly_api;
insert into billing_private.processing(id,attempt_id,request_key,kind,subject_user,provider_ref,payload_digest) values('75300000-0000-0000-0000-000000000001','75300000-0000-0000-0000-000000000002',repeat('a',64),'VERIFY',private.request_user_id(),repeat('b',64),repeat('c',64));
insert into billing_private.processing_events(operation_id,attempt_id,event,code) values('75300000-0000-0000-0000-000000000001','75300000-0000-0000-0000-000000000002','STARTED','PROCESSING');
update billing_private.processing set state='RETRYABLE_FAILURE',outcome_code='PROVIDER_UNAVAILABLE' where id='75300000-0000-0000-0000-000000000001';
insert into billing_private.processing_events(operation_id,attempt_id,event,code) values('75300000-0000-0000-0000-000000000001','75300000-0000-0000-0000-000000000002','RETRYABLE_FAILURE','PROVIDER_UNAVAILABLE');
select set_config('castly.subscription_verified','yes',true);
insert into public.subscription_grants(user_id,entitlement,source,source_key,expires_at) values(private.request_user_id(),'creator_pro','google_play','google:'||repeat('b',64),now()+interval '1 year');
reset role;
commit;
