# Effective executive inventory — implementation contract

3 December 2026 local continuation. Pending checkpoint validation; not final M7.3/M7.4 acceptance. Source flag `CASTLY_ADMIN_EXECUTIVE_INVENTORY_ENABLED=false` by default. No hosted application or SQL execution.

## Meaning and authorization

The existing executive/growth Spring analytics contracts add `executive_inventory`. Stock is observed now, independent of the selected creation cohort; it cannot reconstruct historical stock. Existing analytics authorization and admin sessions apply.

| Metric | Definition | Purpose permission |
|---|---|---|
| accounts.total | Retained registered accounts, not gross historical registrations or active usage | analytics.read |
| accounts.client / talent / unselected | Current single primary-role inventory | analytics.read |
| published_talent | Currently published profiles, independently of an account's discovery restriction | analytics.read |
| effectively_verified_talent | Distinct profile IDs with current VERIFIED request, unexpired request and badge, reviewed portfolio and matching approved profile facts | analytics.read |
| active_creator_access | Distinct accounts with at least one effective, unrevoked creator_pro grant | finance.read |
| membership.YEAR_ONE_PROMOTIONAL | Distinct currently effective owners under the original independently approved campaign provenance | finance.read |
| membership.LEGACY / UNKNOWN | Distinct currently effective owners under those explicit source classifications | finance.read |
| verified_paying_subscribers / complimentary_memberships / trial_memberships | Required trustworthy classification adapters absent: UNAVAILABLE, never inferred zero or inferred paid access | no fabricated source |

Access classification groups may overlap for the same account and must not be summed into distinct subscribers. Verified talent is not verification-request volume or proof of unique humans. A profile can be verified and unpublished; those dimensions are separately labelled. Current grant validity does not override M7.2 account capabilities or existing booking obligations. No payment eligibility or membership source policy changes.

Person-related values below five, including zero, are suppressed. Grand account inventory is also suppressed if a primary-role count is suppressed, preventing recovery by subtraction. An analyst receives NOT_AUTHORIZED for finance-purpose stock, with no value, rather than a fabricated zero or a claim that the source is absent. Paid/trial/complimentary counts explicitly remain UNAVAILABLE even when access is active.

Executive/growth also compose the existing prospective consent-at-registration activation/retention cohorts and their equal-duration previous period. Those cohorts cover consenting registrations with sufficient observation history; they are not activation of all accounts. Registration/JWT refresh never become qualifying activity.

## Projection and concurrency

Forward-only `20261203130000_effective_executive_inventory.sql` introduces private source-only points and 16-shard time-prefix cells. Per-owner grant intervals are unioned before projection, preserving overlaps, future starts and disjoint gaps. Source writes and projection changes share the transaction. Per-owner advisory locks and deterministic cell ordering serialize changes; equivalent facts avoid projection rewrites. Permanent current facts use one static contribution per metric instead of a full time-prefix path.

Current valid verification uses the shorter of actual request and badge expiry. Changes to the original approved profile digest, current request, badge or publication update their appropriate source projections. Publication does not invent verification revocation. A single SQL observation reads stock without population COUNT scans. Validity boundaries use UTC seconds (less than one-second start/expiry observation lag); original authorization/entitlement checks retain full timestamp precision.

Source identifiers, profile digests, provider keys and validity contribution rows remain private even to administrators. Browser roles receive no schema privilege. Ordinary restricted-role direct refresh, projection changes and cell overrides fail closed. Counter functions require their explicit purpose permission. Every new function is SECURITY INVOKER; no auth schema USAGE, SECURITY DEFINER, service-role, membership or BYPASSRLS shortcut is added.

Backfill is a reviewed installation-only source loop. No interactive endpoint or scheduled worker performs a population rebuild. Recovery and final mixed-write benchmark work remain separate mandatory local tasks; this projection is not a production capacity certification.

## Current evidence

- Targeted Java:3 passed (two real restricted-role API/concurrency/rollback tests plus disabled-before-schema-query gate).
- SQL security suite:511 PASS notices including overlaps, future exclusion/gaps, badge expiry, profile-fact invalidation, revocation, rollback, direct-write/source-row denials, purpose separation and invoker/private-schema boundaries.
- SQL reconciliation:1176 gates passed.
- Full current fresh/reconciled Java, current admin browser screenshots and final consolidated regression must be read from their completed logs before claiming those passes.

## Validated follow-up

Fresh and reconciled Java21 full verify each passed328 tests, zero failures/errors/skips. Subsequent targeted verify passed4 tests including the added default-disabled composition regression and explicit previous-period contract; expected final full count is329. SQL security511 PASS notices (including final read index), reconciliation1176 gates. Admin24 helper/security tests with100% helper lines and96.88% branches, type/lint/format/build; final current logs govern later changes. The full seven-group browser invocation passed the first9 scenarios and exposed a keyboard-focus gap with populated analytics tables. Adding a labelled focusable scroll region fixed it; the executive scenario then passed1 with AA/overflow assertions at all four widths. It was repeated after the growth/funnel additions and passed. Do not call that a clean ten-test single invocation; repeat the default command at final acceptance.

Current/prior retained-registration SVG charts have accessible exact-data tables and preserve suppressed/missing gaps. Their total is never reconstructed from hidden role cells. The activation funnel uses the existing recorded consenting-cohort conversion percentage; its first stage is explicitly normalized to100%, and it never infers an activated-account count from a rounded rate. Immature/uncovered/suppressed outcomes have no conversion bar. The positive growth fixture has five synthetic members in each primary-role class, preserving suppression. Definitions remain available in keyboard-accessible disclosures with compact KPI numbers.

232 current Phase7 PNG files were fully decoded and hashed, including8 executive/growth captures at360/390/430/1440 widths. Gallery/manifest: executive-checkpoint-gallery-2026-12-03.html and executive-checkpoint-manifest-2026-12-03.json. Dependency audits: admin0, mobile3 moderate/0 high/0 critical. These are incremental local evidence, not final milestone readiness or production capacity.
