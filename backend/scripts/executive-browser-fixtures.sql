-- Synthetic local browser stock. Never hosted data or evidence of actual payment.
do $$begin if current_database()<>'castly_spring_test' then raise exception 'Disposable fixture only';end if;end$$;
insert into auth.users(id) select ('77000000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,5)i;
update public.users set primary_role='talent' where id::text like '77000000-%';
insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) select id,'Synthetic executive talent','actors','Public Pune',1000,'Synthetic reviewed public facts',true from public.users where id::text like '77000000-%';
insert into public.verification_requests(user_id,status,statement,consent_version,expires_at) select id,'VERIFIED','Synthetic verified browser inventory statement','verification-v1',now()+interval '2 days' from public.users where id::text like '77000000-%';
insert into public.creator_verification_badges(user_id,verified_until,portfolio_reviewed,profile_facts) select id,now()+interval '1 day',true,trust_private.review_facts(t) from public.talent_profiles t where id::text like '77000000-%';
insert into public.subscription_grants(user_id,entitlement,source,source_key,starts_at,expires_at) select u.id,'creator_pro','legacy','inventory:'||u.id||':'||i,now()-interval '1 day',now()+interval '2 days' from public.users u cross join generate_series(1,2)i where u.id::text like '77000000-%';

-- At least five clients prevent the visible total from reconstructing a small role cell.
insert into auth.users(id) select ('77500000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,5)i;
update public.users set primary_role='client' where id::text like '77500000-%';
-- A positive growth chart needs five retained accounts in EVERY present primary-role cell.
-- Keep suppression unchanged; the separate unit tests cover hidden/zero role buckets and gaps.
insert into auth.users(id) select ('77600000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,5)i;
