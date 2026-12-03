# Castly — M7.3 and M7.4 Remaining Implementation Closure

Continue the existing implementation.

Branch:
feat/m7.3-m7.4-marketplace-operations-analytics

Worktree:
/workspace/castly-m7-3-4

Inspect the current HEAD and preserve all completed work.

The previously approved M7.3/M7.4 specification, business policies, security requirements and acceptance criteria remain applicable.

Do not restart the project or duplicate completed functionality.

This is an implementation task, not another gap-analysis task.

Complete the following remaining work in the same development cycle.

## 1. Complete billing operations

Implement the remaining dedicated billing reconciliation functionality.

### Processing ledger

Record minimized operational facts for:

- Purchase verification attempts.
- Successful verification.
- Failed verification.
- Retryable failures.
- Terminal failures.
- RTDN event receipt and processing.
- Duplicate events.
- Reconciliation outcomes.
- Verified subscription replacement.
- Verified renewal.
- Verified revocation and refund observations.

Use safe provider identifiers or derived identifiers.

Do not expose raw purchase tokens, provider credentials or sensitive payment information.

### Duplicate-event handling

Implement:

- Durable idempotency.
- Concurrent duplicate protection.
- Safe retry handling.
- Out-of-order event handling.
- Transactional processing outcomes.
- Recovery following partial failure.

Do not apply subscription or entitlement changes twice.

### Reconciliation workspace

Complete:

- Billing issue directory.
- Status and age filters.
- Issue details.
- Assignment.
- Investigation notes.
- Related subscription records.
- Resolution history.
- Operational counters.
- Permission-aware drill-downs.

Do not introduce arbitrary entitlement overrides, unrestricted provider replay or manual refund authority.

### Membership provenance

Complete explicit membership classification using verified source facts:

- PAID_VERIFIED
- YEAR_ONE_PROMOTIONAL
- COMPLIMENTARY
- TRIAL
- LEGACY
- UNKNOWN

Preserve existing entitlement eligibility.

Do not infer paid membership from active access.

Do not invent historical financial facts.

## 2. Complete trust and safety investigations

Extend the existing investigation workspace with source adapters for:

- Privileged-access denials.
- Booking misconduct.
- Verification inconsistencies.
- Billing anomalies.
- Account compromise reports.
- Account restriction history.

Implement:

- Source-specific authorization.
- Reliable source references.
- Bounded correlated-record views.
- Investigation timelines.
- Related case navigation.
- Duplicate investigation detection where reliable identifiers exist.
- Clear source provenance.
- Fact, allegation and administrative finding classifications.

Do not treat an allegation as verified misconduct.

Do not introduce automated punishment, opaque fraud scores or invasive tracking.

Reuse M7.2 account enforcement.

Preserve confidential notes, recent MFA, reviewer rosters and immutable audit controls.

## 3. Complete operational overview

Preserve existing booking and support counters.

Add the remaining operational indicators:

- Active account restrictions.
- Temporary suspensions.
- Permanent suspensions.
- Pending appeals.
- Overdue appeals.
- Pending permanent enforcement approvals.
- Billing verification failures.
- RTDN processing failures.
- Unresolved reconciliation issues.
- Oldest unresolved billing issue.
- Investigation workload.
- Relevant operational alerts.

Implement permission-aware drill-downs.

Distinguish exact totals from bounded previews.

Use indexed projections or maintained counters.

Do not perform unrestricted interactive full-table scans.

Unavailable metrics must remain explicitly unavailable rather than returning fabricated zero values.

## 4. Complete retention and privacy infrastructure

Preserve the implemented support-content redaction functionality.

Complete the remaining approved local retention policy:

- Anonymized analytics aggregates: 24 months.
- Administrative audit metadata: three years, subject to legal and statutory requirements.
- Existing support and investigation content policies.
- Legal-hold protections.
- Financial record exclusions.

Implement:

- Retention eligibility calculations.
- Bounded retirement batches.
- Dry-run previews.
- Versioned retention policies.
- Legal-hold exclusion.
- Checkpointing.
- Idempotent execution.
- Failure recovery.
- Auditable retirement summaries.
- Dedicated least-privilege execution identity where necessary.

Distinguish genuinely anonymized aggregates from pseudonymous subject-level records.

Do not treat pseudonymous records as anonymous.

Preserve existing append-only audit integrity.

Do not grant ordinary administrators unrestricted audit DELETE access.

If audit retirement requires a new archival mechanism, implement a narrowly authorized and verifiable archival contract without weakening existing tamper-evidence guarantees.

Production retention execution remains disabled pending legal/privacy approval.

No historical migration modifications.

## 5. Complete executive and growth analytics

Complete the remaining executive KPIs:

- Total registered accounts.
- Client inventory.
- Talent inventory.
- Unique effectively verified talent.
- Published talent.
- Active access inventory.
- Verified paying subscribers where supported.
- Complimentary memberships.
- Promotional memberships.
- Account activation.
- Registration growth.
- Activation conversion.
- Previous-period comparisons.

Unique effectively verified talent must count eligible distinct talent accounts, not verification requests.

Use current effective verification semantics, including expiry and revocation.

Complete activation funnel reporting using documented, reliable lifecycle facts.

Distinguish historical period metrics from current inventory.

Do not reconstruct unavailable historical events.

Provide metric definitions, source provenance, freshness and availability.

Complete executive and growth dashboard presentation.

## 6. Complete marketplace analytics

Preserve the implemented:

- Request-cohort rates.
- Booking timing calculations.
- Category and region reporting.
- Repeat-booking calculations.

Complete:

- Supply-demand indicators.
- Talent supply by category.
- Booking demand by category.
- Permitted regional supply-demand comparisons.
- Talent booking frequency.
- Remaining funnel presentation.
- Accessible chart and table alternatives.
- Prior-period comparisons.
- Edge-case coverage.

Define supply-demand indicators explicitly.

For example, requests per eligible published talent may be presented as a demand-intensity indicator when numerator and denominator share compatible category, geography and reporting semantics.

Do not describe that ratio as actual availability or market shortage unless supporting availability data exists.

Handle:

- Zero denominators.
- Empty categories.
- Suppressed cells.
- Immature cohorts.
- Missing historical timestamps.
- Category changes.
- Account restrictions.
- Deleted records.
- Incomplete observation windows.

Booking value must remain separate from Castly subscription revenue.

## 7. Complete subscription analytics

Implement remaining membership lifecycle cohorts:

- New membership.
- Active membership.
- Renewal.
- Replacement.
- Expiration.
- Cancellation.
- Revocation.
- Complimentary membership.
- Promotional membership.
- Verified paid membership.

Complete supported:

- Paid subscriber churn.
- Subscription retention.
- Free-to-paid conversion.
- Promotional-to-paid conversion.
- Renewal rates.
- Plan distribution.

Define eligibility, observation windows and denominators.

Distinguish cancellation of automatic renewal from actual expiration of paid access.

Avoid counting subscription replacements as unrelated new subscribers.

Use verified relationships between lifecycle records.

Preserve separate currencies and exact monetary arithmetic.

Financial metrics unsupported by actual verified source facts must remain UNAVAILABLE.

The previously accepted financial-data limitations remain valid.

Do not activate Google Play or fabricate financial records.

## 8. Complete trust and operational analytics

Use recorded lifecycle transitions and approved SLA semantics to complete:

- Verification processing duration.
- Moderation processing duration.
- Dispute resolution duration.
- Support first-response duration.
- Support resolution duration.
- SLA compliance.
- Overdue case trends.
- Restriction trends.
- Appeal outcomes.
- Overdue appeal trends.
- Billing issue trends.
- Investigation workload and resolution trends.

Distinguish completed cases from open cases.

Do not calculate resolution time using an arbitrary current timestamp for unresolved cases.

Use approved pause and reopening semantics.

Preserve accumulated SLA time across assignments and status changes.

Provide aggregate views, charts and accessible tables.

Apply existing privacy suppression rules.

## 9. Complete all 12 dedicated report templates

Implement and validate:

1. User growth.
2. Talent growth.
3. Booking performance.
4. Subscription performance.
5. Verified financial metrics.
6. Verification operations.
7. Moderation operations.
8. Dispute operations.
9. Support operations.
10. Restrictions and appeals.
11. Operational health.
12. Engagement and retention.

Each report must have:

- Explicit report identifier.
- Documented schema.
- Date-range semantics.
- Applicable filters.
- Metric definitions.
- Source provenance.
- Availability indicators.
- Permission requirements.
- Privacy suppression.
- CSV export.
- Immutable export audit.

Reuse existing export infrastructure.

Preserve recent MFA, bounded row and byte limits, formula-injection protection and safe filenames.

Do not expose private messages, confidential notes, identity documents, raw purchase tokens or unrestricted personal data.

Test all 12 report templates independently.

A generic family export is not sufficient to mark a dedicated report complete.

## 10. Complete aggregate consistency and recovery

Implement the remaining recovery infrastructure for transactional analytics projections.

Required functionality:

- Versioned aggregate definitions.
- Bounded source-to-projection consistency checks.
- Drift detection.
- Dry-run repair.
- Checkpointed rebuild.
- Idempotent reconciliation.
- Partial failure recovery.
- Restart from checkpoint.
- Concurrent source-write handling.
- Late-event handling.
- Consent withdrawal propagation.
- Account deletion propagation.
- Operational telemetry.
- Auditable recovery outcomes.

Prevent lost updates while rebuilding aggregates.

Ensure reconciliation cannot restore withdrawn or deleted personal activity.

Use bounded transactions and restricted database identities.

Do not run unrestricted rebuilds on interactive request paths.

Do not introduce an unnecessary worker if existing synchronous architecture is sufficient.

Any scheduled repair or refresh execution must remain disabled by default.

Test deliberately corrupted synthetic projections, concurrent source changes, duplicate repair requests and interrupted rebuilds.

## 11. Final admin and mobile UI completion

Complete all remaining pages and presentation gaps associated with the above functionality.

Preserve existing Castly design tokens and components.

Include:

- Billing reconciliation workspace.
- Membership provenance.
- Investigation source views.
- Operational indicators.
- Executive KPI cards.
- Marketplace supply-demand views.
- Subscription lifecycle charts.
- Trust and SLA analytics.
- All 12 report templates.
- Authorized retention and recovery status views.

Provide loading, empty, denied, unavailable, stale, conflict and error states.

Maintain responsive layouts and accessible chart alternatives.

Do not redesign unrelated screens.

Do not introduce arbitrary privileged maintenance controls through the dashboard.

## 12. Final-schema performance validation

Run representative synthetic mixed-entity benchmarks using the final schema.

Target tiers:

- 10,000 accounts.
- 100,000 accounts.
- 1 million accounts where resources permit.

Include representative bookings, subscriptions, support cases, disputes, reports, activity events and analytics projections.

Measure:

- Directory latency.
- Dashboard API latency.
- Concurrent read/write throughput.
- Billing ledger overhead.
- Aggregate update overhead.
- Export latency.
- Reconciliation duration.
- Rebuild duration.
- Retention batch duration.
- Connection pool utilization.
- Database lock contention.
- CPU and memory consumption.
- Database size.
- Query plans.

Investigate shared aggregate-counter contention.

Optimize only where measurements justify changes.

Record sample counts and benchmark configuration.

Do not claim reliable p99 results from insufficient samples.

Do not claim million-user production capacity from one million synthetic database rows.

Report unexecuted tiers honestly.

## 13. Full regression and security validation

Run the complete final validation suites:

- Fresh-schema Maven clean verify.
- Reconciled-schema Maven clean verify.
- Java coverage.
- SQL security tests.
- SQL reconciliation tests.
- Admin TypeScript.
- Admin lint and formatting.
- Admin unit and security tests.
- Admin production build.
- Real BFF/Spring/PostgreSQL browser integration.
- Admin accessibility and responsive checks.
- Mobile TypeScript and lint.
- Mobile unit and component tests.
- Connected mobile HTTP fixture.
- Real Spring mobile workflows.
- Expo web exports.
- Dependency security audits.
- Historical migration integrity.
- Git diff checks.

Run database-resetting fixtures sequentially.

Add dedicated tests for all new functionality.

Recheck the previously reported mobile dependency advisories and report their current status.

Do not assume that earlier dependency findings are resolved without evidence.

Do not apply incompatible forced dependency upgrades.

No failing, skipped or unexecuted tests may be reported as passing.

## 14. Final blocker closure

Update the complete B1–B23 blocker register.

For every blocker provide:

- Previous status.
- Implemented resolution.
- Changed files.
- Test evidence.
- Remaining limitations.
- Final status.

Use the following classifications:

- CLOSED
- PARTIAL
- BLOCKED_BY_SECURITY
- BLOCKED_BY_OWNER_POLICY
- UNAVAILABLE_SOURCE_DATA
- DEFERRED_TO_PHASE_8

Do not classify unfinished local engineering work as Phase 8 merely to mark Phase 7 complete.

Previously accepted unavailable financial and historical facts are not blockers when the relevant local contracts, calculations, privacy controls and unavailable states are implemented correctly.

## 15. Final delivery artifacts

Provide:

1. Exact final local commit SHA.
2. Exact branch and worktree.
3. Clean working-tree confirmation.
4. M7.3 completion matrix.
5. M7.4 completion matrix.
6. B1–B23 closure register.
7. Updated API contracts.
8. RBAC permission matrix.
9. Metric dictionary.
10. Financial availability matrix.
11. Retention and recovery documentation.
12. Migration order and SHA-256 hashes.
13. Complete regression results.
14. Dependency security findings.
15. Final-schema benchmark results.
16. Updated screenshot gallery.
17. Screenshot manifest.
18. Sanitized review ZIP.
19. Git review bundle.
20. External release-metadata.json.
21. Complete Windows PowerShell validation instructions.
22. Remaining Phase 8 production readiness gates.

Provide substantive results directly in the delivery response.

Do not provide only relative document links.

## 16. Execution and completion rules

Continue implementation from the current checkpoint.

Complete the remaining technical work in dependency order.

Use incremental commits and maintain a persistent execution checklist so that subsequent sessions can resume without repeating completed work.

Do not stop for another routine planning checkpoint.

If an execution limit is reached, commit the completed local work, record the exact remaining tasks and resume from that checkpoint in the next session.

If a genuine security or business-policy conflict arises, isolate the affected functionality and continue independent work.

Do not mark either milestone complete until its mandatory local requirements are satisfied.

## 17. Restrictions

Do not:

- Publish or merge branches.
- Force-push.
- Modify hosted Supabase.
- Modify Render.
- Deploy Expo or admin builds.
- Run hosted SQL.
- Modify historical migrations.
- Enable production feature flags.
- Activate production workers.
- Send real notifications.
- Initiate real billing transactions or refunds.
- Weaken RLS, MFA, reviewer rosters or consent.
- Change approved M7.2 enforcement policies.
- Fabricate financial data.
- Fabricate validation results.
- Start Phase 8.

Use disposable local infrastructure and synthetic fixtures only.

Stop at the final local acceptance checkpoint before publication, merging or deployment.