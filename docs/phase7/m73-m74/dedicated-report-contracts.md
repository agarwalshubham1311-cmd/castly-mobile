# Dedicated reports: local implementation checkpoint

Version `castly.report-templates.v1`, 3 December 2026. Not final M7.3/M7.4 acceptance. No hosted SQL or deployment authorized.

## Contract and permissions

`GET /api/v1/admin/report-templates` returns the permission-filtered immutable catalogue. `GET /{id}?from=YYYY-MM-DD&until=YYYY-MM-DD` reads the individual schema. `POST /{id}/export` recomputes a bounded snapshot, requires recent MFA, `reports.export` AND the definition's source-read permission, and atomically appends immutable export metadata/audit. All routes use the existing Spring admin session, JWT/MFA binding, database identity and RLS; the Next BFF permits only the twelve exact identifiers and HTTP methods.

All routes require existing analytics plus new default-false `CASTLY_ADMIN_REPORT_TEMPLATES_ENABLED`. Operational health additionally requires the operations module. Exports additionally require the export module. Catalogue navigation is independent of export permission; it does not broaden export history. Historical export metadata now requires current source-read permission as well as original actor ownership and export permission.

| Template | Read permission | Source/time semantics |
|---|---|---|
| user-growth | analytics.read | Retained account creation cohorts, current role |
| talent-growth | analytics.read | Profile creation cohorts, current publication state |
| booking-performance | analytics.read | Same request cohort, reliable prospective transition facts, suppressed public dimensions |
| subscription-performance | finance.read | Grant START cohorts, explicit classification, current grant interval/revocation state; NOT paid subscribers or account capability |
| verified-financial-metrics | finance.read | Nine actual financial contracts; actual amount and currency remain null/UNAVAILABLE |
| verification-operations | analytics.read | Latest retained submission cohort/current review state; requests are not unique verified talent |
| moderation-operations | analytics.read | Allegation creation cohort/current review state; no inference of misconduct |
| dispute-operations | analytics.read | Filing cohort/current dispute state; no evidence content |
| support-operations | analytics.read | Operational case creation cohort/current state; confidential domains remain separate |
| restrictions-appeals | analytics.read | Distinct decision and appeal record types, not effective current restriction inventory |
| operational-health | operations.read | Current queue/database/process observations and recorded durable failure days; unavailable external/cross-replica history |
| engagement-retention | analytics.read | Exact distinct consented activity windows and prospective consent-at-registration mature cohorts |

Each definition has its own columns, filters, provenance, availability and limitations. These are not twelve aliases for one generic export. Missing duration, verified lifecycle and effective-inventory analytics remain separate implementation gaps; the existence of a report template does not close those gaps.

## Bounds and privacy

Ordered UTC range of at most 366 days, from 1970 through today. Maximum 1,000 output rows, 240,000 serialized JSON bytes and 220,000 CSV bytes. Exceeding a budget returns 422 before a successful export record is committed. Membership candidates are bounded to 100,001 with explicit failure above 100,000; group cells require five grants AND five distinct owners. Other person-related cells inherit source-specific minimum-five and complementary suppression. Operational queue counts are non-personal counters. Transaction statement timeout is two seconds.

CSV values neutralize spreadsheet formulas, quote delimiters and use fixed safe filenames. No raw messages, notes, evidence, subject identifiers, purchase tokens, project addresses or budget-as-revenue. Unknown amounts/currencies are absent, never zero. Unsupported paid/trial/complimentary source classifications are UNAVAILABLE, not inferred from active grants.

The UI shows the applied UTC period independently of edited draft filters, source/column definitions, loading/error/empty/suppressed/unavailable states, accessible horizontally scrollable tables and reviewed downloads. Downloaded copies cannot be remotely expired; export metadata expiry does not revoke local copies.

## Migration

Forward-only `20261203110000_dedicated_report_contracts.sql` follows `20261203100000_investigation_source_boundaries.sql`. Adds only an invoker report-purpose mapping, exact identifier constraint, tightened source-read export policies and indexed membership cohort access. No historical migration edits, auth schema privileges, SECURITY DEFINER, broad write grants or new worker identity.

## Targeted evidence

Before the final full run: 12 independent template/schema/CSV dynamic tests, source/read/export/MFA/filter and role denials, permission revocation hiding old financial metadata, real membership suppression, formula injection/private booking exclusions, row and UTF-8 response budgets, default-disabled gates. SQL tests cover all twelve identifiers, immutable audit metadata, unauthorized/MFA/source-permission denials and invoker-only privilege boundaries. Read completed validation logs for exact later counts; do not treat this document as final full-suite acceptance.

Completed checkpoint results: fresh/reconciled Java each322 passed (reconciled includes the final missing-date400 assertion); SQL security493, reconciliation1140; admin21 helper/security tests plus type/lint/format/build; dedicated real-browser scenario1 passed and48 decoded responsive PNGs. Mobile78 unit+23 component tests and type/lint passed. Full final milestone regression is still pending.
