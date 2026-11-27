# M7.3 / M7.4 review matrix

This is a substantial **partial local implementation checkpoint**. Do not label the entire Phase7 complete. No push, merge, deploy, hosted migration or Phase8 implementation is authorized.

## M7.3

| Requirement | Implemented | Partial / unavailable / remaining |
| --- | --- | --- |
| Central operations | Permission-filtered source-state workload counters, drill-down directories and safe health view; bounded upcoming accepted-booking and unassigned support previews | Numeric upcoming/overdue/unassigned specialized counters and alert rules incomplete |
| Booking oversight | Exact reference/participant search, status/category/creation/scheduled filters, indexed UUID keysets, detail, observed timeline, participant links, related confidential support cases and RLS-filtered booking-linked dispute metadata | Source has no cancellation reason contract; historical transition times/category snapshots and explicit restriction/dispute/escalation indicators incomplete |
| Dispute operations | Keyset directory, minimized metadata, roster/recent-MFA private context, participant statements, existing decisions/appeals, version-by-expected-status lock, private evidence service adapter | Assignment is operational coordination, not extra reviewer authority; richer dispute priority/overdue/independent assignment views incomplete |
| Moderation | Existing report categories/status/source references, roster-protected statement, original decisions/idempotency, confidential cases and account-enforcement navigation | Private target snapshots withheld; full approved evidence inspection and grouping/severity taxonomy incomplete |
| Support | Existing source-reference validation, actor-bound request keys, priorities, active assignment, versioned explicit state matrix, reopening, immutable history, confidential notes and audit | SLA unconfigured; no invented deadlines; participant-visible replies await approved delivery/consent contract |
| Subscriptions | Provider order states, plans/product reference, expiry/renewal/acknowledgment facts, grant sources and observed lifecycle, no tokens or amounts | Durable verification-failure/reconciliation/duplicate-attempt history absent in sources; year-one/complimentary labels not inferred from generic promotion |
| Investigations | Manual existing-report workspace, unverified allegation labeling, assigned investigator, confidential notes, related source and resolution/escalation states | Additional trusted-source adapters for access denials/billing/misconduct are incomplete; no scores or automated punishments |
| Operational health | Restricted DB/API probe, derived queue-state/retry/dead/uncertain counters, safe process-lifetime Micrometer summaries | Oldest pending age, cross-replica SLOs and durable scheduler/reconciliation failure ledgers unavailable |
| Security | Inherited JWT/session/MFA/RBAC/RLS/enforcement and existing trust state machines; immutable notes/events/audit; negative/positive/concurrency tests | External/staging review and Phase6 worker gate remain separate |

## M7.4

| Requirement | Implemented | Partial / unavailable / remaining |
| --- | --- | --- |
| Reporting architecture | Trigger-maintained current creation-cohort daily counters, safe live totals, no interactive source scans/owner worker, source deletion and late state reclassification, bounded dates/cells | No historical state snapshots fabricated; source-to-counter recovery/load exercise incomplete |
| Executive/growth | Separate executive/growth views, account role, published talent and verification-state cells, UTC presets/custom/previous periods, weekly/monthly entity-cohort grouping | Overall lifetime headline KPIs (role/publication inventory cards now exist), activation funnel and mature retention cohorts incomplete |
| Marketplace | Booking current-state creation cohorts and talent supply, time-series/distribution bars with table alternatives | Full outcome/cohort funnels, category/region dimensions, response/acceptance timings, repeat-client/talent frequency and supply-demand indicators incomplete |
| Finance | Separate finance permission, provider order/grant source facts and explicit unavailable monetary metrics; no FX/fee assumptions | Reliable paid/complimentary/settlement amount semantics absent; no invented revenue/churn/ARPPU/MRR/ARR |
| Engagement | Existing consented source events, distinct qualifying daily pseudonyms, exclusion of workers/refresh/delivery/activation, repeated-event deduplication and consent-deletion propagation, minimum cell 5 | WAU/MAU/returning/retention cohorts and recommendation/opt-out breakdowns need bounded privacy-preserving materialization; never sum DAU into WAU/MAU |
| Trust/operations | Verification/report/dispute/restriction/appeal/case current-cohort status reporting and source freshness | Processing/resolution-time and SLA compliance metrics require approved targets and durable timestamp contracts |
| Reports | Explicit read+export permission intersection, recent MFA, bounded suppressed CSV for seven report families, injection defenses, safe filenames, no stored download URLs, immutable actor-scoped export history | Fine-grained individual report templates and richer cohort schemas incomplete |
| UI and validation | Existing design system, responsive directories/details/analytics/reports, explicit denied/error/empty/unavailable states, confirmation dialogs, tables alongside charts; local regression/artifact review | See validation manifest for actual results; no production capacity/native-device claim |

## Why unavailable differs from missing

Financial amounts, contractual SLAs, participant-visible support delivery and old unrecorded lifecycle facts must not be invented. Those are source/policy prerequisites. Other entries marked incomplete are implementation work, not owner policy decisions. They must be completed and tested before claiming the full M7.3/M7.4 definition of done.

## Remaining execution plan

1. Review this local checkpoint and its security findings without enabling flags or publishing.
2. Finish specialized operational alerts/age counters and roster-preserving case/evidence adapters, adding source contracts only with approved privacy/policy semantics.
3. Finish indexed dimension/correct-cohort projections and privacy-preserving WAU/MAU/retention, with rollback/late event/recovery/reconciliation tests.
4. Add full drill-down KPIs, funnels, cohort tables and report templates against those APIs; retain unavailable financial metrics until verified currency/amount facts exist.
5. Expand synthetic dataset diversity, simultaneous API reads/writes, role changes, consent deletion, source-to-counter reconciliation, export load, pool/lock/memory telemetry and recovery. Resolve inherited dependency advisories in a compatible separately reviewed update.
6. Repeat the full validation and combined local review checkpoint. No routine publication/deployment is implied.

## Phase8 recommendation (plan only)

After Phase7 acceptance: staged performance/capacity and privacy threat review; cross-replica quotas and observability; dependency/container/secret/SCA/DAST review; migration/backfill/recovery rehearsals with approved inventories; failure injection, backup/restore and disaster recovery; actual HTTPS/Supabase MFA and native device tests; provider/worker readiness gates separately reviewed. Set measured SLOs and capacity objectives before any production rollout. No Phase8 code or infrastructure was created here.
