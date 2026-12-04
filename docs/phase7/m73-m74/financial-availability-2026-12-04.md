# Financial availability matrix

Actual financial metrics remain UNAVAILABLE. Calculation contracts are implemented and tested with explicitly synthetic verified facts; those fixtures are never exposed as actual Castly revenue. All calculations preserve ISO currencies separately and reject unknown inputs instead of substituting zero.

| Metric | Implemented calculation contract | Actual-source availability |
| --- | --- | --- |
| MRR | Verified recurring monthly pretax amount; annual contract amount normalized by12 | UNAVAILABLE: verified consideration/currency and complete recurring lifecycle sources absent |
| ARR | Unrounded normalized MRR×12 | UNAVAILABLE: depends on available MRR |
| ARPPU | MRR / distinct verified active recurring payers, with nonzero known denominator | UNAVAILABLE: verified recurring amounts/payer relationships absent |
| Gross verified sales | Sum verified pretax sales in the defined transaction cohort and one currency | UNAVAILABLE: actual verified amount/currency adapter absent |
| Verified refunds | Verified pretax refunds attributable to the same verified cohort | UNAVAILABLE: actual refund amount/source relationships absent |
| Net sales | Gross verified sales−verified attributable refunds, same currency/cohort | UNAVAILABLE: both actual components required |
| Verified taxes | Sum independently recorded verified tax components; excluded from pretax revenue | UNAVAILABLE: actual tax components absent |
| Fees | Sum independently recorded verified provider fee components | UNAVAILABLE: no assumed commission or inferred fee |
| Settlement | Sum actual verified settlement facts | UNAVAILABLE: never inferred from sales−fees |
| Verified paid subscribers | Distinct eligible owners with independently verified paid consideration and active lifecycle | UNAVAILABLE: grants/access do not prove consideration |
| Paid renewal/churn/retention | Same paid lifecycle cohort with reliable renewal/expiry/cancellation relationships and complete observation window | UNAVAILABLE: observed access or processing markers are not paid cohort proof |
| Free-to-paid conversion | Verified eligible free entry cohort linked to later verified paid consideration | UNAVAILABLE: independently verified free/paid source relationship absent |
| Trial/complimentary cohorts | Approved explicit classification source, distinct eligible owners | UNAVAILABLE where source classification absent; UNKNOWN remains UNKNOWN |
| Observed source lifecycle cohorts | Verified processing/source observations, canonical prospective periods/replacements, actual recorded cancellation/revocation, completed-day expirations | Supported with provenance, deduplication, minimum-cell suppression and historical marker distinctions |
| Observed access trends and D30 access-entry retention | Unioned observed access intervals / same prospective non-baseline entry cohort | Supported only within observed coverage/maturity; explicitly NOT paid usage/churn/revenue |

Booking indicative value is not Castly revenue. Generic promotion is not automatically complimentary or year-one membership. Current effective access, a provider processing success or auto-renew=false alone cannot fill missing paid consideration or prove an actual cancellation. No real purchases, refunds or hosted providers were activated for this work.
