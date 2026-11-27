# Complete changed-file inventory

Compared with exact merged M7.2 base `3eaca85c8eaed1deba39b6bba5f29ef73c4f0373`. A = added, M = modified. Isolated existing development worktree; production mobile source, dependency manifests/locks and hosted configuration unchanged. Thirty checkpoint migrations remain byte-identical; only the new forward index file was added during the gap-review continuation.

Total: 194 files. Raw logs, dependencies/build output and external final bundle/ZIP/metadata are not committed.

## Admin dashboard

- `A` `admin-dashboard/src/app/(protected)/analytics/[report]/page.tsx`
- `A` `admin-dashboard/src/app/(protected)/investigations/[id]/page.tsx`
- `A` `admin-dashboard/src/app/(protected)/investigations/page.tsx`
- `A` `admin-dashboard/src/app/(protected)/operations/[kind]/[id]/page.tsx`
- `A` `admin-dashboard/src/app/(protected)/operations/[kind]/page.tsx`
- `A` `admin-dashboard/src/app/(protected)/operations/page.tsx`
- `A` `admin-dashboard/src/app/(protected)/reports/page.tsx`
- `A` `admin-dashboard/src/app/(protected)/support/[id]/page.tsx`
- `A` `admin-dashboard/src/app/(protected)/support/page.tsx`
- `M` `admin-dashboard/src/app/globals.css`
- `M` `admin-dashboard/src/components/AdminShell.tsx`
- `A` `admin-dashboard/src/components/Analytics.tsx`
- `A` `admin-dashboard/src/components/MarketplaceOperations.tsx`
- `A` `admin-dashboard/src/components/TrustReview.tsx`
- `M` `admin-dashboard/src/lib/client.ts`
- `A` `admin-dashboard/src/lib/operations.ts`
- `M` `admin-dashboard/src/lib/security.ts`
- `M` `admin-dashboard/tests/admin.spec.ts`
- `A` `admin-dashboard/tests/operations.test.ts`
- `M` `admin-dashboard/tests/run-e2e.mjs`

## Screenshots and review artifacts

- `A` `artifacts/phase7/m73-m74/gallery/index.html`
- `A` `artifacts/phase7/m73-m74/java-coverage-summary.json`
- `A` `artifacts/phase7/m73-m74/mobile-spring/accepted-booking-390x844.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/booking-confirmation-360x800.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/booking-confirmation-390x844.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/booking-confirmation-430x932.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/conversation-390x844.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/creator-pro-390x844.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/engagement-preferences-360x800.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/engagement-preferences-390x844.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/engagement-preferences-430x932.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/notifications-360x800.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/notifications-390x844.png`
- `A` `artifacts/phase7/m73-m74/mobile-spring/notifications-430x932.png`
- `A` `artifacts/phase7/m73-m74/mobile/m72-mobile-access-360.png`
- `A` `artifacts/phase7/m73-m74/mobile/m72-mobile-access-390.png`
- `A` `artifacts/phase7/m73-m74/mobile/m72-mobile-access-430.png`
- `A` `artifacts/phase7/m73-m74/mobile/m72-mobile-appeal-430.png`
- `A` `artifacts/phase7/m73-m74/performance/10000-analytics-plans.json`
- `A` `artifacts/phase7/m73-m74/performance/10000-directory-plans.json`
- `A` `artifacts/phase7/m73-m74/performance/100000-analytics-plans.json`
- `A` `artifacts/phase7/m73-m74/performance/100000-directory-plans.json`
- `A` `artifacts/phase7/m73-m74/performance/1000000-analytics-plans.json`
- `A` `artifacts/phase7/m73-m74/performance/1000000-directory-plans.json`
- `A` `artifacts/phase7/m73-m74/performance/results.json`
- `A` `artifacts/phase7/m73-m74/performance/schema-hashes.json`
- `A` `artifacts/phase7/m73-m74/screenshots-manifest.json`
- `A` `artifacts/phase7/m73-m74/screenshots/administrators-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-engagement-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-engagement-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-engagement-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-engagement-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-executive-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-executive-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-executive-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-executive-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-finance-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-finance-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-finance-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-finance-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-growth-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-growth-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-growth-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-growth-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-marketplace-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-marketplace-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-marketplace-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-marketplace-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-operations-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-operations-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-operations-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-operations-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-trust-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-trust-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-trust-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/analytics-trust-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/audit-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/booking-detail-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/booking-detail-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/booking-detail-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/booking-detail-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/dispute-detail-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/dispute-detail-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/dispute-detail-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/dispute-detail-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/grant-detail-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/grant-detail-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/grant-detail-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/grant-detail-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/investigations-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/investigations-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/investigations-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/investigations-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-appeal-overturned-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-appeal-queue-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-restrictions-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-restrictions-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-restrictions-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-restrictions-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-user-detail-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-users-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-users-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-users-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-users-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/m72-verifications-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-booking-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-booking-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-booking-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-booking-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-dispute-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-dispute-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-dispute-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-dispute-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-grant-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-grant-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-grant-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-grant-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-report-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-report-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-report-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-report-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-subscription-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-subscription-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-subscription-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/operations-subscription-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/overview-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/overview-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/overview-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/overview-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/report-detail-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/report-detail-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/report-detail-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/report-detail-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/reports-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/reports-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/reports-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/reports-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/subscription-detail-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/subscription-detail-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/subscription-detail-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/subscription-detail-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/support-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/support-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/support-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/support-430.png`
- `A` `artifacts/phase7/m73-m74/screenshots/support-detail-1440.png`
- `A` `artifacts/phase7/m73-m74/screenshots/support-detail-360.png`
- `A` `artifacts/phase7/m73-m74/screenshots/support-detail-390.png`
- `A` `artifacts/phase7/m73-m74/screenshots/support-detail-430.png`
- `A` `artifacts/phase7/m73-m74/validation-summary.json`

## Backend

- `A` `backend/scripts/m734-browser-fixtures.sql`
- `M` `backend/scripts/prepare-test-db.cjs`
- `M` `backend/src/main/java/com/castly/admin/AdminService.java`
- `A` `backend/src/main/java/com/castly/admin/AnalyticsController.java`
- `A` `backend/src/main/java/com/castly/admin/AnalyticsService.java`
- `A` `backend/src/main/java/com/castly/admin/InvestigationsController.java`
- `A` `backend/src/main/java/com/castly/admin/OperationsController.java`
- `A` `backend/src/main/java/com/castly/admin/OperationsService.java`
- `A` `backend/src/main/java/com/castly/admin/OperationsSettings.java`
- `A` `backend/src/main/java/com/castly/admin/OperationsTrustController.java`
- `M` `backend/src/main/java/com/castly/trust/SafetyService.java`
- `M` `backend/src/main/resources/application.yml`
- `M` `backend/src/test/java/com/castly/AdminApiTest.java`
- `A` `backend/src/test/java/com/castly/admin/AnalyticsRulesTest.java`
- `A` `backend/src/test/java/com/castly/admin/OperationsTrustGuardsTest.java`

## Documentation

- `A` `docs/phase7/m73-m74/README.md`
- `A` `docs/phase7/m73-m74/changed-files.md`
- `A` `docs/phase7/m73-m74/completion-matrix.md`
- `A` `docs/phase7/m73-m74/consolidated-gap-review.md`
- `A` `docs/phase7/m73-m74/contracts.md`
- `A` `docs/phase7/m73-m74/gap-analysis.md`
- `A` `docs/phase7/m73-m74/gap-review-request.md`
- `A` `docs/phase7/m73-m74/metric-dictionary.md`
- `A` `docs/phase7/m73-m74/migration-hashes.json`
- `A` `docs/phase7/m73-m74/migration-review.md`
- `A` `docs/phase7/m73-m74/performance.md`
- `A` `docs/phase7/m73-m74/request-spec.md`
- `A` `docs/phase7/m73-m74/security-review.md`
- `A` `docs/phase7/m73-m74/validation-report.md`
- `A` `docs/phase7/m73-m74/windows-validation.md`

## Regression and benchmark tooling

- `A` `scripts/benchmark-m734.cjs`
- `M` `scripts/test-reconciliation.cjs`
- `M` `scripts/test-sql.cjs`
- `M` `tests/spring-e2e.cjs`

## Migrations and SQL security

- `A` `supabase/migrations/20261127100000_marketplace_operations.sql`
- `A` `supabase/migrations/20261127110000_operations_analytics.sql`
- `A` `supabase/migrations/20261127120000_consented_activity_aggregates.sql`
- `A` `supabase/migrations/20261127130000_safe_queue_telemetry.sql`
- `A` `supabase/migrations/20261127140000_operations_drilldown_indexes.sql`
- `A` `supabase/tests/admin-operations-analytics.sql`

## Continuation changes

Following b76d675, source commit b66574d adds bounded read-only workload previews, booking-linked dispute metadata under source RLS, suppressed current lifetime inventory, typed UI/BFF contracts and an index-only migration. Test commit 7b6d088 adds three Spring endpoint/privacy regressions, a read-only BFF test, browser checks and index catalog/reconciliation coverage. No original source policy, permission grant, booking/payment/enforcement contract or test assertion was weakened. See the consolidated gap review for all remaining requirements and owner decisions.
