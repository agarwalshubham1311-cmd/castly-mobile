# Final local module contracts — 4 December 2026

Status: implemented; consolidated regression is in progress. This document is not deployment approval.

## API and permissions

Existing Spring `/api/v1/admin/analytics/{trust,operations}` responses append `lifecycle_timing` only when `CASTLY_ADMIN_LIFECYCLE_ANALYTICS_ENABLED` is true. Existing `analytics.read`, admin session, MFA and source aggregate RLS remain mandatory. `/analytics/finance` appends `subscription_lifecycle` only when `CASTLY_ADMIN_SUBSCRIPTION_ANALYTICS_ENABLED` is true; independent `finance.read` is required. Both flags default false.

Fixed GET `/api/v1/admin/operations/recovery-status` requires `operations.read`. Fixed GET `/api/v1/admin/operations/archive-status` requires `privacy.read`. Both also require the existing operations feature gate and validated administrative session. The BFF accepts only these exact read paths. There are no administrative maintenance mutation endpoints, arbitrary family/SQL execution routes or scheduled maintenance workers.

Twelve dedicated report templates retain their source-read/export permission intersection, recent MFA for export, bounded 366-day/1,000-row/JSON240KB/CSV220KB budgets, formula neutralization, safe filenames and immutable actor-scoped export audit. Operational timing columns reuse the canonical timing calculator; subscription supplementary rows have explicit record types. A classification filter never emits unfiltered global lifecycle metrics. Operational-health exports disclose archive status only with independent privacy permission. Downloaded copies cannot be remotely expired.

## Metric semantics

Lifecycle: verification uses the current actual submission revision and matching recorded decision. Moderation uses an actual recorded action. Disputes distinguish first and final recorded resolution. Support/investigation use original versioned case clocks and genuine information-request pauses; financial-domain support cases remain excluded. Appeal timing counts separately labelled review cycles, preserving previous completed cycles on reopening; withdrawal is distinct from adjudication. Overdue appeal trends start at the actual prospective capture boundary and use completed UTC days. Unknown historical endpoint times remain unknown, never zero/current time. Means divide summed actual seconds by matching actual samples. Counts, samples, complementary cells and SLA outcomes receive minimum-cell protection; assessment and duration samples are distinct.

Subscription: observations distinguish prospective canonical verified provider periods from historical processing markers. Provider order/expiry deduplication is independent of SQL session timezone. Cancellation requires an actual recorded cancelled state; auto-renew=false alone is not cancellation. Owner intervals union overlapping access, preserve observed gaps and start at actual installation/observation. Completed-day expiration cohorts and prospective D30 access-entry retention are not paid churn. Baseline accounts are excluded from prospective entry retention. Membership inventories may overlap and must not be summed. Source-linked pseudonymous lifecycle records are financial/operational data, not anonymous aggregates.

Actual MRR, ARR, ARPPU, gross sales, refunds, net sales, tax, fees and settlement remain UNAVAILABLE where independently verified amount/currency/lifecycle facts are absent. Synthetic verified-fact formula tests do not create actual revenue data. Paid subscriber/conversion/churn/retention metrics likewise remain unavailable without verified consideration and appropriate relationships. Unknown money is never zero; currencies remain separate.

## Recovery and privacy

`castly_projection_worker` is created NOLOGIN, without memberships, object ownership, auth schema access, business-table writes, superuser or BYPASSRLS. Explicit operator code uses this dedicated identity and rechecks privilege safety. There is no automatic activation. Supported fixed contribution definitions: operational entity cells/totals, qualifying daily activity, distinct window cells, registration cohorts, effective inventory cells and lifecycle timing cells. Recovery reads retained canonical contributions, not unknown original history. The separate one-account inventory refresh uses existing safe source helpers; its dry run is scope-only, not a drift certification.

START/STEP/PUBLISH/RESTART/FAIL commands use bounded keyset staging, maximum500 source rows per step, immutable request keys/history and sixteen sharded generation fences. Publication is transactional. Source changes reject stale staging as SOURCE_CHANGED. Source deletion/consent withdrawal invalidates staged data; restart rereads current eligible facts and cannot resurrect it. A failed publication rolls back target changes/checkpoints. Recovery execution must not run on interactive requests. Definitions and safe run telemetry are visible read-only.

## Retention and audit integrity

`castly_archive_worker` is a separate default-NOLOGIN identity. Explicit worker calls additionally require reviewed execution and an approved local policy version. Default environment flags are false; no scheduler exists. Fixed retention registry permits24-month retirement only of nonpersonal scheduler-failure count cells, with explicit date-range legal holds and value-free retirement keys. Linked account/activity/inventory/lifecycle and subscription projections are not anonymous and are excluded. Financial business records are excluded. Existing support content-retention policy, consent controls and case holds are preserved.

Archival preserves original immutable audit source rows. Bounded manifests contain canonical row hashes; chained checkpoints advance only after verified encrypted artifact proof. AES256-GCM envelopes bind the run UUID as authenticated data, publish without replacing existing artifacts and reject oversized, missing or tampered envelopes. Repeated commands cannot change intent; one pending manifest prevents overlapping publication. Safe status records unresolved artifacts without exposing storage locations/keys/manifests. Filesystem encryption is a local reference store, not certification of external durability or Windows ACLs. Production key custody, private storage permissions, backup/restore and legal approval require release review.

**Audit-source retirement remains BLOCKED.** The original append-only UPDATE/DELETE guard remains intact. The owner explicitly permits safe independent archival with this remaining blocker reported. No three-year source deletion is implemented or claimed.

## Concrete privilege hardening and deployment compatibility

PostgreSQL normally grants TEMPORARY on the database to PUBLIC. A per-role REVOKE cannot override PUBLIC. Temporary tables/functions/triggers can undermine an authorization design that relies on trigger depth. Forward migration041000 revokes database TEMPORARY from PUBLIC and removes direct CREATE/TEMP from the archive role. Both maintenance modules fail closed on effective unsafe privileges. Negative tests cover temporary-trigger spoof prerequisites for the API/worker roles and privilege drift.

This is a database-wide privilege compatibility change, not merely a new-schema grant. Before any hosted adoption, the database owner must inventory legitimate TEMP users, approve explicit narrow grants only to trusted identities where necessary, and rehearse the exact migration on a representative disposable database. Never grant TEMP back to an untrusted API/maintenance identity. No hosted SQL has been run. Existing historical migrations remain byte-identical.

## Forward order

After existing03130000:03140000 operational lifecycle timing →04090000 subscription lifecycle →04100000 archive/retention (including TEMP hardening) →04110000 projection recovery. Use complete filename/hash inventory in the final review package. No unrestricted `supabase db push`, old notification proposals or unrelated pending migrations are authorized.
