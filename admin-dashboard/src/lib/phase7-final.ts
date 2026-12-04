import type { CohortMetric } from './operations';
export interface LifecycleTimingReport {
  definition_version: string;
  status: string;
  period: { from: string; until: string };
  observed_at: string;
  scope: string;
  privacy: string;
  provenance: string;
  overdue_appeals?: {
    status: string;
    coverage_started_at: string;
    observed_at: string;
    scope: string;
    precision: string;
    rows: { day: string; metric: CohortMetric }[];
  };
  rows: {
    day: string;
    kind: string;
    state: string;
    policy_version: number;
    coverage: string;
    metrics: Record<string, CohortMetric>;
    source_updated_at: string;
  }[];
}
export interface SubscriptionLifecycleReport {
  definition_version: string;
  status: string;
  period: { from: string; until: string };
  observed_at: string;
  scope: string;
  provenance: string;
  metrics: Record<string, CohortMetric>;
  cohorts: {
    day: string;
    event: string;
    classification?: string;
    grants?: number | null;
    owners?: number | null;
    availability: string;
    reason?: string;
    definition?: string;
  }[];
  membership_inventory?: {
    classification: string;
    value?: number | null;
    grants?: number | null;
    owners?: number | null;
    availability?: string;
    status?: string;
    definition?: string;
    reason?: string;
  }[];
  access_trends?: {
    day: string;
    owners: number | null;
    availability: string;
    definition: string;
  }[];
  retention_cohorts?: {
    day: string;
    entrants: number | null;
    retained: number | null;
    retention_percent: number | null;
    availability: string;
    definition: string;
  }[];
  limitations: string[];
}
export interface OperationalHealthReport {
  api: string;
  database: string;
  observed_at: string;
  queue_scope: string;
  queue_states: { state: string; channel: string; value: number; updated_at: string }[];
  http_requests: string;
  http_server_errors: string;
  http_mean_latency_ms: string;
  http_scope: string;
  oldest_pending: {
    state: string;
    channel: string;
    age_seconds: number | null;
    updated_at: string;
  }[];
  oldest_pending_scope: string;
  scheduler_failures: {
    day: string;
    operation: string;
    code: string;
    value: number;
    updated_at: string;
  }[];
  scheduler_failure_scope: string;
  sla: string;
}
