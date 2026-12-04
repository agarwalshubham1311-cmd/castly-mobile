const uuid = '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}';
const reportId =
  '(user-growth|talent-growth|booking-performance|subscription-performance|verified-financial-metrics|verification-operations|moderation-operations|dispute-operations|support-operations|restrictions-appeals|operational-health|engagement-retention)';
export function allowedBackend(method: string, path: string) {
  const routes: Record<string, RegExp> = {
    GET: new RegExp(
      `^(me|principals|sessions|audit|users|users/${uuid}|users/${uuid}/bookings|users/${uuid}/access|account-queues/(appeals|approvals|overdue)|users/verifications|users/verifications/${uuid}|operations/review/queue/(dispute|report)(/${uuid})?|operations/review/(dispute|report)/${uuid}|operations/billing/(memberships|eligible-staff|issues)|operations/billing/${uuid}/cases|operations/billing/cases/${uuid}(/notes)?|operations/billing(/${uuid})?|operations/(health|summary|workload|support-policy|recovery-status|archive-status)|operations/privacy/(cases/${uuid}|runs|dry-run)|operations/directory/(booking|dispute|report|subscription|grant)(/${uuid})?|operations/cases/${uuid}/(sla|messages)|operations/(cases|investigations)(/${uuid})?|operations/investigations/sources/(access-denials|booking-misconduct|verification-inconsistencies|billing-anomalies|account-compromise|restriction-history)(/([0-9]{1,19}|${uuid})(/related)?)?|analytics/(marketplace|finance|executive|growth|engagement|trust|operations)|analytics/exports/history|report-templates(/${reportId})?)$`,
    ),
    POST: new RegExp(
      `^(operations/billing/${uuid}/cases|sessions|invitations|invitations/activate|users/${uuid}/access|users/verifications/${uuid}/decision|users/verifications/${uuid}/evidence/${uuid}/preview|operations/review/(dispute|report)/${uuid}/decision|operations/review/report/${uuid}/target-evidence|operations/review/dispute/${uuid}/evidence/${uuid}/preview|operations/support-policy|operations/privacy/(cases/${uuid}/holds|holds/${uuid}/release|requests/${uuid}/decision)|operations/cases/${uuid}/(messages|read|owner|staff)|operations/(cases|investigations)|operations/(cases|investigations)/${uuid}/notes|analytics/(marketplace|finance|executive|growth|engagement|trust|operations)/export|report-templates/${reportId}/export)$`,
    ),
    PATCH: new RegExp(
      `^(operations/billing/cases/${uuid}|operations/review/queue/(dispute|report)/${uuid}|principals/${uuid}|operations/(cases|investigations)/${uuid})$`,
    ),
    DELETE: new RegExp(`^sessions/${uuid}$`),
  };
  return !!routes[method]?.test(path);
}
export function safeOrigin(value: string, production: boolean) {
  const u = new URL(value);
  if (
    u.username ||
    u.password ||
    u.search ||
    u.hash ||
    u.pathname !== '/' ||
    !(
      u.protocol === 'https:' ||
      (!production &&
        ['localhost', '127.0.0.1', '[::1]'].includes(u.hostname) &&
        u.protocol === 'http:')
    )
  )
    throw new Error('Exact trusted HTTPS origin required');
  return u.origin;
}
export function sameOrigin(origin: string | null, expected: string) {
  return origin !== null && origin === expected;
}
export function cleanQuery(query: URLSearchParams) {
  const result = new URLSearchParams();
  for (const [key, value] of query) {
    if (
      ![
        'after',
        'before',
        'before_at',
        'before_id',
        'limit',
        'q',
        'role',
        'verification',
        'state',
        'from',
        'until',
        'status',
        'category',
        'reference',
        'scheduled',
        'cancellationCode',
        'severity_rank',
        'priority_rank',
        'created',
        'severity',
        'unassigned',
        'kind',
        'olderHours',
        'beforeAt',
        'beforeId',
        'classification',
        'afterEpoch',
        'afterOpened',
        'afterId',
      ].includes(key) ||
      value.length > (key === 'q' ? 80 : 50)
    )
      throw new Error('Invalid query');
    result.append(key, value);
  }
  return result.toString();
}
export function browserFamily(ua: string) {
  return /firefox/i.test(ua)
    ? 'firefox'
    : /chrom/i.test(ua)
      ? 'chromium'
      : /safari/i.test(ua)
        ? 'safari'
        : 'other';
}
export const ROLES = [
  'OPERATIONS_ADMIN',
  'MODERATOR',
  'SUPPORT_AGENT',
  'FINANCE_ADMIN',
  'ANALYST',
] as const;
export const PERMISSION_NAV: readonly {
  href: string;
  label: string;
  permission: string | null;
  module?: string;
}[] = [
  {
    href: '/operations',
    label: 'Marketplace operations',
    permission: 'operations.read',
    module: 'operations',
  },
  {
    href: '/operations/booking',
    label: 'Bookings',
    permission: 'bookings.read',
    module: 'operations',
  },
  {
    href: '/operations/dispute',
    label: 'Disputes',
    permission: 'bookings.manage',
    module: 'operations',
  },
  {
    href: '/operations/report',
    label: 'Moderation',
    permission: 'reports.review',
    module: 'operations',
  },
  {
    href: '/operations/subscription',
    label: 'Subscriptions',
    permission: 'subscriptions.read',
    module: 'operations',
  },
  {
    href: '/operations/grant',
    label: 'Membership grants',
    permission: 'subscriptions.read',
    module: 'operations',
  },
  { href: '/support', label: 'Support cases', permission: 'support.read', module: 'operations' },
  {
    href: '/analytics/marketplace',
    label: 'Marketplace analytics',
    permission: 'analytics.read',
    module: 'analytics',
  },
  {
    href: '/analytics/finance',
    label: 'Revenue and subscriptions',
    permission: 'finance.read',
    module: 'analytics',
  },
  {
    href: '/operations/privacy',
    label: 'Privacy and retention',
    permission: 'privacy.read',
    module: 'support',
  },
  {
    href: '/operations/billing',
    label: 'Billing processing',
    permission: 'finance.read',
    module: 'billing',
  },
  {
    href: '/report-templates',
    label: 'Report templates',
    permission: null,
    module: 'report_templates',
  },
  { href: '/reports', label: 'Export history', permission: 'reports.export', module: 'exports' },
  {
    href: '/investigations',
    label: 'Trust investigations',
    permission: 'trust.investigate',
    module: 'operations',
  },
  ...(['executive', 'growth', 'engagement', 'trust', 'operations'] as const).map((report) => ({
    href: '/analytics/' + report,
    label: report[0].toUpperCase() + report.slice(1) + ' analytics',
    permission: 'analytics.read',
    module: 'analytics',
  })),
  { href: '/dashboard', label: 'Overview', permission: null },
  { href: '/settings/admins', label: 'Administrators', permission: 'admins.manage' },
  { href: '/audit', label: 'Audit logs', permission: 'audit.read' },
  {
    href: '/account-queues',
    label: 'Account reviews',
    permission: 'accounts.read',
    module: 'user_management',
  },
  { href: '/users', label: 'Users', permission: 'users.read', module: 'user_management' },
  {
    href: '/users/verifications',
    label: 'Verifications',
    permission: 'users.verify',
    module: 'user_management',
  },
];

// Keep cookie naming and transport validation on the same local-fixture decision.
export function adminCookiePolicy(env: Readonly<Record<string, string | undefined>>) {
  const production = env.NODE_ENV === 'production';
  const local =
    env.CASTLY_ADMIN_LOCAL_TEST === 'true' &&
    [env.ADMIN_ORIGIN, env.CASTLY_API_URL, env.SUPABASE_URL].every(
      (v) => v && /^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(v),
    );
  return {
    secure: production && !local,
    prefix: production && !local ? '__Host-' : '',
  };
}
