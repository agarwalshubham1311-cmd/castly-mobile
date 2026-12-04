import type { LifecycleTimingReport, SubscriptionLifecycleReport } from './phase7-final';
export const cancellationCodes = [
  'SCHEDULE_CONFLICT',
  'CLIENT_REQUEST',
  'TALENT_UNAVAILABLE',
  'REQUIREMENTS_CHANGED',
  'MUTUAL_AGREEMENT',
  'PERSONAL_EMERGENCY',
  'COMMUNICATION_ISSUE',
  'SAFETY_CONCERN',
  'OTHER',
  'NOT_SPECIFIED',
] as const;
export type Kind = 'booking' | 'dispute' | 'report' | 'subscription' | 'grant';
export const directories: Record<Kind, { title: string; permission: string; statuses: string[] }> =
  {
    booking: {
      title: 'Bookings',
      permission: 'bookings.read',
      statuses: ['requested', 'accepted', 'declined', 'cancelled', 'completed'],
    },
    dispute: {
      title: 'Disputes',
      permission: 'bookings.manage',
      statuses: ['OPEN', 'UNDER_REVIEW', 'RESOLVED', 'APPEALED', 'ESCALATED', 'FINAL_RESOLVED'],
    },
    report: {
      title: 'Moderation reports',
      permission: 'reports.review',
      statuses: ['OPEN', 'RESOLVED'],
    },
    subscription: {
      title: 'Verified subscriptions',
      permission: 'subscriptions.read',
      statuses: [
        'pending',
        'active',
        'grace',
        'on_hold',
        'paused',
        'cancelled',
        'expired',
        'revoked',
      ],
    },
    grant: {
      title: 'Membership grants',
      permission: 'subscriptions.read',
      statuses: ['granted', 'revoked'],
    },
  };
export interface OperationRecord {
  cancellation_code?: string | null;
  id: string;
  kind: Kind;
  status: string;
  category: string;
  created_at: string;
  scheduled_date: string | null;
  client_id: string | null;
  talent_id: string | null;
  facts: string;
  updated_at: string;
}
export interface SupportCase {
  id: string;
  category: string;
  resource_id: string;
  priority: string;
  status: string;
  assigned_to: string | null;
  version: number;
  created_at: string;
  due_at: string | null;
}
export const caseStates = [
  'OPEN',
  'ASSIGNED',
  'IN_PROGRESS',
  'WAITING_FOR_USER',
  'ESCALATED',
  'RESOLVED',
  'CLOSED',
] as const;
export interface MetricCell {
  day: string;
  kind: string;
  status: string;
  value: number | null;
  suppressed: boolean;
  updated_at: string;
}
export interface CohortMetric {
  status: 'AVAILABLE' | 'PARTIAL' | 'SUPPRESSED' | 'UNAVAILABLE';
  value: number | null;
  definition: string;
  reason: string | null;
}
export interface RequestCohort {
  status: string;
  reason?: string;
  provenance: string;
  metrics: Record<string, CohortMetric>;
  dimensions: {
    dimension: string;
    label: string;
    requests: CohortMetric;
    accepted: CohortMetric;
    completed: CohortMetric;
  }[];
  talent_frequency?: { band: string; talent_count: number }[];
  dimension_scope?: string;
  observation?: { request_collection_window_closed: boolean; outcomes: string; definition: string };
}
export interface EngagementWindowReport {
  definition_version: number;
  scope: string;
  provenance: string;
  series: {
    day: string;
    metrics: Record<string, CohortMetric>;
    updated_at: string | null;
    snapshot_at: string;
  }[];
}
export interface SupplyDemand {
  status: 'AVAILABLE' | 'EMPTY_OR_SUPPRESSED' | 'UNAVAILABLE';
  reason?: string;
  definition: string;
  provenance: string;
  snapshot_at?: string;
  privacy?: string;
  rows: {
    dimension: string;
    label: string;
    current_published_talent: number;
    cohort_requests: number;
    requests_per_current_talent: number;
  }[];
}
export interface ExecutiveInventoryReport {
  status: string;
  definition_version?: string;
  observed_at?: string;
  scope?: string;
  precision?: string;
  provenance?: string;
  metrics: {
    metric: string;
    value?: number | null;
    status: string;
    definition: string;
    reason: string;
  }[];
}
export interface RegistrationCohortReport {
  definition_version: number;
  status: string;
  reason: string;
  scope: string;
  provenance: string;
  series: {
    day: string;
    observed_utc_day: string;
    metrics: Record<string, CohortMetric>;
    updated_at: string | null;
  }[];
}
export interface AnalyticsReport {
  lifecycle_timing?: LifecycleTimingReport;
  subscription_lifecycle?: SubscriptionLifecycleReport;
  executive_inventory?: ExecutiveInventoryReport;
  previous_period?: { from: string; until: string };
  supply_demand?: SupplyDemand;
  previous_supply_demand?: SupplyDemand;
  engagement_windows?: EngagementWindowReport;
  registration_retention?: RegistrationCohortReport;
  previous_registration_retention?: RegistrationCohortReport;
  request_cohort?: RequestCohort;
  previous_request_cohort?: RequestCohort;
  financial_contract?: Record<string, string>;
  period: { from: string; until: string };
  timezone: string;
  semantics: string;
  minimum_cell: number;
  cells: MetricCell[];
  series: { weekly: MetricCell[]; monthly: MetricCell[] };
  previous_cells: MetricCell[];
  observed_at: string;
  provenance: string;
  unavailable: string[];
  inventory: {
    kind: string;
    status: string;
    value: number | null;
    suppressed: boolean;
    updated_at: string;
  }[];
  inventory_scope: string;
}
export function utcRange(days: number, now = new Date()) {
  const end = new Date(now);
  const start = new Date(now);
  start.setUTCDate(start.getUTCDate() - days + 1);
  return { from: start.toISOString().slice(0, 10), until: end.toISOString().slice(0, 10) };
}
