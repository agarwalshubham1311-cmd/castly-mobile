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
export interface AnalyticsReport {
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
