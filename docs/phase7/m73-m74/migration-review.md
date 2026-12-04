# Forward migration review

Order after the exact merged M7.2 base:

1. `20261127100000_marketplace_operations.sql`: purpose-limited source projections, observed history, support/investigation ledger, column grants, RLS, reference and active-assignee validation, immutable notes/events/audit, and bounded live counters.
2. `20261127110000_operations_analytics.sql`: daily current-state creation-cohort counters and actor-scoped immutable export ledger.
3. `20261127120000_consented_activity_aggregates.sql`: purpose-limited deduplication of existing consented Phase6 events and suppressed daily activity reporting. No worker grant or provider activation.

4. `20261127130000_safe_queue_telemetry.sql`: invoker-maintained queue-state counters in isolated operations_private; new minimal worker permissions can be exercised only through existing source triggers. No admin-schema/recipient access.

5. `20261127140000_operations_drilldown_indexes.sql`: partial upcoming/unassigned indexes, booking-linked dispute JSON-reference index and related-case reference index. Indexes only; no grants, policies, triggers or source changes.

Hashes are generated in the validation manifest. Historical migration files at base `3eaca85` must be byte-identical. No hosted objects or migration ledger were inspected or modified; disposable fresh and synthetic reconciliation schemas are not evidence of hosted equivalence.

## Review requirements before any hosted approval

Confirm every prerequisite Phase3/4/5/6/M7.1/M7.2 object and policy against a sanitized owner-reviewed inventory, including UTC database/session time-zone semantics, private.request_user_id, scoped reviewer rosters, six-role admin/session/RBAC policies and the approved enforcement ledger. Verify the business login uses restricted castly_api with no membership, owner/service_role/BYPASSRLS or auth schema USAGE. Review backup/recovery, index/storage headroom, backfill time, maintenance locking, audit custody, consent and retention. Initial backfills scan source tables once under the migration owner's explicitly approved maintenance operation; they do not run on interactive APIs or workers.

No historical SQL is edited. Source-table RLS/column UPDATE grants, JWT binding, booking transitions, source private storage and reviewer functions remain untouched. The new operational tables expose minimized metadata; public/anon/authenticated have no access. Invoker triggers have fixed schema-qualified references and revoked direct execution. No SECURITY DEFINER, role membership, owner login or new privileged worker shortcut is introduced. Projections cannot be forged directly by castly_api, even with admin permissions. Audit/events/notes/export ledgers are append-only through their permitted contracts.

All new flags remain false: CASTLY_ADMIN_OPERATIONS_ENABLED, CASTLY_ADMIN_ANALYTICS_ENABLED, CASTLY_ADMIN_EXPORTS_ENABLED. Existing admin, enforcement, billing/provider and Phase6 activation defaults are unchanged. No refresh worker is added. Running an owner-reviewed migration does not authorize enabling a feature, sending a notification or changing a provider.

## Exact future deployment sequence — NOT EXECUTED

1. Review the final code, matrix, hashes, local validation, vulnerabilities and remaining incomplete requirements; approve a release checkpoint separately.
2. Inventory hosted prerequisites and take an approved recovery point. Measure the installation backfills in an isolated representative copy first.
3. Apply only the above five reviewed files in order using the existing approved migration-owner procedure. Never use unrestricted `supabase db push`, old notification proposals, bootstrap/test SQL or an application/worker owner credential.
4. Reconcile the exact installed schema/grants/triggers and validate private request identity plus negative API/RLS checks in approved staging.
5. Deploy only after separate approval with all new flags false and workers/providers still disabled. Confirm unchanged booking/conversation/messaging and admin session behavior.
6. Resolve the documented functional, security, privacy and performance blockers before separately authorizing module exposure. No production-readiness or Phase6 worker readiness follows from this local report.

## Final forward modules — 4 December

New local migrations03140000/04090000/04100000/04110000 add operational lifecycle facts, subscription observations/access spans, safe audit preservation/nonpersonal retention and bounded restricted recovery respectively. Final lexical inventory and SHA256 values are in final-migration-hashes-2026-12-04.json. The49historical files present at0e2df07 were byte-identical at resumed review; after committing new migrations their bytes are frozen too.

041000 deliberately revokes databaseTEMPORARY fromPUBLIC to close arbitrary-temp-trigger spoofing of trigger-depth restrictions. This is broader than a schema grant and requires explicit database-owner compatibility inventory/rehearsal before hosted adoption; none has occurred. Restricted roles must not receive effectiveTEMP/CREATE or membership/ownership workarounds. Do not apply this proposal automatically, run unrestricteddbpush or replay unrelated proposals. All new migrations use SECURITYINVOKER and preserve historical audit/RLS/account enforcement. Three-year audit source deletion is not implemented; safe encrypted archival is independent and the blocker is explicit.
