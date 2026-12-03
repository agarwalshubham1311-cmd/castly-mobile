-- Synthetic local metadata; no real account observation or hosted execution.
do $$begin if current_database()<>'castly_spring_test' then raise exception 'Disposable fixture database required';end if;end$$;
insert into admin_private.audit(actor_id,action,request_id,reason,outcome,ip_fingerprint,agent_family)
 values('00000000-0000-0000-0000-000000000002','access.denied','76200000-0000-0000-0000-000000000001','Synthetic denied-access source for browser validation','denied','fixture-private-fingerprint','other');
