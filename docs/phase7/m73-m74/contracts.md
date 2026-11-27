# Marketplace operations and analytics contracts

All routes are under `/api/v1/admin`. All enter the inherited Spring `AdminService.authorized` transaction: verified Supabase JWT, AAL2/TOTP, Auth session binding, unrevoked version-bound admin session, permission and bounded actor quotas. Next is a same-origin cookie BFF, never a database or business backend. Bodies are bounded to 16 KiB. Reads have no-store responses. New modules default off.

| Route | Permission | Additional guards |
| --- | --- | --- |
| GET operations/directory/{booking,dispute,report,subscription,grant} | bookings.read / bookings.manage / reports.review / subscriptions.read | UUID keyset, 1–50 records, bound exact filters; no source mutation |
| GET operations/directory/{kind}/{id} | same | Minimized facts, observed timeline, authorized related cases and booking-linked dispute metadata under separate dispute RLS; no tokens, agreed amounts or messages |
| GET operations/workload | operations.read | First 25 upcoming accepted bookings in seven UTC days and first 25 active unassigned support cases; separate bookings.read/support.read checks and existing RLS; no total-count claim |
| GET operations/summary, operations/health | operations.read | RLS permission-filtered live counters; health exposes only safe DB, queue-state and process-lifetime Micrometer facts; absent telemetry UNAVAILABLE |
| GET operations/cases, operations/cases/{id} | support.read | Investigation cases separately protected by trust.investigate |
| POST operations/cases | support.manage + source permission | Recent MFA; existing reviewable reference; actor-bound request UUID retained across browser retries; immutable original priority protects replay after edits; conflicting reuse 409 |
| PATCH operations/cases/{id} | support.manage | Recent MFA; expected version; active assignee locked against concurrent authority changes; conflict 409 |
| POST operations/cases/{id}/notes | support.manage | Recent MFA; immutable confidential note; idempotent UUID; append audit without content |
| GET/POST/PATCH operations/investigations[/{id}] and POST /{id}/notes | trust.investigate | Existing report reference; allegations explicitly not verified fraud; same case state machine; no automatic penalties |
| GET operations/review/dispute/{id} | bookings.manage | Recent MFA + existing disputes reviewer roster + original source RLS |
| POST operations/review/dispute/{id}/decision | bookings.manage | Recent MFA; expected source status, row lock; original DisputeService and independent appeals rules |
| POST operations/review/dispute/{id}/evidence/{evidenceId}/preview | bookings.manage | Recent MFA + roster + original consent/retention/private Storage checks; signed URL at most 60s; audit |
| GET operations/review/report/{id} | reports.review | Recent MFA + moderation roster; no private target snapshot returned |
| POST operations/review/report/{id}/decision | moderation.action | Recent MFA + roster + original SafetyService outcomes; identical decisions idempotent, conflicting outcomes rejected |
| GET analytics/{executive,growth,marketplace,engagement,trust,operations} | analytics.read | UTC range at most 366 inclusive days; current and preceding equal-length range; maximum 1,000 cells per period and 240,000 serialized bytes combined; suppression <5 |
| GET analytics/finance | finance.read | Same limits; counts of provider/grant facts, never revenue inferred from access |
| POST analytics/{report}/export | reports.export AND report's read permission | Analytics + exports flags, recent MFA; same cells/suppression, at most 1,000 rows; CSV escaping and formula neutralization, immutable audit |
| GET analytics/exports/history | reports.export | Own last 50 metadata records; no stored file or download URL |

## RBAC additions

Existing permissions remain intact. New grants: operations.read to SUPER_ADMIN/OPERATIONS_ADMIN; support.read/manage to SUPER_ADMIN/OPERATIONS_ADMIN/SUPPORT_AGENT; trust.investigate to SUPER_ADMIN/MODERATOR; reports.export to SUPER_ADMIN/ANALYST/FINANCE_ADMIN. Existing source permissions still apply. Granting export never grants finance.read, private evidence or support notes. Existing six-role management, super-admin bootstrap, dual approvals and principal version invalidation are unchanged.

## Case transitions

Same-state assignment/priority updates allowed with a fresh version. OPEN → ASSIGNED or ESCALATED. ASSIGNED → IN_PROGRESS or ESCALATED. IN_PROGRESS → WAITING_FOR_USER, ESCALATED or RESOLVED. WAITING_FOR_USER → IN_PROGRESS or ESCALATED. ESCALATED → IN_PROGRESS or RESOLVED. RESOLVED → CLOSED or IN_PROGRESS. CLOSED → IN_PROGRESS. Non-OPEN/non-ESCALATED states require an assignee. All assignees require active support authority, or investigation authority for investigation cases. Reopening is operational coordination, not a dispute/account appeal override.

Assignments lock the assignee authorization using a nonblocking advisory lock shared with M7.1 role changes; concurrent authority mutation fails closed with 409, avoiding cross-admin lock cycles. Updates compare the version in SQL and increment atomically; all case events and audit writes share the transaction. Case notes, assignment events and export history have no application UPDATE/DELETE grants. Cases cannot mutate their original related reference.

SLA targets are unconfigured, due_at cannot be set through the API, and no automatic deadlines or penalties are introduced. User-visible support replies are not sent: no approved support-delivery/consent contract exists. Existing moderated/dispute resolution reasons retain their original participant visibility. No account enforcement, booking outcome, payment, refund or entitlement override is introduced.

## Architecture

```mermaid
flowchart LR
  Browser -->|Host cookie and CSRF| BFF[Next App Router BFF]
  BFF -->|JWT and version-bound session| Spring[Spring AdminService]
  Spring -->|transaction-local actor and MFA| DB[(Restricted castly_api + PostgreSQL RLS)]
  DB --> Ops[Purpose-limited read models and immutable case history]
  DB --> Counts[Transactional cohort and live counters]
  Counts --> CSV[Suppressed bounded reports]
  Spring --> Trust[Existing roster / consent / Storage services]
```

No new worker, queue, provider, external tracking, database owner credential or infrastructure is introduced. Source triggers maintain counters even with admin modules off; this preserves accuracy but adds write overhead. Counter contention and mixed-workload throughput need further evidence before scale claims. Existing Phase6 workers remain a separate disabled production gate.

## Gap-review continuation

Executive/growth responses add current lifetime account-role and talent-publication inventory from the constant-size ops_totals projection. Each cell below five remains null/suppressed; inventory never follows date-range creation filters, is not active users/verified talent/revenue, and is not silently added to period CSV exports. The existing serialized-response budget still applies. Workload previews are read-only, capped at 25 each and explicitly distinguish missing permission from an empty authorized view. The new index-only migration adds no grant or policy.
