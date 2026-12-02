# Local implementation progress — 30 November 2026

M7.3 and M7.4 remain in progress. This record is an engineering checkpoint, not the final acceptance report, a release approval, or acceptance of unresolved dependency findings. Work continues on the existing branch and worktree. No hosted SQL, deployment, publication, merge, production feature activation, real notification, or billing transaction has been performed.

## Implemented and exercised in this continuation

- Dedicated case-owner/staff support replies, actor-bound retry keys, tuple-paginated history, read cursors and transactional recipient-only alert metadata. Booking conversation membership is unchanged.
- Versioned internal P0–P3 targets, genuine first-response capture, information-request-gated resolution pause, owner-response resume, persistent breach and reopening semantics. Confidential investigations have no participant-visible first-response obligation.
- Sensitive reply/note bodies separated from immutable metadata. Owner privacy requests, independent review, independently released legal holds, source dispute retention/appeal barriers, bounded dry runs and dedicated restricted content-redaction execution. Worker and legal/privacy activation flags remain false. Atomic failure, restart, duplicate command, partial-batch, case-lock and reopening regressions are covered.
- Optional approved cancellation codes and private bounded explanation; no-reason clients still work. Prospective booking outcome timestamps and request category/public-city snapshots are distinct from unknown historical facts. Cancellation does not authorize charges, refunds or penalties.
- Roster-protected report/dispute coordination queues with indexed ranked keysets, unassessed severity, explicit manual severity/priority reasons in retained confidential cases, independent eligible assignees, authority-change protection, version conflicts and immutable coordination history. Source reviewer removal and role revocation remove assignments without issuing source decisions.
- Reported-target evidence adapter: original snapshot only, independent original reviewer roster, recent MFA, active source status, fixed text-field allowlist and audit. No unrelated conversation traversal, private image paths or arbitrary JSON.
- Minimal pending-queue age projection and typed durable scheduler failure observations. Failure telemetry cannot claim complete observations during a database outage. Process-local HTTP summaries remain distinct from persisted cross-replica source counters.
- Numeric upcoming bookings, unassigned, overdue and critical case/investigation counts from fixed-scope sharded projections. Upcoming reads cover at most seven dates × sixteen shards. Deadline reads use bounded time-prefix cells, with explicitly documented sub-second deadline-rounding precision. Overdue previews remain separate bounded records, and paused P0 cases remain in critical counts. No automatic punishment or source-table count scan occurs on the overview path.
- Exact-decimal financial calculation contract and synthetic formula tests, including separate currencies, source deduplication, unknown-versus-zero, explicit recurring periods and rounding after annual normalization. Actual financial amounts remain unavailable; entitlements and booking budgets do not establish revenue or paid subscriber status.
- Compatible Expo 58 patch alignment and Spring Boot 3.5 patch upgrade. The mobile audit improved from 7 high/42 moderate to 0 high/3 moderate. Remaining minimatch/fingerprint findings are documented and not silently accepted. External advisory-feed restrictions prevent claiming a comprehensive backend advisory scan.

## Intermediate evidence, with scope limits

| Check | Result and scope |
| --- | --- |
| Fresh Java 21 `clean verify` | 258 tests; zero failures/errors/skips. This preceded the final reported-target test and subsequent counter changes. It is not final-schema certification. |
| Reconciled Java 21 `clean verify` | 259 tests; zero failures/errors/skips. Includes the reported-target regression; subsequent overview-counter changes require another final run. |
| Latest counter-targeted Java | 2 passed: numeric totals independent of previews, sticky overdue/paused critical behavior, accepted booking/cancellation contribution. |
| Review/worker targeted Java | 4 passed: original roster/MFA, one version winner, authority-change rollback and enabled-worker telemetry gate. |
| Direct-role SQL security | 335 PASS checks at the counter checkpoint. |
| SQL reconciliation | 824 assertions/catalog gates, disposable fresh/reconciled scenarios only. |
| Admin helper/security tests | 17 passed. Coverage applies to included helper modules, not all UI or Java security. |
| Admin TypeScript/lint/format/build | Passed at the current component checkpoint; final complete checks remain required. |
| Mobile | 78 unit tests, 23 component tests, TypeScript and lint passed at the support/cancellation checkpoint. |
| Expo export | Web, Android and iOS JavaScript/assets exported successfully. No native device, emulator, APK or iOS build claim. |
| Real admin browser | Six original scenarios passed on earlier runs. New support/privacy/coordination workflow was merged into the existing MFA-authenticated scenario to respect unchanged authentication budgets. The expanded run is pending; do not report it as passed until its result is recorded. |
| Historical migration integrity | All 31 migration files already committed at this continuation's base remain unchanged. Six new forward-only migration files are under review. |

The new queue migration initially hit a PostgreSQL generated-column foreign-key restriction and an ambiguous PL/pgSQL variable; both were corrected without widening permissions. New browser fixtures initially exceeded existing session/authentication budgets; test composition changed, and production limits remained intact. Failed runs are not counted as passes.

## Remaining mandatory engineering

The broader approved specification is still binding. Remaining work includes fuller billing processing/reconciliation ledgers and membership provenance; trustworthy investigation source adapters/correlation; executive and marketplace cohort/dimension metrics; exact distinct multi-day engagement and mature registration retention; source-supported subscription/trust/SLA analytics; twelve dedicated report templates; bounded projection repair/rebuild/recovery; policy-complete anonymized-aggregate and administrative-metadata retention; complete related UI/mobile workflows and comprehensive security coverage. Unsupported monetary/historical facts must stay unavailable without using that boundary to excuse missing contracts or interfaces.

After P0/P1 completion, run final-schema mixed-source performance tiers and the complete sequential regression suites. The old account-only warm-query benchmark is not adequate evidence for final-schema capacity, concurrent API reads/writes, counter write amplification, lock contention or rebuild behavior. No production SLO, hosted/provider, native-device or Phase 6 production-worker readiness is established by this checkpoint.
