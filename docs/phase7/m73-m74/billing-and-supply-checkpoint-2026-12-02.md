# Billing coordination, provenance and current supply checkpoint

Local branch `feat/m7.3-m7.4-marketplace-operations-analytics`, worktree `/workspace/castly-m7-3-4`. This is incremental implementation evidence, not M7.3/M7.4 completion or production approval. No hosted database, provider, production worker or feature activation occurred.

## Billing contracts

Forward-only migrations, after `20261202100000_billing_processing_ledger.sql`:

1. `20261202110000_membership_provenance.sql` — minimal immutable grant-origin classification. Active Google access remains UNKNOWN without paid/trial evidence. Explicit prospective independently reviewed founding-year-one campaign records YEAR_ONE_PROMOTIONAL; existing source LEGACY remains LEGACY. PAID_VERIFIED, COMPLIMENTARY and TRIAL have explicit unavailable source explanations. No access eligibility changes.
2. `20261202120000_billing_case_coordination.sql` — confidential finance case domain, separate assignment roster and counters, mandatory administrative findings, existing support state/clock/history infrastructure. `billing.manage` is narrowly granted to FINANCE_ADMIN and SUPER_ADMIN; no provider replay, refund, grant-reviewer or entitlement authority is added. Role revocation removes active assignment and escalates under immutable audit.
3. `20261202130000_billing_issue_projection.sql` — durable monotonic processing revision, current-source resolution fence, recipient-free unresolved issue projection and time-prefix counts, bounded oldest-issue observation, recent-MFA note-read RLS. Administrative resolution never changes a failed provider outcome. A later failure becomes unresolved again. No finance UPDATE grant on processing: source writes and review share advisory fence 7205.

All use SECURITY INVOKER, restricted `castly_api`, transaction-local private request identity and RLS. No auth schema grants, authenticated membership or SECURITY DEFINER.

GET billing processing directory/detail and membership provenance require finance.read. POST/PATCH confidential cases additionally require billing.manage and recent MFA. Confidential findings read requires recent MFA even through the older generic support route (restrictive SQL policy). General support directory excludes billing for all actors, including SUPER_ADMIN; dedicated finance navigation remains available.

- `GET /api/v1/admin/operations/billing/issues`: state/kind/age filters; bounded 1,001-candidate scan; at most 50 visible rows; keyset `(due_epoch,opened_at,operation_id)`; empty filtered pages can retain a continuation cursor. Exact unresolved count is independent of visible preview size. Indexed oldest observation explicitly reports unavailable if the bounded search cannot establish it.
- `GET /operations/billing/{operation}/cases`, `POST` same; `GET/PATCH /operations/billing/cases/{id}`; `GET /operations/billing/eligible-staff`.
- PATCH checks both case version and monotonic source_revision. Reload after 409; do not blindly replay stale intent.
- `GET /operations/billing/cases/{id}/notes`: immutable `(created_at,id)` reverse cursor, at most 25 findings and 120 KB serialized note data per page. Unicode byte sizes are measured. Private bodies are absent after retention, not reconstructed from audit.
- Browser proxy permits only exact reviewed routes/verbs. No arbitrary SQL, queue execution, entitlement override or provider replay.

## Current supply contract

`20261202140000_marketplace_supply_projection.sql` maintains only talent UUID, published state, public category/city, discovery-hidden-until and source observation time. Source-only invoker triggers handle profile edits/deletion and restriction changes. Public Auth/Storage policies are untouched. Normal users cannot enumerate or mutate this projection. Analytics API returns aggregate cells only.

The marketplace report adds `supply_demand` and `previous_supply_demand`. Numerator: requests CREATED in the requested UTC cohort, categorized using public profile facts recorded at creation. Denominator: currently published profiles whose discovery restriction has expired, in the same public category or region. Prior-period demand uses the same current-stock reference. This is demand intensity, not historical stock, actual availability, capacity, shortages or revenue. Profile category/city changes are not retrospectively applied to request facts. Private project addresses are never used.

One SQL snapshot bounds each population to 100,001 candidates and the output to 101 labels, with a two-second statement timeout. Above the 100,000 population or 100-label budget the whole view is unavailable, never a misleading truncated total. Narrowing a request period can reduce the request population; it does not reduce current stock. Larger-stock aggregate optimization remains performance/recovery work, not a claim of million-account production capacity.

A published cell requires at least five current talent, five requests, five distinct requesting clients and five distinct requested talent. Whole small/zero cells and labels are omitted; no hidden-cell counts or unsuppressed overall total enable subtraction. Empty and suppressed populations are intentionally indistinguishable. Exact decimal ratio is requests/current talent, not a percentage.

## Validation evidence and limits

Persistent logs: `/workspace/castly-validation/m734-2026-12-02/`.

- Billing checkpoint full fresh Java 21 `clean verify`: **288 tests**, zero failures/errors/skips (`fresh-billing-workspace.log`). This preceded supply and the additional support-directory isolation assertions.
- Supply + support-directory regression: **4 tests**, zero failures/errors/skips (`supply-targeted.log`). Includes source publication, profile deletion, public-region moves, discovery exclusion and expiry, unchanged historical request dimensions, suppression, empty cohorts, denominator arithmetic and denied roles.
- SQL supply security run passed (`sql-supply.log`), including ordinary API forgery/update/delete denial, legitimate source-trigger writes, rollback, restriction expiry, deletion and denied browser roles.
- Admin typecheck, lint, formatting and production build passed at the supply checkpoint (`supply-*` logs).
- Earlier billing source-version/security targeted run: **6 tests passed** (`billing-issues-targeted.log`); SQL **440 PASS notices** before the supply additions.
- Admin helper/security coverage: **19 tests**, 100% helper lines, 97.5% helper branches. This is helper coverage, not complete React UI coverage.
- Browser and reconciled-current-schema results must be recorded after invocation completes; do not infer passes from an earlier snapshot.

Dependency audit at the last installed checkpoint: admin zero findings; mobile three moderate Expo/fingerprint/minimatch-chain findings, zero high/critical. Compatible cross-spawn/ws/Terser lockfile patches were applied; incompatible forced Expo downgrade was rejected. The three moderate findings remain open for review.

Remaining mandatory local work includes investigation adapters, enforcement operational totals, anonymized/audit retention, broader executive/subscription/trust analytics, twelve dedicated report templates, bounded projection recovery, mixed final-schema benchmarks and final consolidated acceptance/artifacts. Unsupported source facts remain explicitly unavailable; unfinished local engineering is not a Phase 8 deferral.
