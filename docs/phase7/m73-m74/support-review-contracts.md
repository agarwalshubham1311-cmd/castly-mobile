# Support, privacy and source-review contracts

Local implementation contract, 30 November 2026. These additions do not complete every M7.3/M7.4 requirement. All administrative, support and execution activation flags remain false by default. No hosted migration or deployment is authorized by this document.

## Authentication and transaction boundary

Existing Spring signature/issuer/audience/expiry verification, AAL2/TOTP session binding, principal version and account capability enforcement remain authoritative. JWT subject and claim settings are transaction-local through `ActorDatabase`; SQL uses `private.request_user_id()`. No new auth-schema access, authenticated-role membership, service-role credential, administrator database connection, SECURITY DEFINER or BYPASSRLS is introduced.

Next's fixed BFF routes preserve host-cookie handling, origin/CSRF validation, bounded inputs and responses. Mobile calls use `expectedSubject` to abort an account-switched request before HTTP. Private support component state is keyed by current account; private admin review state is keyed by principal and version.

## Endpoints and permissions

All paths below begin `/api/v1`.

| Contract | Authorization and limits |
| --- | --- |
| GET `/support/configuration` | Authenticated JWT; `{enabled}` only; disabled module reveals no case data. |
| GET `/support/cases` | Owner only; UUID keyset, default25/max50; unrelated/investigative cases invisible; unread flag contains no sender identity. |
| GET `/support/cases/{id}` | Owner only; status/creation/update; no confidential notes, investigator references or staff IDs. |
| GET `/support/cases/{id}/messages` | Owner, assigned or explicitly authorized active support staff; descending `(created_at,id)` cursor, max50. Mobile owner must still satisfy owner check. |
| POST `/support/cases/{id}/messages` | Owner only, open case; body1–4000; UUID retry key; same key/body replays, different intent conflicts; quota30/min. Sender derived in SQL, never accepted from payload. |
| POST `/support/cases/{id}/read` | Owner; scoped read cursor and own recipient alerts only. |
| GET/POST `/support/cases/{id}/privacy` | Owner; fixed ACCESS_REVIEW/REDACT_CASE_CONTENT; actor-bound UUID retry intent; request quota5/min. Responses exclude confidential review reasons and hold contents. |
| GET `/admin/operations/cases/{id}/sla` | Active bound admin session, support.read, visible non-investigation case; internal clock/assignment metadata, not conversation authority. |
| GET/POST `/admin/operations/cases/{id}/messages` | Existing support permission plus actual assigned/explicit staff participation; recent MFA for writes. A manager is not automatically a recipient. |
| POST `/admin/operations/cases/{id}/owner` | support.manage + recent MFA; validated source participant; cannot transfer existing owner conversation history. Investigations stay confidential. |
| POST `/admin/operations/cases/{id}/staff` | support.manage + recent MFA, source case lock, active target permission and bounded20 explicit grants; immutable request ledger prevents old grant retries undoing a later revocation. Does not grant a trust reviewer roster. |
| GET/POST `/admin/operations/support-policy` | privacy.read / privacy.manage; writes require recent MFA and current version; append-only policy versions; targets positive, first≤resolution, bounded retention settings. No cleanup activation. |
| GET `/admin/operations/privacy/cases/{id}` | privacy.read + recent MFA and source case visibility; confidential investigation still requires trust.investigate. |
| POST `/admin/operations/privacy/cases/{id}/holds` | privacy.manage + recent MFA; immutable actor/request-key intent. |
| POST `/admin/operations/privacy/holds/{id}/release` | Different authorized privacy officer, recent MFA; creator cannot release own hold. |
| POST `/admin/operations/privacy/requests/{id}/decision` | Independent privacy reviewer, recent MFA, fixed kind-compatible codes; no direct source/evidence deletion. |
| GET `/admin/operations/privacy/runs`, `/dry-run` | privacy.read + recent MFA; max50 metadata rows/cases; dry run never erases or executes a worker. |
| GET `/admin/operations/review/queue/{report\|dispute}` | Source admin permission plus original moderation/disputes roster; max50 ranked keyset rows. Unknown kind rejected. Source allegations remain allegations. |
| GET/PATCH `/admin/operations/review/queue/{kind}/{id}` | Original permission/roster; PATCH additionally recent MFA, expected version, active independent eligible assignee and a reason in the matching authorized confidential case. No source decision, account or financial mutation. |
| POST `/admin/operations/review/report/{id}/target-evidence` | reports.review, original moderation roster, recent MFA, independent reviewer and active source report. Only original `body`, `created_at`, `rating`, `label` snapshot fields; max4×4000 characters. Audited. No unrelated messages, arbitrary JSON or Storage paths. |
| POST `/bookings/{id}/cancel` | Existing participant and lifecycle checks; optional code/catalog and explanation≤500. Omitted code becomes NOT_SPECIFIED. Retry cannot replace an existing cancellation reason. |
| GET `/bookings/{id}/lifecycle` | Existing booking participant check and RLS; actual prospective times, private cancellation metadata; missing historical outcome times remain null. |

The operational overview obtains numeric totals from source-maintained cells and displays bounded previews separately. Unauthorized metric scopes return no count, rather than a misleading zero. Review queue mutations use source row/version protection and nonblocking assignee authority locks; conflicts roll back the confidential reason as well as the coordination change.

## Approved local policy implementation

| Approved policy | Implementation / boundary |
| --- | --- |
| P0 1h/24h; P1 4h/48h; P2 24h/72h; P3 48h/7d | Versioned UTC calendar-second targets, explicit IST rendering. Existing URGENT/HIGH/NORMAL/LOW map to P0/P1/P2/P3. |
| Actual human first response | First participant-visible staff reply, not case assignment, internal note, registration, authentication or worker output. |
| WAITING_FOR_USER | Requires a real information request; resolution pauses, first response does not. Owner reply or leaving waiting resumes. |
| Reopening | Original start, first response, accumulated pauses and recorded breaches retained. Reopening includes intervening elapsed calendar time; cannot hide a prior breach by lowering priority. |
| Critical monitoring | Active P0 remains counted when paused. Breach never automatically closes a case or changes another business object. |
| Routine/investigation bodies180/365d | Separately stored bodies; eligible only after closure, with current policy, hold, appeal and source retention checks. Independent approved erasure can accelerate body removal without bypassing those barriers. |
| Legal holds | Immutable creation and independently authorized release; shared per-case/source-obligation locks serialize with cleanup. |
| Bounded execution | Dedicated castly_retention_worker; no bodies SELECT, no booking/payment mutation, no admin audit DELETE. At most100 cases/500 bodies per command; checkpoint, dry run, stable retries and atomic command/audit/progress. |
| Temporary evidence/export files | No additional evidence copies or server-stored exports are created. Original evidence consent/Storage/retention mechanisms remain untouched. Immediate downloaded copies cannot be remotely expired. |
| Administrative metadata and anonymized aggregates | Approved3y/24mo policy values exist. New041000 implements verified safe archival and fixed nonpersonal24month retirement;041100 provides restricted recovery. Audit source retirement remains BLOCKED under the explicit safe-archival exception. Linked personal/financial projections are excluded. See final-module-contracts-2026-12-04.md. Financial statutory duration remains unspecified. |
| Cancellation text | Local synthetic data only until release review; private operational source field, excluded from aggregate analytics/standard CSV. No invented historical reasons or automatic penalties/refunds. |
| Manual severity | LOW/MEDIUM/HIGH/CRITICAL with documented source-case reason; null means unassessed. No fraud score, fingerprinting or automated punishment. |

## Financial calculations and source availability

The pure calculator accepts bounded, deduplicated verified-fact contracts and separates ISO currencies. Synthetic provenance cannot mix with provider provenance. Missing amounts/lifecycle facts return UNAVAILABLE, not zero. Actual financial adapter facts are not installed; the finance UI states that limitation.

- Gross verified sales: verified pretax sales for the supplied source cohort, before refunds.
- Verified refunds: verified pretax refunds attributable to that cohort.
- Net sales: gross verified pretax sales minus verified pretax refunds. Provider fees, tax and settlement are separate verified facts.
- MRR: active verified recurring pretax monthly price, or annual price divided by12. A verified recurring contract is counted once.
- ARR: unrounded normalized recurring value×12, rounded at presentation currency precision.
- Monthly recurring ARPPU: normalized MRR divided by distinct active verified recurring payer accounts; no positive reliable denominator means UNAVAILABLE.
- Fee and settlement amounts are never inferred. Settlement may be signed. HALF_EVEN presentation rounding; no exchange-rate assumptions.

Active access, Google purchase state, generic promotion grants and booking value are not proof of paid revenue. Membership classifications/campaign provenance and fuller actual source contracts still need implementation; unsupported real amounts remain unavailable.

## Projection/read bounds

`booking_days` stores accepted booking counts by UTC scheduled date and sixteen shards. A seven-day overview reads at most112 aggregate cells. Case time-prefix cells cover eight fixed permission scopes, sixteen shards and at most37 prefix levels. Updates merge old/new paths and acquire shared cells in stable scope/node order; zeros stay nonnegative. Clock deadlines round upward to a whole UTC second, so a newly overdue numeric total may lag its exact case clock by less than one second. Sticky breaches remain overdue until resolution. Legacy cases whose pause/response history was not recorded have unavailable SLA performance and separate unknown-history counts; no historical breach is invented. Counts represent current active source states evaluated as of observation, not reconstructed historical inventory.

Deadline previews union at most25 indexed candidates per first-response/resolution/sticky-breach branch, deduplicate and return at most25. Source identities in the counter maintenance table are unavailable even to ordinary admin SQL reads. Initial migration backfill is an offline reviewed migration operation, never an interactive request. General bounded projection repair/rebuild and final mixed-source lock/write-amplification evidence remain required.
