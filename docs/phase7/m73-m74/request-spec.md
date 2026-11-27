# Castly — Complete Phase 7: M7.3 Marketplace Operations and M7.4 Analytics & Reporting

## 1. Project context

Castly is a subscription-based talent marketplace connecting clients with influencers, models, actors, UGC creators and other professional talent.

Existing technology stack:

- Java 21 and Spring Boot backend
- PostgreSQL and Supabase
- Supabase Auth and Storage
- React Native and Expo mobile application
- Next.js App Router, TypeScript and Tailwind CSS admin dashboard
- Google Play Billing
- Render backend hosting
- Existing engagement and notification workers

M7.1 Admin Authentication and RBAC and M7.2 User and Talent Management have been implemented. The owner confirms that M7.2 has been merged.

Implement M7.3 and M7.4 together in this development cycle.

The objective is to complete Phase 7 functional development with enterprise-grade security, maintainability, operational visibility and architecture designed for millions of registered users.

Do not claim production readiness or measured million-user capacity without evidence.

---

## 2. Repository preparation

Before writing code:

1. Fetch all remote branches explicitly.
2. Identify the exact merged M7.2 commit and destination branch.
3. Verify that the merged branch contains:
   - Phase 6 concurrency fixes.
   - Phase 6 worker security hardening.
   - M7.1 authentication, MFA, RBAC and audit controls.
   - M7.2 directory, verification, restrictions and appeals.
4. Inspect all existing worktrees and preserve unrelated changes.
5. Create an isolated worktree and branch:

`feat/m7.3-m7.4-marketplace-operations-analytics`

6. Record the exact base commit.
7. Review existing architecture, migrations, API contracts, feature flags, permissions, frontend components and test suites.
8. Produce a gap analysis before implementation.

Do not duplicate functionality already implemented in earlier phases.

Maintain separate logical commits for M7.3, M7.4 and their integration tests.

Do not stop for routine approval between the two milestones. Continue through both unless an unresolved business policy, security issue or destructive operation requires owner input.

---

# PART A — M7.3 MARKETPLACE OPERATIONS

## 3. Marketplace operations dashboard

Create a centralized operations dashboard displaying:

- Pending booking requests.
- Accepted and ongoing bookings.
- Upcoming bookings.
- Completed and cancelled bookings.
- Open disputes.
- Pending moderation reports.
- Unassigned support cases.
- Overdue cases.
- Pending subscription reconciliation issues.
- Account restriction and appeal summaries.
- Notification delivery failures.
- Operational alerts.

Each widget must have permission-aware drill-down navigation.

Use bounded queries and operational read models rather than unrestricted source-table scans.

## 4. Booking management

Implement a comprehensive admin booking directory.

Features:

- Booking reference search.
- Client and talent references.
- Booking category.
- Booking status.
- Booking creation and scheduled date filters.
- Cancellation reason filters.
- Dispute and escalation indicators.
- Account restriction indicators.
- Indexed keyset pagination.
- Booking detail page.
- Booking lifecycle timeline.
- Participant summaries.
- Associated support cases.
- Associated disputes.
- Administrative notes and escalation history.

Preserve existing booking lifecycle and participant authorization.

Administrators must not:

- Impersonate participants.
- Arbitrarily modify booking status.
- Force completion without required participant attestations.
- Change agreed booking amounts.
- Delete legitimate booking history.
- Override account restrictions.
- Fabricate payments or refunds.

Administrative assistance must use existing authorized transition and dispute mechanisms.

Any exceptional transition not supported by existing policy requires explicit owner approval.

## 5. Dispute management

Reuse existing Phase 4 dispute and evidence mechanisms.

Implement:

- Dispute directory.
- Status, priority, category and age filters.
- Assigned reviewer.
- Case assignment and reassignment.
- Dispute details.
- Participant statements.
- Evidence review.
- Case activity timeline.
- Internal investigation notes.
- User-visible responses.
- Escalation management.
- Resolution workflows.
- Existing appeal workflows.
- Overdue dispute monitoring.

Preserve:

- Existing reviewer rosters.
- Evidence ownership and consent.
- Existing dispute state machines.
- Existing appeal deadlines.
- Recent MFA requirements.
- Immutable decision history.
- Participant privacy.

Use optimistic concurrency and transactionally guarded transitions.

Do not invent financial settlements, compensation, refund authority or dispute outcomes.

## 6. Content moderation

Implement moderation queues for existing supported reports involving:

- Talent profiles.
- Portfolio content.
- Misleading profile information.
- Impersonation.
- Spam.
- Harassment.
- Prohibited content.
- Other supported marketplace reports.

Features:

- Report directory.
- Report grouping where supported by reliable identifiers.
- Severity and status filters.
- Reviewer assignment.
- Evidence inspection.
- Moderation history.
- Decision reasons.
- Escalation to account enforcement.
- User-visible outcome.
- Confidential internal notes.

Reuse M7.2 account enforcement for account-level actions.

Do not create a parallel suspension system.

Evidence previews must preserve existing roster, consent, recent MFA, short-lived signed URL and audit requirements.

AI-generated or automated signals must not independently trigger punitive actions.

## 7. Customer support and case management

Build a unified operational case-management module.

Support cases may reference:

- Users.
- Talent profiles.
- Bookings.
- Verification requests.
- Account restrictions.
- Appeals.
- Subscription issues.
- Disputes.
- Moderation reports.

Implement:

- Unique case reference.
- Case category.
- Priority.
- Assigned administrator.
- Assignment history.
- Case status.
- Internal notes.
- User-visible responses where existing communication contracts permit.
- Escalation.
- SLA tracking.
- Resolution history.
- Case reopening.
- Related entity navigation.

Proposed operational states:

- OPEN
- ASSIGNED
- IN_PROGRESS
- WAITING_FOR_USER
- ESCALATED
- RESOLVED
- CLOSED

Use an explicit, validated transition matrix.

Support configurable operational SLA targets. If no approved targets exist, leave them unconfigured rather than inventing contractual deadlines.

Do not automatically reject cases or impose account penalties when an SLA expires.

## 8. Subscription and billing operations

Castly uses a subscription-based business model, not a booking commission model.

Implement:

- Subscription directory.
- Product and plan details.
- Verified subscription status.
- Entitlement status.
- Expiry and renewal information.
- Cancellation information.
- Billing verification failures.
- Google Play RTDN processing status.
- Duplicate event detection.
- Reconciliation issues.
- Refund and revocation status where supported by verified provider records.
- Promotional and complimentary membership visibility.
- Year-one promotional membership tracking where source records support it.
- Subscription lifecycle timeline.

Clearly distinguish:

- Paid subscriptions.
- Complimentary memberships.
- Promotional entitlements.
- Legacy access.
- Expired subscriptions.
- Cancelled renewal.
- Refunded or revoked purchases.

Never expose raw purchase tokens, credentials, payment secrets or provider authentication material.

Do not fabricate transaction amounts, manually grant paid entitlements, initiate refunds or override provider-verified subscription facts.

## 9. Fraud and trust-and-safety operations

Build a manual investigation workspace using trusted existing signals.

Potential signals:

- Repeated privileged-access denials.
- Repeated booking misconduct.
- Existing verified moderation reports.
- Verification inconsistencies.
- Account restriction history.
- Duplicate billing events.
- Existing account compromise reports.

Implement:

- Signal type.
- Source reference.
- Timestamp.
- Review status.
- Assigned investigator.
- Investigation notes.
- Related cases.
- Escalation.
- Resolution history.

Distinguish verified facts from unverified allegations.

Do not invent device fingerprints, IP intelligence, fraud probabilities or behavioral data that Castly does not collect.

Do not introduce automated account punishment or opaque risk scoring.

## 10. Operational monitoring

Create an operational health dashboard covering available application-owned metrics:

- Engagement queue backlog.
- Oldest pending job age.
- Retry backlog.
- Failed jobs.
- Dead-letter jobs.
- Uncertain delivery outcomes.
- Scheduler failures.
- Billing notification processing failures.
- Reconciliation backlog.
- Database connectivity health.
- API health.
- Available API error-rate and latency aggregates.
- Overdue support and dispute cases.

Reuse existing Spring Boot Actuator and Micrometer capabilities where appropriate.

Do not expose raw environment variables, heap dumps, unrestricted Actuator endpoints, stack traces or credentials through the admin dashboard.

Do not provide arbitrary job replay, SQL execution or notification-send controls.

Unavailable metrics must display UNAVAILABLE rather than fabricated zero values.

---

# PART B — M7.4 ANALYTICS AND REPORTING

## 11. Executive analytics dashboard

Build a professional executive dashboard with:

- Total registered accounts.
- Total clients.
- Total talent accounts.
- Active users.
- New registrations.
- Verified talent.
- Published talent profiles.
- Active subscriptions.
- Paying subscribers.
- Complimentary memberships.
- Booking volume.
- Booking conversion.
- Booking completion rate.
- Cancellation rate.
- Dispute rate.
- Subscription retention.
- Revenue metrics supported by verified financial records.

Support:

- Today.
- Last seven days.
- Last 30 days.
- Last 90 days.
- Month to date.
- Year to date.
- Custom bounded date range.
- Previous-period comparison.

Define time-zone and reporting-period semantics consistently.

Store timestamps in UTC and make the reporting time zone explicit.

Display metric definitions, data freshness, reporting period and source provenance.

## 12. User growth analytics

Implement:

- Daily, weekly and monthly registrations.
- Client versus talent growth.
- Verified versus unverified talent.
- Published versus unpublished profiles.
- Account activation funnel.
- Account restriction trends.
- Registration cohort analysis.
- DAU, WAU and MAU where reliable activity data exists.
- User retention cohorts where sufficient data exists.

Do not treat registrations, JWT refreshes, background worker activity or notification delivery as active-user activity.

Define a reliable qualifying activity contract.

If existing events are insufficient, introduce privacy-minimized forward-only analytics instrumentation.

Do not fabricate historical events.

## 13. Marketplace analytics

Implement:

- Booking requests by period.
- Accepted bookings.
- Completed bookings.
- Rejected bookings.
- Cancelled bookings.
- Booking acceptance rate.
- Booking completion rate.
- Booking cancellation rate.
- Average booking response time.
- Time to booking acceptance.
- Booking trends by category.
- Marketplace demand by region where permitted.
- Talent supply by category.
- Client repeat-booking rate.
- Talent booking frequency.
- Booking funnel visualization.
- Supply-demand imbalance indicators.

Use explicit denominator definitions and cohort semantics.

Do not calculate conversion by dividing unrelated period totals.

Distinguish requested, accepted, scheduled and completed booking cohorts.

Booking value is not Castly revenue.

If reliable booking value exists, label it separately as marketplace booking value or GMV with its limitations.

## 14. Revenue and subscription analytics

Build a subscription-focused financial dashboard.

Metrics:

- Active paying subscribers.
- New paid subscriptions.
- Subscription renewals.
- Subscription cancellations.
- Subscription expirations.
- Paid subscriber churn.
- Free-to-paid conversion.
- Complimentary membership usage.
- Promotional membership conversion.
- Subscription plan distribution.
- Average revenue per paying subscriber.
- Monthly recurring revenue.
- Annualized recurring revenue.
- Gross verified subscription sales.
- Verified refunds.
- Net sales where the required financial facts exist.

Financial rules:

1. Use verified provider and purchase records.
2. Never derive settled revenue solely from entitlement status.
3. Exclude complimentary memberships from paid subscriber metrics.
4. Separate recurring revenue estimates from realized revenue.
5. Distinguish gross sales, taxes, platform fees, refunds and actual settlement.
6. Never assume a Google Play commission percentage.
7. Use exact decimal or integer minor-unit arithmetic.
8. Never aggregate different currencies without an approved conversion methodology.
9. If settlement or fee data is unavailable, show the metric as unavailable.
10. Clearly label estimated, verified and incomplete metrics.

Create a metric dictionary documenting formulas, sources, exclusions and limitations.

## 15. Engagement and retention analytics

Reuse Phase 6 consented engagement data and minimum-cell privacy safeguards.

Implement where supported:

- Active-user trends.
- Returning users.
- Retention cohorts.
- Engagement frequency.
- Notification delivery rate.
- Notification failure rate.
- Notification opt-out rate.
- Recommendation engagement.
- Booking-related engagement.
- User inactivity trends.

Respect consent and purpose limitations.

Do not expose individual behavioral tracking through aggregate analytics.

Do not introduce invasive tracking, message-content analysis or sensitive personal profiling.

## 16. Trust and operational analytics

Implement:

- Verification approval and rejection trends.
- Verification processing time.
- Open moderation reports.
- Dispute volumes.
- Dispute resolution time.
- Support case volumes.
- Support case resolution time.
- SLA compliance where configured.
- Account restriction trends.
- Appeal outcomes.
- Overdue appeal counts.
- Billing reconciliation issues.
- Notification queue health.

Use clearly defined reporting cohorts and distinguish unresolved cases from resolved cases.

Apply minimum-cell suppression and other existing privacy safeguards to sensitive breakdowns.

## 17. Reports and exports

Implement permission-aware reports for:

- User growth.
- Talent growth.
- Booking performance.
- Subscription performance.
- Verified revenue.
- Verification operations.
- Moderation operations.
- Dispute operations.
- Support operations.
- Account restrictions and appeals.
- Operational health.

Support CSV export with:

- Explicit export permission.
- Recent MFA for sensitive exports.
- Bounded date ranges.
- Maximum row limits.
- Streaming or bounded asynchronous generation.
- CSV formula-injection protection.
- Safe filenames.
- Short-lived access where files are generated.
- Export expiry.
- Export audit history.
- Data minimization.

Do not export raw tokens, identity documents, private messages, confidential investigation notes or unrestricted personal data.

Prevent exports from bypassing normal report permissions and privacy suppression.

---

# PART C — ARCHITECTURE, SECURITY AND SCALABILITY

## 18. Backend architecture

Keep Spring Boot as the authoritative business and analytics API.

Follow existing package conventions and separation of responsibilities.

Suggested logical modules:

- Marketplace operations.
- Booking oversight.
- Case management.
- Moderation operations.
- Dispute operations.
- Billing operations.
- Trust and safety.
- Analytics.
- Reporting.
- Operational monitoring.

Reuse existing services and contracts where possible.

Do not introduce microservices, Kafka, Redis or additional infrastructure merely for architectural complexity.

Introduce new dependencies only when justified by measurable requirements.

Next.js remains a secure BFF and presentation layer, not a parallel business backend.

## 19. Database architecture

Use forward-only migrations.

Prefer purpose-limited operational projections and aggregate tables for high-volume analytics.

Implement where justified:

- Daily metric aggregates.
- Incremental refresh checkpoints.
- Idempotent aggregation.
- Late-arriving event reconciliation.
- Bounded backfill.
- Aggregation versioning.
- Source-to-aggregate reconciliation.
- Indexed reporting dimensions.
- Retention and deletion handling.

Avoid:

- OFFSET pagination.
- Unbounded COUNT queries.
- Full-table scans on interactive request paths.
- Repeated large joins for dashboard widgets.
- Unbounded historical exports.
- N+1 database queries.
- Unnecessary duplication of personal data.

Use indexed keyset pagination for operational directories.

Evaluate whether partitioning is justified by representative workload evidence.

Any analytics refresh worker must have:

- A dedicated least-privilege execution identity.
- Bounded batches.
- Checkpointing.
- Idempotency.
- Concurrency protection.
- Failure recovery.
- Operational metrics.
- Disabled-by-default configuration.

Do not reuse privileged database-owner credentials.

## 20. RBAC and authorization

Extend the existing M7.1 permission model with narrowly scoped permissions where required.

Potential permissions:

- bookings.read
- bookings.escalate
- disputes.read
- disputes.assign
- disputes.resolve
- moderation.read
- moderation.review
- support.read
- support.assign
- support.resolve
- subscriptions.read
- billing.reconcile
- trust.investigate
- analytics.read
- finance.read
- reports.export
- operations.read

Inspect and reuse existing permission identifiers before introducing new ones.

Enforce permissions in Spring Boot and database authorization, not just frontend navigation.

Preserve:

- JWT signature, issuer, audience and expiry validation.
- Admin session version binding.
- AAL2 and TOTP requirements.
- Recent MFA.
- Reviewer roster requirements.
- Account restriction enforcement.
- Existing dual-approval rules.
- Immutable audit logging.
- RLS.
- Transaction-local actor identity.
- Existing cookie and CSRF protections.

Do not grant broad table access, BYPASSRLS, service-role credentials or unrestricted auth-schema access.

Separate finance analytics from ordinary marketplace analytics.

## 21. Feature flags

Follow existing Castly configuration conventions.

Introduce separate disabled-by-default flags where needed for:

- Marketplace operations.
- Analytics.
- Reporting exports.
- Analytics aggregation workers.

Existing enforcement and privacy controls must remain effective when new admin modules are disabled.

No hosted flags may be enabled.

---

# PART D — ADMIN DASHBOARD UI/UX

## 22. Dashboard design

Continue the existing Castly admin design system.

Do not redesign completed M7.1 and M7.2 pages.

Extend the sidebar with permission-aware navigation:

Overview

Marketplace:
- Bookings
- Disputes
- Moderation

Users and Trust:
- Users
- Talent
- Verification
- Restrictions
- Appeals
- Investigations

Operations:
- Support cases
- Subscriptions
- Billing reconciliation
- System health

Analytics:
- Executive overview
- User growth
- Marketplace
- Revenue and subscriptions
- Engagement
- Trust and operations

Reports:
- Report generation
- Export history

Administration:
- Administrators
- Roles
- Audit logs

Implement:

- Responsive layouts.
- KPI cards.
- Time-series charts.
- Conversion funnels.
- Cohort tables.
- Category comparisons.
- Status distributions.
- Accessible data tables.
- Search and filter panels.
- Drill-down navigation.
- Loading skeletons.
- Empty states.
- Permission-denied states.
- Error and retry states.
- Stale-data indicators.
- Confirmation dialogs for sensitive actions.

Use existing components and chart dependencies where practical.

Charts must have accessible labels and meaningful text or table alternatives.

Do not use hardcoded demonstration metrics in connected application mode.

---

# PART E — TESTING AND ACCEPTANCE

## 23. Backend and database testing

Add comprehensive positive and negative tests covering:

- Every new API.
- Permission combinations.
- Invalid and stale admin sessions.
- Missing and stale MFA.
- Reviewer roster enforcement.
- Unauthorized cross-account access.
- Booking participant boundaries.
- Case assignment concurrency.
- Stale case transitions.
- Duplicate requests.
- Immutable audit history.
- Confidential note isolation.
- Evidence access.
- Billing data privacy.
- Revenue formula correctness.
- Currency separation.
- Complimentary membership exclusion.
- Aggregate accuracy.
- Duplicate and late-arriving events.
- Analytics refresh recovery.
- Export authorization.
- CSV injection prevention.
- Direct SQL and RLS bypass attempts.
- Disabled feature flags.
- Existing account restrictions.
- Existing Phase 6 worker security.

Preserve all inherited tests.

Run complete fresh-schema and reconciled-schema Maven verification.

Run complete SQL security and reconciliation suites.

## 24. Frontend testing

Run:

- Admin TypeScript checks.
- Admin lint.
- Admin formatting checks.
- Admin unit tests.
- Admin security coverage.
- Admin production build.
- Real BFF/Spring/PostgreSQL browser integration.
- Permission-aware navigation tests.
- Analytics metric rendering tests.
- Export authorization tests.
- Accessibility checks.
- Responsive UI checks.
- Root/mobile TypeScript and lint.
- Mobile unit and component regression tests.
- Relevant connected mobile integration tests.

Test realistic loading, empty, denied, unavailable, conflict and error scenarios.

Generate screenshots for all new primary admin pages at desktop and representative mobile widths.

## 25. Performance validation

Use isolated synthetic datasets.

Target dataset tiers:

- 10,000 accounts.
- 100,000 accounts.
- 1 million accounts where local resources permit.

Include representative booking, subscription, dispute, support and analytics records.

Measure:

- Directory query execution.
- Dashboard API response times.
- Aggregate refresh duration.
- Database query plans.
- Index utilization.
- Concurrent reads and writes.
- Connection pool utilization.
- Export generation.
- Lock contention.
- Memory consumption.

Capture EXPLAIN ANALYZE evidence for critical queries.

Report p50, p95 and p99 latency only when supported by sufficient repeated measurements.

Distinguish architectural scalability from measured capacity.

Do not fabricate results for dataset tiers that cannot be executed.

## 26. Security review

Perform a focused review for:

- Broken access control.
- IDOR.
- SQL injection.
- XSS.
- CSRF.
- Sensitive data exposure.
- Privilege escalation.
- Insecure exports.
- Unrestricted resource consumption.
- Race conditions.
- Financial metric manipulation.
- Analytics privacy leakage.
- Dependency vulnerabilities.

Document findings, severity, remediation and remaining risk.

Do not silently suppress failing tests or accept vulnerabilities.

---

# PART F — DELIVERY REQUIREMENTS

## 27. Implementation sequence

Execute the following sequence within the same development cycle:

Stage 1: Repository inspection and architecture gap analysis.

Stage 2: M7.3 operational database contracts, APIs and permissions.

Stage 3: M7.3 admin pages and integration tests.

Stage 4: M7.4 metric dictionary, aggregation architecture and reporting APIs.

Stage 5: M7.4 dashboards, charts and export functionality.

Stage 6: Combined security, performance and regression validation.

Stage 7: Final documentation, screenshots and review checkpoint.

Complete both milestones without stopping between stages for routine approval.

If an unresolved business policy blocks one feature, document it and continue independently implementable work.

Never invent financial, moderation, privacy or dispute policies.

## 28. Required deliverables

Provide:

1. Exact base commit and final local commit SHA.
2. Branch and worktree details.
3. M7.3 completion matrix.
4. M7.4 completion matrix.
5. Architecture diagrams.
6. Complete changed-file inventory.
7. Database migration files and SHA-256 hashes.
8. Migration ordering and hosted prerequisites.
9. API endpoint documentation.
10. RBAC permission matrix.
11. Operational state transition matrices.
12. Analytics metric dictionary.
13. Financial calculation definitions.
14. Data source and freshness matrix.
15. Security review findings.
16. Complete test results.
17. Performance benchmarks and query plans.
18. Admin dashboard screenshot gallery.
19. Review ZIP containing sanitized validation artifacts.
20. Exact Windows PowerShell reproduction commands.
21. Remaining production readiness blockers.
22. Phase 8 recommended execution plan.

## 29. Non-negotiable restrictions

Do not:

- Modify historical migrations.
- Modify hosted Supabase.
- Modify Render configuration.
- Deploy Expo or admin builds.
- Enable production feature flags.
- Enable Phase 6 production workers.
- Send real notifications.
- Initiate real billing transactions or refunds.
- Change existing account enforcement policies.
- Weaken authorization, privacy or RLS.
- Push or merge branches.
- Force-push or overwrite unrelated work.
- Start Phase 8 implementation.
- Claim production readiness based solely on local tests.

Use only isolated local infrastructure and synthetic data.

## 30. Definition of done

M7.3 and M7.4 are locally complete only when:

- All approved functional requirements are implemented.
- All security and permission boundaries are tested.
- Existing Phase 6, M7.1 and M7.2 behavior remains intact.
- Financial metrics have documented, verified data semantics.
- Unsupported metrics are explicitly marked unavailable.
- Database and API performance evidence is recorded.
- Admin production build passes.
- Backend fresh and reconciled tests pass.
- SQL and reconciliation suites pass.
- Browser integration tests pass.
- Mobile regressions pass.
- Historical migrations remain unchanged.
- Remaining blockers are explicitly documented.

If mandatory requirements remain blocked, report partial completion rather than marking the milestone complete.

Stop at the combined M7.3 and M7.4 local review checkpoint.

Do not publish, merge or deploy without explicit owner approval.