// Explicit synthetic component fixtures only; no server, provider or database connection.
import { renderToStaticMarkup } from 'react-dom/server';
import { OperationalHealth } from '../../src/components/OperationalHealth';
import { LifecycleTiming, SubscriptionLifecycle } from '../../src/components/Phase7AnalyticsPanels';
import type {
  LifecycleTimingReport,
  OperationalHealthReport,
  SubscriptionLifecycleReport,
} from '../../src/lib/phase7-final';
import { RecoveryFacts, ArchiveFacts } from '../../src/components/MaintenanceFacts';
const scenario = process.argv[2];
const metric = {
  status: 'UNAVAILABLE' as const,
  value: null,
  definition: 'Actual required source facts are absent',
  reason: 'Unknown is not zero',
};
if (scenario === 'financial') {
  const value: SubscriptionLifecycleReport = {
    definition_version: 'synthetic',
    status: 'UNAVAILABLE',
    period: { from: '2026-01-01', until: '2026-01-02' },
    observed_at: '2026-01-03T00:00:00Z',
    scope: 'Synthetic source scope',
    provenance: 'Synthetic verified-fact fixture only',
    metrics: { paid_churn: metric, free_to_paid_conversion: metric },
    cohorts: [],
    membership_inventory: [{ classification: 'PAID_VERIFIED', value: null, status: 'UNAVAILABLE' }],
    limitations: ['No actual paid relationships are invented'],
  };
  console.log(renderToStaticMarkup(<SubscriptionLifecycle report={value} />));
} else if (scenario === 'health') {
  const value: OperationalHealthReport & { unexpected_private_payload: string } = {
    api: 'UP',
    database: 'UP',
    observed_at: '2026-01-03T00:00:00Z',
    queue_scope: 'Retained queue source only',
    queue_states: [],
    http_requests: 'UNAVAILABLE',
    http_server_errors: 'UNAVAILABLE',
    http_mean_latency_ms: 'UNAVAILABLE',
    http_scope: 'Current process only',
    oldest_pending: [
      { state: 'queued', channel: 'push', age_seconds: null, updated_at: '2026-01-03T00:00:00Z' },
    ],
    oldest_pending_scope: 'Source observation only',
    scheduler_failures: [],
    scheduler_failure_scope: 'Durable observed failures only',
    sla: 'Recorded internal targets',
    unexpected_private_payload: 'fixture-private-token-never-render',
  };
  console.log(renderToStaticMarkup(<OperationalHealth value={value} />));
} else if (scenario === 'timing') {
  const value: LifecycleTimingReport = {
    definition_version: 'synthetic',
    status: 'AVAILABLE_WITH_SOURCE_LIMITATIONS',
    period: { from: '2026-01-01', until: '2026-01-02' },
    observed_at: '2026-01-03T00:00:00Z',
    scope: 'Current source cohorts',
    privacy: 'Minimum cell five',
    provenance: 'Recorded synthetic clock facts',
    overdue_appeals: {
      status: 'PROSPECTIVE_COVERAGE',
      coverage_started_at: '2026-01-02T12:00:00Z',
      observed_at: '2026-01-03T00:00:00Z',
      scope: 'Completed-day review-cycle backlog only',
      precision: 'Synthetic one-second observation boundary',
      rows: [{ day: '2026-01-01', metric }],
    },
    rows: Array.from({ length: 60 }, (_, index) => ({
      day: '2026-01-01',
      kind: 'support',
      state: 'OPEN',
      policy_version: index + 1,
      coverage: 'RECORDED_FACTS',
      metrics: { resolution: { ...metric, definition: 'Synthetic unknown completion ' + index } },
      source_updated_at: '2026-01-03T00:00:00Z',
    })),
  };
  console.log(renderToStaticMarkup(<LifecycleTiming report={value} />));
} else if (scenario === 'recovery') {
  console.log(
    renderToStaticMarkup(
      <RecoveryFacts
        value={{
          definition_version: 'projection-recovery.v1',
          execution: 'MANUAL_DISABLED_BY_DEFAULT',
          scope: 'Synthetic safe projection scope',
          definitions: [],
          runs: [],
          limitations: ['No worker execution from the dashboard'],
        }}
      />,
    ),
  );
} else if (scenario === 'archive' || scenario === 'archive-unresolved') {
  console.log(
    renderToStaticMarkup(
      <ArchiveFacts
        value={{
          definition_version: 'retention.archive.v1',
          status: 'UNAVAILABLE',
          observed_at: '2026-01-03T00:00:00Z',
          worker_enabled: false,
          policy_approved: false,
          scope: 'Synthetic unavailable schema',
          audit_archive:
            scenario === 'archive-unresolved'
              ? {
                  mode: 'ENCRYPTED_APPEND_ONLY_PRESERVATION',
                  source_retirement_status: 'BLOCKED',
                  source_retirement_reason: 'Immutable source guard preserved',
                  verified_batches: 3,
                  unresolved_artifacts: 2,
                  last_verified_at: '2026-01-03T00:00:00Z',
                  last_verification_code: 'VERIFIED',
                }
              : undefined,
          active_dataset_holds: null,
          runs: [],
          limitations: ['Production activation requires approval'],
        }}
      />,
    ),
  );
} else throw new Error('Unknown component fixture');
