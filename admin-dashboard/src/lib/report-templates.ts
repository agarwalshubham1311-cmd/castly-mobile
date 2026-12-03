export const REPORT_IDS = [
  'user-growth',
  'talent-growth',
  'booking-performance',
  'subscription-performance',
  'verified-financial-metrics',
  'verification-operations',
  'moderation-operations',
  'dispute-operations',
  'support-operations',
  'restrictions-appeals',
  'operational-health',
  'engagement-retention',
] as const;
export type ReportId = (typeof REPORT_IDS)[number];
export interface ReportDefinition {
  id: ReportId;
  title: string;
  permission: string;
  columns: { key: string; definition: string }[];
  filters: string[];
  time_semantics: string;
  provenance: string;
  limitations: string[];
}
export interface ReportCatalog {
  schema_version: string;
  items: ReportDefinition[];
  maximum_rows: number;
  maximum_response_bytes: number;
  note: string;
}
export interface DedicatedReport {
  schema_version: string;
  template: ReportDefinition;
  period: { from: string; until: string };
  timezone: string;
  observed_at: string;
  status: string;
  rows: Record<string, string | number | boolean | null>[];
  privacy: string;
}
