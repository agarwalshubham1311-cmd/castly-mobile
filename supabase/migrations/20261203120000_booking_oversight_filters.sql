-- Read-only oversight query support; no policy, source authorization or account enforcement changes.
begin;
create index booking_cancellation_code_keyset on marketplace_private.cancellation_reasons(code,booking_id);
commit;
