# M7.3 / M7.4 implementation baseline

27 November 2026. Base: `3eaca85c8eaed1deba39b6bba5f29ef73c4f0373`, the merged PR17 head on `feat/milestone5-booking-messaging-notifications`. Branch: `feat/m7.3-m7.4-marketplace-operations-analytics`; worktree `/workspace/castly-m7-3-4`. All remote heads explicitly fetched. All 15 worktrees clean at inspection; none changed by preparation.

Verified ancestry: Phase6 concurrency `f771800`, worker security `268ca57`, M7.1 cookie/security `dbf5ab2`, M7.2 enforcement `2f90e15`. No new remote or hosted action is authorized.

| Area | Existing reusable implementation | Gap / decision |
| --- | --- | --- |
| Security | AdminService transaction-local JWT/session/version/AAL2/TOTP binding; recent MFA; RBAC; immutable audit; quotas; SQL RLS; BFF CSRF/host cookies | All new routes must enter this boundary; purpose-limited projections rather than widened source policies |
| Bookings | Participant lifecycle, dual completion, blocking/enforcement, M7.2 minimized booking projection | Indexed global directory, lifecycle projection and oversight UI; no admin lifecycle override |
| Trust | Dispute and moderation state machines, scoped reviewer roster, evidence policies and private storage | Admin queues, assignment and investigation context; sensitive evidence must reuse existing checks |
| Support | Account appeals/restrictions already exist | Operational case state machine, confidential notes, assignment history; no separate enforcement |
| Billing | Verified provider order/grant/event records | Minimized operations view; no token/order secret exposure, no mutation/refunds |
| Monitoring | Actuator, Micrometer, restricted engagement worker | Privileged safe health view; unsupported metrics must be unavailable |
| Analytics | Consented Phase6 daily pseudonymous events with minimum-cell protection | Bounded operational daily aggregates, explicit metric definitions; no historical activity invented |
| Financial analytics | Entitlements and provider status; no verified monetary ledger | Revenue, fees, settlements, MRR and ARR unavailable until verified currency/amount facts exist |
| Reports | Admin audit primitives | Minimized aggregate CSV, separate export permission, recent MFA, bounded periods/rows, audit and injection protection |
| Frontend | Secure Next BFF, design tokens, accessible tables/dialogs and responsive shell | Extend existing components/navigation; keep business logic in Spring |

## Policy boundaries

SLA targets are unconfigured by default; no assumed contractual deadlines. Cases may coordinate existing authorized workflows but never grant account, booking or financial authority. No new punitive outcomes or account policies. Existing dispute resolution/appeal rules and reviewer rosters remain authoritative. No permission implies document access. Unsupported operational signals and financial/activity metrics are marked unavailable rather than zero. Approval required for actual SLA targets and any new participant-visible support communication contract. Independently implementable work continues.

## Validation plan

Separate logical commits for operational contracts/APIs/UI, analytics/reporting, and combined regression artifacts. Fresh/reconciled Java21, SQL/reconciliation, admin type/lint/format/coverage/build, real BFF browser tests, mobile type/lint/unit/component/connected checks; synthetic local performance with EXPLAIN, screenshots and review ZIP. No historical migrations changed, no production flags enabled, no publishing, no Phase8 implementation. Report incomplete requirements explicitly.
