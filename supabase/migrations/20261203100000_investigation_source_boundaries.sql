-- Bounded source adapters retain original permissions/RLS. No source copies or additional grants.
begin;
create index investigation_denial_cursor on admin_private.audit(id) where outcome='denied';
create index investigation_denial_subject on admin_private.audit(actor_id,id) where outcome='denied';
create index investigation_safety_cancel_cursor on marketplace_private.cancellation_reasons(booking_id) where code='SAFETY_CONCERN';
create index investigation_safety_cancel_client on marketplace_private.cancellation_reasons(client_id,booking_id) where code='SAFETY_CONCERN';
create index investigation_safety_cancel_talent on marketplace_private.cancellation_reasons(talent_id,booking_id) where code='SAFETY_CONCERN';
create index investigation_billing_subject on billing_private.processing(subject_user,id);
create index investigation_enforcement_subject on enforcement_private.decisions(user_id,id);
create index investigation_compromise_cursor on enforcement_private.decisions(id) where reason_code='ACCOUNT_COMPROMISE';
create index investigation_enforcement_event_resource on enforcement_private.events(resource_id,id);
create index investigation_billing_failure_source on billing_private.processing_events(operation_id,occurred_at desc,id desc) where event in('RETRYABLE_FAILURE','TERMINAL_FAILURE','UNCERTAIN');
-- Existing case histories remain unchanged. Refuse unexplained historical duplicates rather than rewrite them.
do $$begin
 if exists(select 1 from admin_private.support_cases where category='investigation' and status not in('RESOLVED','CLOSED') group by resource_id having count(*)>1) then raise exception 'Review existing active investigation duplicates before installing this migration';end if;
end$$;
create unique index investigation_one_active_source on admin_private.support_cases(resource_id) where category='investigation' and status not in('RESOLVED','CLOSED');
commit;
