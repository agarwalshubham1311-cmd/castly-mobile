-- Dedicated report identifiers, unchanged immutable metadata audit, and source/read/export intersection.
begin;
create function private.report_read_permission(report_id text) returns text language plpgsql immutable security invoker set search_path=pg_catalog as $$begin
 if report_id in('finance','subscription-performance','verified-financial-metrics') then return 'finance.read';end if;
 if report_id='operational-health' then return 'operations.read';end if;
 if report_id in('marketplace','executive','growth','engagement','trust','operations','user-growth','talent-growth','booking-performance','verification-operations','moderation-operations','dispute-operations','support-operations','restrictions-appeals','engagement-retention') then return 'analytics.read';end if;
 raise invalid_parameter_value using message='Unsupported reviewed report identifier';end$$;
revoke all on function private.report_read_permission(text) from public,anon,authenticated;
grant execute on function private.report_read_permission(text) to castly_api;
alter table admin_private.report_exports drop constraint report_exports_report_check;
alter table admin_private.report_exports add constraint report_exports_report_check check(report in('marketplace','finance','executive','growth','engagement','trust','operations','user-growth','talent-growth','booking-performance','subscription-performance','verified-financial-metrics','verification-operations','moderation-operations','dispute-operations','support-operations','restrictions-appeals','operational-health','engagement-retention'));
alter policy export_append on admin_private.report_exports with check(actor_id=private.request_user_id() and private.admin_mfa_recent() and private.admin_permission('reports.export') and private.admin_permission(private.report_read_permission(report)));
-- An administrator who loses the source-read permission also loses its old export metadata view.
alter policy export_read on admin_private.report_exports using(actor_id=private.request_user_id() and private.admin_permission('reports.export') and private.admin_permission(private.report_read_permission(report)));
create index membership_report_start_cohort on billing_private.membership_provenance(starts_at,grant_id);
commit;
