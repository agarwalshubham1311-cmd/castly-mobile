# Purpose-scoped investigation sources

The existing manual reported-allegation workspace and original case/reviewer/evidence decisions are preserved. New source review uses Spring business APIs and original source RLS; it does not copy source bodies into a new investigation database or introduce a parallel backend. No provider, hosted database, production worker or notification is activated.

## Flags and routes

`CASTLY_ADMIN_INVESTIGATION_SOURCES_ENABLED=false` by default, in addition to the existing admin and operations flags. `me.modules.investigation_sources` advertises only local availability, never authorization. All source requests require an active M7.1 administrator session, `trust.investigate` and recent MFA; the original per-actor rate limits remain unchanged.

GET only:

- `/api/v1/admin/operations/investigations/sources/{kind}?after=...&limit=25`
- `/api/v1/admin/operations/investigations/sources/{kind}/{reference}`
- `/api/v1/admin/operations/investigations/sources/{kind}/{reference}/related`

The Next BFF permits only these exact read shapes and the six fixed adapter names. POST/PATCH/DELETE, arbitrary adapter/table names, replay, refunds and grant overrides are rejected. Denial references are nonnegative bigint strings; other references/cursors are canonical UUIDs. Limit is 1–50. Verification/billing/enforcement source adapters also retain their original feature flags.

| Adapter | Extra permission / roster | Reliable source | Classification and limits |
|---|---|---|---|
| access-denials | audit.read | Original immutable administrator denial records | VERIFIED_OBSERVATION of a recorded rejection; not proof of intrusion. No actor IDs, IP fingerprints, agent details, before/after states, reason/body or credentials are copied. |
| booking-misconduct | bookings.read | Existing SAFETY_CONCERN cancellation metadata | ALLEGATION, not established misconduct. No private project addresses, explanation text or requirements. Unknown reporter identity remains unknown. |
| verification-inconsistencies | users.read and original verification reviewer roster | Current profile digest differs from unexpired reviewed badge snapshot | VERIFIED_OBSERVATION of a current fact difference; no fraud conclusion, private image or identity document. Historical occurrence time is explicitly UNAVAILABLE. Expiry, withdrawal and roster revocation are rechecked. |
| billing-anomalies | finance.read | Restricted processing ledger and immutable failure events | VERIFIED_OBSERVATION of failed/uncertain processing or elapsed lease. Later success does not erase recorded failure history. A successful current state with a prior failure is labelled PRIOR_PROCESSING_FAILURE_RECORDED. No purchase tokens, hashes, receipts, monetary loss or refund inference. |
| account-compromise | accounts.read | Approved M7.2 decisions explicitly citing ACCOUNT_COMPROMISE | ADMINISTRATIVE_FINDING; an owner self-report or independently confirmed compromise is not inferred. No existing owner self-report source is installed. |
| restriction-history | accounts.read | Original immutable M7.2 decisions | ADMINISTRATIVE_FINDING. Current effective capabilities and appeals remain authoritative elsewhere; no new enforcement action is added. |

Canonical source references are returned for navigation. No additional subject/correlation IDs are returned. The verification canonical reference itself is the already-authorized talent/profile UUID; it is not represented as an anonymous metric. Administrative source correlation is purpose-scoped operational review, not subject-level behavioral analytics.

## Bounds, correlation and chronology

Each adapter reads at most 1,001 authorized indexed candidates and returns at most 50 visible observations. Sparse eligibility filters can produce an empty page with a continuation cursor. Cursor position advances over scanned candidates without dropping an eligible unreturned row. It is a current-source view, not a stable historical snapshot or a population count. A transaction-local two-second statement timeout limits each query.

A detail read may return at most 25 existing source-linked cases, independently filtered by their original case RLS. No notes, participant messages, evidence, private Storage capabilities or source statements are returned. Original operational and finance pages retain their own permissions and decisions.

Exact recorded subject/participant relationships support bounded correlation. Each enabled, independently authorized adapter contributes at most five observations from at most 1,001 indexed subject candidates. Denied/disabled source groups are omitted without revealing their counts. Unknown correlation subjects return UNAVAILABLE, never guessed identities. Adapter reads can observe different committed instants; temporal proximity is not causation.

Detail timelines use at most 50 original booking transition, billing processing or enforcement event records. Verification mismatch times are not reconstructed. A separate merged bounded source timeline orders actual recorded times and keeps unknown times separate. The same enforcement decision appearing in compromise and restriction adapters is one canonical event with source aliases, not two incidents. No opaque scoring or automated punishment exists.

## Migration review

Forward migration `20261203100000_investigation_source_boundaries.sql` follows `20261202150000_enforcement_operational_inventory.sql`. Ten source/correlation indexes and one partial unique index are added. No grants, policies, trigger modes, historical rows, rosters or historical migrations are rewritten.

The unique index permits one active reported-allegation investigation per reliable report reference. Same-key retries reuse the original record; concurrent different-key attempts cannot create duplicates. Resolved/closed history remains intact; reopening conflicts if another active investigation exists. The migration refuses unexplained existing active duplicates and requires owner review rather than silently deleting or merging case history. This is a reviewed migration proposal, not authorization to apply hosted SQL.

## Validation scope

Eight initial targeted source/feature-gate/timeline tests passed. Follow-up targeted suite of nine tests passed, adding actual concurrent duplicate creation, idempotent retry, scope denial, immutable-history rollback, later-success failure-history retention and roster revocation. Fresh/reconciled full suites each passed 301 tests at the earlier source snapshot; the final duplicate/history snapshot must receive its subsequent completed full-suite results before final acceptance.

Current SQL security source-boundary run: 470 PASS notices; SQL reconciliation: 1,094 assertions/catalog gates, all on disposable PostgreSQL. Fresh SQL tests explicitly revoke auth schema USAGE inside the rolled-back source fixture because historical replay includes the old grant proposal; reconciled/Java fixtures already reproduce the hosted restriction. Neither the migration nor application grants auth access.

The admin helper/security suite has 20 passing tests at the source checkpoint, with 100% helper lines / 97.5% helper branches (not full UI coverage). Source-detail browser testing uses the already-provisioned synthetic SUPER_ADMIN fixture actor 39 so its additional private reads do not consume another scenario's privileged-operation quota. No quota or counter reset is introduced. Record actual completed seven-scenario browser and full-suite results in the persistent execution checklist.

These adapters do not by themselves complete M7.3/M7.4. Retention/archival, broader analytics/lifecycle metrics, dedicated reports, projection recovery, final mixed benchmarks and final acceptance artifacts remain separately tracked.
