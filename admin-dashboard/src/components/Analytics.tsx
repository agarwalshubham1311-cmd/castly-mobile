'use client';
import { useState } from 'react';
import { api } from '@/lib/client';
import { utcRange, type AnalyticsReport, type MetricCell } from '@/lib/operations';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
import { ConfirmDialog } from './ConfirmDialog';
function MetricTable({ cells, label }: { cells: MetricCell[]; label: string }) {
  return (
    <div className="table-scroll">
      <table className="ops-table">
        <caption>{label} · UTC reporting day; source-specific definitions</caption>
        <thead>
          <tr>
            <th>UTC cohort</th>
            <th>Source</th>
            <th>Current status</th>
            <th>Count</th>
          </tr>
        </thead>
        <tbody>
          {cells.map((v) => (
            <tr key={`${v.day}/${v.kind}/${v.status}`}>
              <td>{v.day}</td>
              <td>{v.kind}</td>
              <td>{v.status}</td>
              <td>{v.suppressed ? 'Suppressed (<5)' : v.value}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {!cells.length && <p>No recorded facts for this reporting period.</p>}
    </div>
  );
}
export function AnalyticsDashboard({
  report,
}: {
  report:
    'marketplace' | 'finance' | 'executive' | 'growth' | 'engagement' | 'trust' | 'operations';
}) {
  const me = useAdmin(),
    allowed =
      !!me.modules?.analytics &&
      !!me.permissions?.includes(report === 'finance' ? 'finance.read' : 'analytics.read');
  const [range, setRange] = useState(() => utcRange(30)),
    [applied, setApplied] = useState(range),
    [confirm, setConfirm] = useState(false),
    [pending, setPending] = useState(false),
    [error, setError] = useState('');
  const result = useResource<AnalyticsReport>(
    `analytics/${report}?${new URLSearchParams(applied)}`,
    allowed,
  );
  const [granularity, setGranularity] = useState<'daily' | 'weekly' | 'monthly'>('daily');
  async function download() {
    setPending(true);
    setError('');
    try {
      const v = await api<{ csv: string; filename: string }>(
        `analytics/${report}/export`,
        'POST',
        applied,
      );
      const url = URL.createObjectURL(new Blob([v.csv], { type: 'text/csv;charset=utf-8' }));
      const link = document.createElement('a');
      link.href = url;
      link.download = v.filename;
      link.click();
      URL.revokeObjectURL(url);
      setConfirm(false);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Export failed');
    } finally {
      setPending(false);
    }
  }
  return (
    <>
      <p className="eyebrow">
        Analytics / {report === 'finance' ? 'Revenue and subscriptions' : 'Marketplace and growth'}
      </p>
      <h1>
        {report === 'finance'
          ? 'Subscription facts'
          : report[0].toUpperCase() + report.slice(1) + ' analytics'}
      </h1>
      <p>
        UTC reporting · minimum-cell suppression · source provenance · bounded previous-period
        comparison
      </p>
      {!allowed ? (
        <p role="alert">Permission required or analytics disabled.</p>
      ) : (
        <>
          <form
            className="card"
            onSubmit={(e) => {
              e.preventDefault();
              setApplied(range);
            }}
          >
            <div className="row">
              {[1, 7, 30, 90].map((n) => (
                <button
                  type="button"
                  key={n}
                  onClick={() => {
                    const r = utcRange(n);
                    setRange(r);
                    setApplied(r);
                  }}
                >
                  {n === 1 ? 'Today' : `Last ${n} days`}
                </button>
              ))}
              <button
                type="button"
                onClick={() => {
                  const r = utcRange(1);
                  r.from = r.until.slice(0, 8) + '01';
                  setRange(r);
                  setApplied(r);
                }}
              >
                Month to date
              </button>
              <button
                type="button"
                onClick={() => {
                  const r = utcRange(1);
                  r.from = r.until.slice(0, 4) + '-01-01';
                  setRange(r);
                  setApplied(r);
                }}
              >
                Year to date
              </button>
            </div>
            <div className="ops-filters">
              <label>
                From (UTC)
                <input
                  required
                  type="date"
                  value={range.from}
                  onChange={(e) => setRange({ ...range, from: e.target.value })}
                />
              </label>
              <label>
                Until (UTC)
                <input
                  required
                  type="date"
                  value={range.until}
                  onChange={(e) => setRange({ ...range, until: e.target.value })}
                />
              </label>
            </div>
            <button className="primary">Apply bounded period</button>
          </form>
          {result.loading && <p role="status">Loading aggregate cells…</p>}
          {result.error && (
            <div role="alert">
              {result.error}
              <button onClick={result.retry}>Retry</button>
            </div>
          )}
          {result.data && (
            <>
              {(report === 'executive' || report === 'growth') && (
                <section className="card">
                  <h2>Current lifetime inventory</h2>
                  <p>{result.data.inventory_scope}</p>
                  <div className="ops-grid">
                    {result.data.inventory.map((metric) => (
                      <div key={metric.kind + '/' + metric.status}>
                        <h3>
                          {metric.kind === 'account' ? 'Accounts' : 'Talent profiles'} ·{' '}
                          {metric.status}
                        </h3>
                        <p>{metric.suppressed ? 'Suppressed (<5)' : metric.value}</p>
                      </div>
                    ))}
                  </div>
                </section>
              )}
              <section className="card">
                <h2>Definitions and freshness</h2>
                <p>{result.data.semantics}</p>
                <p>{result.data.provenance}</p>
                <p>
                  Observed: {result.data.observed_at}. Source freshness is shown per cell; no
                  refresh worker is enabled.
                </p>
                <p>
                  Counts below {result.data.minimum_cell} are suppressed. Suppressed values are
                  never plotted or exported.
                </p>
              </section>
              <section className="card">
                <h2>Current-state distribution</h2>
                <p>
                  First 30 unsuppressed cells; the complete filtered data is in the table below.
                  Bars compare visible daily cells; these are not acceptance probabilities or
                  settled revenue.
                </p>
                {result.data.cells
                  .filter((c) => !c.suppressed)
                  .slice(0, 30)
                  .map((c) => (
                    <div key={`${c.day}/${c.kind}/${c.status}`}>
                      <p>
                        {c.day} / {c.kind} / {c.status}: {c.value}
                      </p>
                      <div
                        aria-hidden="true"
                        className="metric-bar"
                        style={{
                          width: `${Math.max(1, ((c.value ?? 0) / Math.max(1, ...result.data!.cells.map((x) => x.value ?? 0))) * 100)}%`,
                        }}
                      />
                    </div>
                  ))}
                <label>
                  Registration and entity-cohort grouping
                  <select
                    value={granularity}
                    onChange={(e) =>
                      setGranularity(e.target.value as 'daily' | 'weekly' | 'monthly')
                    }
                  >
                    <option value="daily">Daily</option>
                    <option value="weekly">Calendar week (UTC Monday)</option>
                    <option value="monthly">Calendar month (UTC)</option>
                  </select>
                </label>
                <p>
                  Any suppressed daily cell suppresses its combined cell. Daily active actors are
                  never added into weekly or monthly distinct users.
                </p>
                <MetricTable
                  cells={
                    granularity === 'daily' ? result.data.cells : result.data.series[granularity]
                  }
                  label="Selected period"
                />
              </section>
              <section className="card">
                <h2>Previous period</h2>
                <MetricTable cells={result.data.previous_cells} label="Previous period" />
              </section>
              <section className="card">
                <h2>Unavailable metrics</h2>
                <ul className="ops-prose">
                  {result.data.unavailable.map((v) => (
                    <li key={v}>UNAVAILABLE · {v}</li>
                  ))}
                </ul>
                <p>
                  Booking amounts are marketplace value, never Castly revenue. Complimentary,
                  promotional and legacy grants are not evidence of paid sales. No currency
                  conversion or assumed platform commission is used.
                </p>
              </section>
              {me.modules?.exports && me.permissions?.includes('reports.export') && (
                <section className="card">
                  <h2>Minimized report</h2>
                  <p>
                    CSV contains only the same suppressed aggregate cells; at most 1,000 rows.
                    Recent MFA required. No private messages, documents or notes.
                  </p>
                  <button onClick={() => setConfirm(true)}>Review CSV export</button>
                </section>
              )}
            </>
          )}
          {error && <p role="alert">{error}</p>}
        </>
      )}
      {confirm && (
        <ConfirmDialog title="Export aggregate report" onClose={() => setConfirm(false)}>
          <p>
            Download {applied.from} to {applied.until} (UTC). Export is audited. Save downloaded
            copies according to your approved retention policy.
          </p>
          <button disabled={pending} onClick={download}>
            {pending ? 'Preparing…' : 'Confirm download'}
          </button>
        </ConfirmDialog>
      )}
    </>
  );
}
interface ExportHistory {
  id: string;
  report: string;
  from_day: string;
  until_day: string;
  row_count: number;
  created_at: string;
  expires_at: string;
}
export function Reports() {
  const me = useAdmin(),
    allowed = !!me.modules?.exports && !!me.permissions?.includes('reports.export'),
    result = useResource<ExportHistory[]>('analytics/exports/history', allowed);
  return (
    <>
      <p className="eyebrow">Reports / Audit</p>
      <h1>Export history</h1>
      <p>
        Your last 50 exports. Downloads are generated inline; no stored files or reusable URLs
        exist.
      </p>
      {!allowed && <p role="alert">Export permission required or module disabled.</p>}
      {result.loading && <p role="status">Loading export history…</p>}
      {result.error && (
        <p role="alert">
          {result.error}
          <button onClick={result.retry}>Retry</button>
        </p>
      )}
      {result.data && (
        <section className="card">
          <div className="table-scroll">
            <table className="ops-table">
              <caption>Your aggregate exports</caption>
              <thead>
                <tr>
                  <th>Report</th>
                  <th>Period</th>
                  <th>Rows</th>
                  <th>Generated (UTC)</th>
                </tr>
              </thead>
              <tbody>
                {result.data.map((v) => (
                  <tr key={v.id}>
                    <td>{v.report}</td>
                    <td>
                      {v.from_day} – {v.until_day}
                    </td>
                    <td>{v.row_count}</td>
                    <td>{v.created_at}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!result.data.length && <p>No exports have been generated.</p>}
        </section>
      )}
    </>
  );
}
