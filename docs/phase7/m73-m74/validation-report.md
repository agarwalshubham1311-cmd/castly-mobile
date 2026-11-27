# Combined local validation checkpoint

Validated on 27 November 2026 (Asia/Calcutta). Worktree `/workspace/castly-m7-3-4`; branch `feat/m7.3-m7.4-marketplace-operations-analytics`; exact base `3eaca85c8eaed1deba39b6bba5f29ef73c4f0373`. Final local commit is recorded in the external review ZIP's release-metadata.json and the delivery response, avoiding a self-referential tracked commit hash.

**Overall: PARTIAL functional implementation; NOT release-ready.** The checks below pass for the implemented contracts. They do not satisfy the missing requirements in [completion-matrix.md](completion-matrix.md), approve pending privacy policy, resolve dependency findings, or authorize deployment. Both milestones need further work.

## Reproducible results

| Check | Result | Evidence / scope |
| --- | --- | --- |
| Java21 fresh `mvn clean verify` | PASS: 239 tests, 0 failures/errors/skips | All inherited suites plus added operational, analytics and original-feature-guard regressions |
| Java21 reconciled `mvn clean verify` | PASS: 239 tests, 0 failures/errors/skips | Synthetic reconciliation path; not a hosted schema equivalence assertion |
| Targeted admin/analytics/feature guards | PASS: 9 tests | Three new workload/inventory/related-dispute API tests, four analytics rules and two inherited-source-feature guard tests. Full suite also preserves prior concurrency/replay/payload/roster tests |
| Java coverage | 87.95% lines (4714/5360), 65.43% branches (1569/2398), 85.70% instructions, 87.86% methods | Actual JaCoCo full reconciled run; fresh artifact not separately retained. No coverage threshold/security certification implied |
| Full SQL security | PASS: 268 PASS notices | Disposable PostgreSQL; notice count is not an independent unit-test count |
| Reconciliation | PASS: 690 assertions/catalog gates | Existing and five new migration families, isolated DB |
| Admin typecheck, lint, formatting | PASS | Existing package scripts; formatter check, no root format/build alias invented |
| Admin unit and helper coverage | PASS: 15 tests | operations.ts 100% lines/branches; security.ts 100% lines, 97.37% branches. This covers imported pure helpers, not entire UI/application coverage |
| Admin production Next build | PASS | Webpack production build; secure BFF preserved |
| Real admin browser integration | PASS: 6 tests | Local real Next BFF + Spring + JWT/JWKS + restricted PostgreSQL; five inherited scenarios and one extended operations/analytics scenario |
| Admin accessibility/responsiveness | PASS for tested pages | 16 new primary pages, 360/390/430/1440px overflow checks; Axe WCAG2A/AA checks on all primary pages at desktop; details also captured at all four widths. This is not a complete manual accessibility certification |
| Mobile typecheck and lint | PASS | No production mobile source changes |
| Mobile unit / component tests | PASS: 76 / 20 tests | Existing regression scripts |
| Deterministic mobile API browser | PASS | Connected export with intercepted HTTP fixture |
| Real Spring mobile browser | PASS: 7 workflow groups | Existing booking acceptance/cancel, conversation/two-way messages, recipient notifications, subscription fixture/no payments, trust/AI/engagement regressions; hosted Auth/Storage/JWKS replaced by local fixtures |
| Connected Expo web export | PASS at previous checkpoint, not rerun in this continuation | Production mobile source/dependencies unchanged; connected regression uses that same export; no deployment |
| PNG verification | PASS: 122 images | All signatures, Pillow verify and full pixel decoding; dimensions >0; hashes and dimensions in artifacts manifest |
| Historical migrations | PASS: 26 byte-identical | Compared each base file against working copy; five forward files now exist; all 30 checkpoint migrations unchanged |
| Git whitespace | PASS | `git diff --check` |
| Admin npm audit | PASS: 0 advisories | Local audit response at review time |
| Root/mobile npm audit | FAIL: 7 high, 42 moderate | Inherited manifest/lock advisories; open blocker, not risk acceptance |
| Native, hosted and production-provider validation | NOT RUN | No Android/iOS device, hosted schema, TLS/MFA/Storage/Realtime/provider delivery, live billing, external penetration or production worker tests claimed |
| Full representative performance acceptance | INCOMPLETE | Synthetic 10k/100k/1m warm SQL samples exist, but not final complete-schema mixed-source/API/concurrency/counter recovery evidence |

The sanitized `artifacts/phase7/m73-m74/validation-summary.json` retains source log identifiers and success counts. Raw logs remain local and are intentionally excluded from the review ZIP: they can contain synthetic request/evidence/session fixture details. Exact Windows commands are in [windows-validation.md](windows-validation.md).

## Fixes established during final validation

* Restored existing dispute/safety-reporting gates in the new administrative private-review adapter before any sensitive database query. Added guard tests that would fail on pre-gate access. Existing reviewer roster, MFA, consent, private-storage, evidence and source state-machine checks remain mandatory.
* Scoped table scroll containers and long-text wrapping to new views; retained strict document-width assertions. New tables also keep a 640px minimum within their scroll containers so short statuses remain readable rather than splitting character by character. The earlier 360px overflow is fixed without hiding the page body or weakening assertions.
* Retained one actor-bound idempotency key across a failed/lost case/note response. The real BFF test commits the first request, aborts its response and verifies identical request key and resulting case ID on retry.
* Added immutable original request priority to the new case schema so editing current priority cannot change the meaning of an original create retry.
* The connected mobile test previously edited campaign fields while parsing was pending; the application correctly invalidates such drafts. The test now waits for the committed parse message and verifies both dates before editing. Expected confirmed availability and all production mobile code remain unchanged.
* Browser review fixtures explicitly enable existing safety/dispute flags only in their synthetic child process. Production activation defaults remain false. An empty Next route-announcement alert is excluded from error assertions; every nonempty alert remains checked.

## Security and production gates

See [consolidated-gap-review.md](consolidated-gap-review.md), [security-review.md](security-review.md), [migration-review.md](migration-review.md) and [completion-matrix.md](completion-matrix.md). New support/investigation retention, deletion/redaction and legal-hold policy is awaiting owner clarification; no deadlines were invented. Financial facts, SLA targets and participant-visible support delivery are not fabricated. Missing independent implementation work is explicitly distinguished from policy/source blockers.

All new administrative activation flags remain false. No hosted services, production configuration, historical migrations or other worktrees were changed; no notifications/payments were sent; no push, merge, deployment or Phase8 implementation occurred. Phase6 worker readiness remains a separate release gate.

## Screenshot review

The gallery includes 88 new operations/analytics primary/detail captures, 18 inherited admin regression captures and 16 mobile captures. Layout retains the existing lavender/pearl surfaces, purple emphasis, rounded cards, readable labels and responsive shell. Tables scroll inside bounded containers while the page remains within its viewport. UUIDs and operational timestamps are real synthetic fixture references, not fabricated user/financial claims.

Manual spot review covered mobile operations overview, private dispute review, desktop marketplace analytics, mobile booking directory and finance reporting. Dense reference/definition-heavy views and long full-page scrolling remain product-quality limitations; rich KPI/funnel/cohort dashboards are incomplete. Sensitive fixture review screenshots contain synthetic statements only. No screenshot should be represented as a production screenshot.

## Latest continuation evidence

Current source logs have `/tmp/m734-gap-` prefixes; their exact success counts are retained in validation-summary.json. Fresh/reconciled full suites each ran 239 tests with zero failures, errors and skips. Tests deliberately exercising denied SQL/RLS and transaction rollback can emit application WARN/ERROR logs; assertion totals determine test outcome. Surefire additionally warns about a native-stream database-preparation message from inherited ProcessBuilder.inheritIO subprocesses; the dumpstream identifies its source. No assertion was disabled or skipped to accommodate it.

New index-only migration: 20261127140000_operations_drilldown_indexes.sql. Thirty existing checkpoint migrations were byte-compared against b76d675, including the four earlier pending files. New workload previews are capped at 25 and not numeric totals. New lifetime account/profile cells are suppressed and independent of the selected creation period. Booking-linked dispute metadata obeys separate source RLS and omits private statements. The old benchmark predates these indexes; no new capacity result is claimed.

Final connected-mobile reruns both passed: deterministic HTTP fixture plus all seven real Spring/JWT/JWKS/PostgreSQL workflow groups. Admin browser rerun passed all six scenarios after the new workload/inventory/dispute-link additions. No new functional test failed or was skipped. Mobile npm audit deliberately exits 1 on its 49 inherited advisories; admin audit exits 0. Native/hosted/provider, full manual accessibility, broader SCA and final-schema mixed-load performance remain unexecuted.
