# Current metric dictionary and availability

Local checkpoint,3 December2026. This replaces the stale v1 availability table. It is not final milestone acceptance. References: dedicated-report-contracts.md, effective-executive-inventory.md, billing-and-supply-checkpoint-2026-12-02.md and investigation-source-contracts.md. Remaining engineering is tracked separately from missing source data in the blocker register.

Reporting days are UTC. Inclusive windows are ordered, at most366 days, ending today or earlier. Dedicated templates additionally bound dates to1970 onward. Previous periods contain the same number of days immediately before the current period. Creation/submission cohorts describe source entities in their observed CURRENT state; they are not historical state at the cohort end. Current inventory is independent of selected creation dates.

## Definitions and provenance

| Metric / family | Definition and source | Availability and limits |
|---|---|---|
| Registration cohorts | Retained account rows by actual registration UTC day and current selected primary role; public.users→source-only operational projections | Transactional current facts; deletion removes contribution. Not gross historical registrations or active use |
| Talent cohorts | Profile creation day and current publication state | Current source state, not past historical publication/availability |
| Account inventory | Distinct retained accounts, primary-role stock; inventory_private source-only shards | Default-false executive inventory module; analytics.read. Minimum5; total suppressed if a role cell is suppressed |
| Published profile inventory | Count of currently published talent profiles | Publication and account discovery restrictions are separate; not eligible public-supply or verified-person counts |
| Effective verified talent | Distinct current talent profile IDs with VERIFIED request, valid request/badge expiries, reviewed portfolio and matching approved facts | Uses the shorter actual expiry; facts/review changes propagate. Not requests, registrations or proof of unique humans |
| Active creator access | Distinct owners with at least one effective unrevoked creator_pro grant, unioning overlapping validity intervals and preserving future gaps | finance.read; UTC-second observation lag below1second. Original authorization uses full timestamp precision. Not paid subscribers or account capability overrides |
| Current classified membership | Distinct effective owners for explicit YEAR_ONE_PROMOTIONAL, LEGACY and UNKNOWN source classifications | finance.read. Groups may overlap and must not be summed. PAID_VERIFIED/TRIAL/COMPLIMENTARY source relationships absent, not inferred from Google or active access |
| Grant-start report | Grants starting in the requested UTC cohort, explicit source classification and current grant interval/revocation state | Counts grants, not distinct subscribers. Five grants AND five owners per displayed cell; not a historical daily-access series |
| Request funnel | Bookings requested in the SAME selected creation cohort; observed accepted/completed/cancelled/declined outcomes | Numerators and denominator share request population. Open/immature outcomes are labelled; missing legacy transition facts stay unavailable |
| Response / acceptance time | Reliable prospective request→recorded response/acceptance transitions from marketplace booking facts | No reconstruction from arbitrary updated_at or unrelated period totals |
| Category / public region | Request-time category/public profile region, with coherent request/outcome counts | No project addresses. Source-specific minimum cells and distinct-client/talent suppression |
| Repeat clients / talent frequency | Repeat-client requests and talent booking frequency within the defined request cohort, using actual booking identities internally | Aggregate-only outputs; exact service numerator/denominator definitions retained. No individual behavior history |
| Supply / demand | Current published eligible profile stock by public category/city versus requests in the selected cohort; requests/current-stock quotient | Current-stock denominator, not historical availability, shortage or a forecast. Bounds100k candidate profiles/bookings and100 public labels; exceeding a bound yields unavailable |
| DAU / WAU / MAU | Distinct consenting qualifying actor pseudonyms within1/7/30-day windows ending on each UTC reporting day | Exact distinct window counts, never sums of DAU. No proof of unique humans; duplicate events, late events, withdrawal and deletion handled |
| Returning / frequency | Distinct actors with at least two qualifying days and distribution of qualifying-day frequency within the same window | Consent-preserving aggregate outputs and suppression; no subject-level administrative behavioral view |
| Qualifying activity | Existing explicit search/profile/save/request/accept/message/complete actions | Excludes registration, activation/auth refresh, workers, notification delivery/open and background jobs |
| Registration retention | Actual consent-at-registration cohorts with exact-day D1/D7/D30 qualifying activity divided by eligible consenting registrants in that same cohort | Prospective subset only; mature complete observation windows and retained coverage required. Late consent, withdrawal/deletion and unknown old coverage excluded |
| Activation conversion | Consenting registrants with qualifying activity on registration days0–30 divided by eligible consenting registrants in the same cohort | Not activation of all accounts. Registration/JWT refresh is not qualifying activity. Current and equal-length prior cohorts declare separate maturity/coverage |
| Notification aggregates | Existing minimized consent-preserving preference/delivery aggregates | Delivery is not activity or proof of reading; original Phase6 worker release gate remains separate |
| Operational inventory | Source-maintained case/investigation overdue/unassigned/critical/unknown-history totals; actual accepted upcoming scheduled bookings | Numeric counters separate from bounded previews. Existing purpose permissions apply; original SLA/enforcement policies unchanged |
| Restriction / appeal inventory | Current effective restrictions, temporary/permanent stock, pending/overdue appeals, eligible current-version permanent proposals | Purpose-filtered time-prefix counters; UTC-second observation precision; not counts of historical decisions or automated punishment |
| Billing operations | Durable processing attempts/outcomes, leases, duplicate/retry fencing, safe failure categories and revisioned issues | Operational facts, not monetary consideration. Administrative case resolution does not manufacture provider success |
| Queue / scheduler health | Retained queued/retry/dead/uncertain jobs, oldest pending age and durable sanitized observed failures | Cross-replica database counters where recorded. No recipients/payloads/credentials or arbitrary job execution; outage periods cannot prove zero failures |
| API / DB observations | A successful restricted read now; completed-request count/errors/mean latency from the current Micrometer process | Process lifetime/local scope only; external and cross-replica SLO metrics UNAVAILABLE |
| Source investigations | Minimized denial, misconduct-allegation, verification mismatch, billing failure, compromise finding and restriction records with bounded authorized correlation | A verified record observation is not verified misconduct. Allegations and administrative findings remain distinct; no fraud score or automated penalty |
| Case-level SLA | Original versioned support clocks, actual first-response/resolution timestamps, genuine information-request pauses, persisted breach flags and reopen accumulation | Existing authorized case drill-downs. No contractual guarantee or automatic punishment |
| Trust/support aggregate durations | Required aggregate verification/moderation/dispute/support/SLA processing and outcome trends | LOCAL IMPLEMENTATION PENDING (B14); available source facts must not be mislabeled absent |
| Verified-source subscription lifecycle | Required renewal/replacement/expiration/cancellation/revocation cohorts with reliable relationships | LOCAL IMPLEMENTATION PENDING (B13) for supported facts. Paid churn/conversion requiring absent paid consideration remains source-unavailable |
| Projection drift/rebuild | Versioned bounded source comparison, dry repair/checkpoint/restart and concurrent-write/withdrawal-safe reconciliation | LOCAL IMPLEMENTATION PENDING (B16); transactional updates alone do not close recovery |
| Retention / archival | Existing restricted content redaction, holds, review and bounded dry-run/recovery | Anonymous aggregate retirement and verified audit archival/retirement remain LOCAL IMPLEMENTATION PENDING (B6); production execution disabled |

## Financial availability

Actual amount/currency values for MRR, ARR, ARPPU, gross verified pretax sales, verified refunds, net sales, actual tax, fees and settlement remain **UNAVAILABLE**. The source contracts do not contain the required verified consideration/currency/refund/fee/settlement facts. Unknown is never zero. Bookings, entitlement duration, source labels and active Google orders cannot supply revenue or prove a paid/trial classification.

Exact calculation services are tested with explicitly synthetic verified-fact fixtures, keeping currencies separate. Recurring MRR normalizes actual monthly/annual contract prices; ARR is unrounded MRR×12; recurring ARPPU is unrounded MRR/distinct verified active recurring payers, with no zero denominator. Net sales subtract verified refunds in the same currency/cohort; actual fees and settlements need their own facts. Synthetic calculations never become actual business financial data. No provider, payment or refund is activated.

## Privacy, exports and coverage

Person-related analytics count cells below5 become absent/SUPPRESSED; source-specific distinct-owner and complementary rules also apply. Suppressed children suppress grouped cells; no weekly/monthly distinct activity is made by adding daily actors. Suppressed/unavailable values are never converted to zero. Validity stock is a source projection, not anonymous historical activity; private contribution IDs are inaccessible to ordinary administrators.

Authorized operational workload and non-personal queue counters retain their existing precise source counts under separate permissions.

The12 dedicated templates have separate date semantics, columns, definitions, filters, provenance and limitations. Bounded JSON/CSV requires source-read purpose; export additionally requires recent MFA and reports.export. Formula neutralization, safe filenames, row/byte limits and immutable actor-only audit remain. Source permission revocation also hides previous export metadata. Downloads cannot be remotely expired.

Actual unavailable financial/history sources and owner-accepted Phase8 hosted/native/cross-replica validation boundaries do not excuse the pending local duration, lifecycle, retirement, recovery or final benchmark work above. Default-false flags and local synthetic validation are not a production-readiness claim.

## Final prospective lifecycle definitions — 4 December

The current additions and availability/formula/privacy rules are defined in final-module-contracts-2026-12-04.md. Lifecycle durations use actual matching endpoints and weighted samples; appeals count review cycles separately. Subscription historical markers, canonical observed periods, access stocks and access-entry retention are distinct record types. Unknown paid consideration/currency/financial lifecycle facts remain unavailable. No subject-linked projection is treated as anonymous for retention.
