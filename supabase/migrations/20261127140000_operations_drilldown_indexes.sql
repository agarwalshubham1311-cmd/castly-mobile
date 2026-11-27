-- Forward-only M7.3 gap closure. No source grants, policies or historical SQL changed.
begin;
create index ops_upcoming_booking on admin_private.ops_records(scheduled_date,id)
 where kind='booking' and status='accepted';
create index ops_related_dispute on admin_private.ops_records((facts->>'booking_id'),id)
 where kind='dispute';
create index support_active_unassigned on admin_private.support_cases(id)
 where category<>'investigation' and assigned_to is null and status not in('RESOLVED','CLOSED');
create index support_related_reference on admin_private.support_cases(resource_id,id);
commit;
