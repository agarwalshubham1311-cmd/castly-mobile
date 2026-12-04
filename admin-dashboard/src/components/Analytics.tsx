'use client';
import { useState } from 'react';
import { api } from '@/lib/client';
import {
  utcRange,
  type AnalyticsReport,
  type RegistrationCohortReport,
  type MetricCell,
  type RequestCohort,
  type SupplyDemand,
} from '@/lib/operations';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
import { ConfirmDialog } from './ConfirmDialog';
import { ReportTemplateCatalog } from './ReportTemplates';
import { RegistrationGrowth } from './RegistrationGrowth';
import { ActivationFunnel } from './ActivationFunnel';
import { LifecycleTiming, SubscriptionLifecycle } from './Phase7AnalyticsPanels';
function MetricTable({ cells, label }: { cells: MetricCell[]; label: string }) {
  return (
    <div className="table-scroll" role="region" aria-label={label} tabIndex={0}>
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
function RegistrationCohorts({
  report,
  label,
}: {
  report: RegistrationCohortReport;
  label: string;
}) {
  return (
    <section className="card ops-prose">
      <h2>{label}</h2>
      <p>{report.scope}</p>
      <p>
        Compare cohort rates only when availability, maturity and source coverage permit. Different
        registration periods are different populations.
      </p>
      <p>{report.provenance}</p>
      <p>
        {report.status} · {report.reason}
      </p>
      <ActivationFunnel report={report} />
      {report.series.length > 0 && (
        <div className="table-scroll" role="region" aria-label={label} tabIndex={0}>
          <table className="ops-table">
            <caption>
              Consented registration cohorts; maturity and minimum-cell suppression apply separately
              to every metric. Scroll horizontally on small screens.
            </caption>
            <thead>
              <tr>
                <th scope="col">Registration UTC day</th>
                <th scope="col">Metric</th>
                <th scope="col">Value</th>
                <th scope="col">Availability and definition</th>
              </tr>
            </thead>
            <tbody>
              {report.series.flatMap((point) =>
                Object.entries(point.metrics).map(([key, metric]) => (
                  <tr key={point.day + key}>
                    <th scope="row">{point.day}</th>
                    <td>{key.replaceAll('_', ' ')}</td>
                    <td>{metric.value ?? '—'}</td>
                    <td>
                      {metric.status} · {metric.reason ?? metric.definition}
                    </td>
                  </tr>
                )),
              )}
            </tbody>
          </table>
        </div>
      )}
    </section>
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
            className="card ops-prose"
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
                <section className="card ops-prose">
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
              {result.data.executive_inventory && (
                <section className="card ops-prose">
                  <h2>Effective executive inventory</h2>
                  <p>
                    {result.data.executive_inventory.status} ·{' '}
                    {result.data.executive_inventory.observed_at}
                  </p>
                  <p>{result.data.executive_inventory.scope}</p>
                  <p>{result.data.executive_inventory.precision}</p>
                  <p>{result.data.executive_inventory.provenance}</p>
                  <div className="ops-grid">
                    {result.data.executive_inventory.metrics.map((metric) => (
                      <article className="card" key={metric.metric}>
                        <h3>{metric.metric.replaceAll('_', ' ').replaceAll('.', ' · ')}</h3>
                        <p>
                          <strong className="inventory-value">{metric.value ?? '—'}</strong>
                          {metric.status}
                        </p>
                        <details>
                          <summary>Definition and availability</summary>
                          <p>{metric.definition}</p>
                          <p>{metric.reason}</p>
                        </details>
                      </article>
                    ))}
                  </div>
                </section>
              )}
              {result.data.executive_inventory && (
                <RegistrationGrowth
                  cells={result.data.cells}
                  period={result.data.period}
                  label="Retained registration growth"
                />
              )}
              {result.data.executive_inventory && result.data.previous_period && (
                <RegistrationGrowth
                  cells={result.data.previous_cells}
                  period={result.data.previous_period}
                  label="Previous retained registration growth"
                />
              )}
              <section className="card ops-prose">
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
              <section className="card ops-prose">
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
              {result.data.registration_retention && (
                <RegistrationCohorts
                  report={result.data.registration_retention}
                  label="Registration retention and activation"
                />
              )}
              {result.data.previous_registration_retention && (
                <RegistrationCohorts
                  report={result.data.previous_registration_retention}
                  label="Previous registration retention and activation"
                />
              )}
              {result.data.engagement_windows && (
                <section className="card ops-prose">
                  <h2>Distinct engagement windows</h2>
                  <p>{result.data.engagement_windows.scope}</p>
                  <p>{result.data.engagement_windows.provenance}</p>
                  <p>
                    Seven-day and thirty-day windows end on each displayed UTC day. Returning means
                    at least two different qualifying days within that window. Partial history is
                    labelled; small counts and complements remain suppressed.
                  </p>
                  <div
                    className="table-scroll"
                    role="region"
                    aria-label="Distinct engagement windows"
                    tabIndex={0}
                  >
                    <table className="ops-table">
                      <caption>
                        Exact distinct activity and engagement frequency; scroll horizontally on
                        small screens.
                      </caption>
                      <thead>
                        <tr>
                          <th scope="col">UTC day</th>
                          <th scope="col">Metric</th>
                          <th scope="col">Value</th>
                          <th scope="col">Availability</th>
                          <th scope="col">Definition</th>
                        </tr>
                      </thead>
                      <tbody>
                        {result.data.engagement_windows.series.flatMap((point) =>
                          Object.entries(point.metrics).map(([key, metric]) => (
                            <tr key={point.day + key}>
                              <th scope="row">{point.day}</th>
                              <td>{key.replaceAll('_', ' ')}</td>
                              <td>{metric.value ?? '—'}</td>
                              <td>
                                {metric.status}
                                {metric.reason ? ` · ${metric.reason}` : ''}
                              </td>
                              <td>{metric.definition}</td>
                            </tr>
                          )),
                        )}
                      </tbody>
                    </table>
                  </div>
                </section>
              )}
              {result.data.request_cohort && (
                <BookingCohort
                  report={result.data.request_cohort}
                  label="Selected request cohort"
                />
              )}
              {result.data.supply_demand && (
                <SupplyDemandTable
                  report={result.data.supply_demand}
                  label="Selected request demand / current supply"
                />
              )}
              {result.data.previous_supply_demand && (
                <SupplyDemandTable
                  report={result.data.previous_supply_demand}
                  label="Previous request demand / current supply"
                />
              )}
              {result.data.previous_request_cohort && (
                <BookingCohort
                  report={result.data.previous_request_cohort}
                  label="Previous request cohort"
                />
              )}
              <section className="card ops-prose">
                <h2>Previous period</h2>
                <MetricTable cells={result.data.previous_cells} label="Previous period" />
              </section>
              {result.data.lifecycle_timing && (
                <LifecycleTiming
                  key={applied.from + '/' + applied.until}
                  report={result.data.lifecycle_timing}
                />
              )}
              {result.data.subscription_lifecycle && (
                <SubscriptionLifecycle
                  key={applied.from + '/' + applied.until}
                  report={result.data.subscription_lifecycle}
                />
              )}
              {result.data.financial_contract && (
                <section className="card ops-prose">
                  <h2>Verified financial calculation contract</h2>
                  <dl>
                    {Object.entries(result.data.financial_contract).map(([name, description]) => (
                      <div key={name}>
                        <dt>{name.replaceAll('_', ' ')}</dt>
                        <dd>{description}</dd>
                      </div>
                    ))}
                  </dl>
                  <p>
                    MRR is verified active monthly recurring pretax contract value; annual plans
                    normalize over 12 months. ARR is unrounded MRR × 12. Recurring ARPPU divides MRR
                    by distinct verified recurring payer accounts. Net sales are verified pretax
                    sales minus verified pretax refunds. Fees and settlement require separate source
                    facts. Synthetic formula tests do not supply actual financial data.
                  </p>
                </section>
              )}
              <section className="card ops-prose">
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
                <section className="card ops-prose">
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
      <h1>Reports and exports</h1>
      <ReportTemplateCatalog />
      <h2>Your export history</h2>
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
        <section className="card ops-prose">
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

function BookingCohort({ report, label }: { report: RequestCohort; label: string }) {
  return (
    <section className="card ops-prose">
      <h2>{label}</h2>
      <p>{report.provenance}</p>
      <p>
        Status: {report.status}
        {report.reason ? ` · ${report.reason}` : ''}
      </p>
      {report.observation && (
        <p>
          {report.observation.request_collection_window_closed
            ? 'Request collection window closed'
            : 'Current request collection window still open'}{' '}
          · {report.observation.outcomes}. {report.observation.definition}
        </p>
      )}
      <div className="ops-grid">
        {Object.entries(report.metrics).map(([name, metric]) => (
          <div className="card ops-prose" key={name}>
            <h3>{name.replaceAll('_', ' ')}</h3>
            <strong>
              {metric.value === null
                ? metric.status
                : `${metric.value}${name.endsWith('_rate') ? '%' : ''}`}
            </strong>
            <p>{metric.definition}</p>
            {metric.reason && <p>{metric.reason}</p>}
          </div>
        ))}
      </div>
      {!!report.dimensions.length && (
        <>
          <h3>Request-cohort category and public-region performance</h3>
          <p>{report.dimension_scope}</p>
          <div className="table-scroll">
            <table className="ops-table">
              <caption>
                Suppressed source cohorts; project addresses and personal identifiers excluded
              </caption>
              <thead>
                <tr>
                  <th>Dimension</th>
                  <th>Public label</th>
                  <th>Requests</th>
                  <th>Known accepted</th>
                  <th>Completed</th>
                </tr>
              </thead>
              <tbody>
                {report.dimensions.map((row) => (
                  <tr key={`${row.dimension}/${row.label}`}>
                    <td>{row.dimension.replaceAll('_', ' ')}</td>
                    <td>{row.label}</td>
                    {[row.requests, row.accepted, row.completed].map((metric, i) => (
                      <td key={i}>{metric.value === null ? metric.status : metric.value}</td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
      {!!report.talent_frequency?.length && (
        <>
          <h3>Talent request frequency</h3>
          <p>
            Distinct talent grouped by requests received in this cohort; minimum five talent per
            displayed band. No individual talent performance is returned.
          </p>
          <div className="table-scroll">
            <table>
              <caption>Aggregate request frequency distribution</caption>
              <thead>
                <tr>
                  <th>Requests per talent</th>
                  <th>Talent accounts</th>
                </tr>
              </thead>
              <tbody>
                {report.talent_frequency.map((row) => (
                  <tr key={row.band}>
                    <td>{row.band}</td>
                    <td>{row.talent_count}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  );
}

function SupplyDemandTable({ report, label }: { report: SupplyDemand; label: string }) {
  return (
    <section className="card ops-prose">
      <h2>{label}</h2>
      <p>
        {report.status} · {report.reason}
      </p>
      <p>{report.definition}</p>
      <p>{report.provenance}</p>
      <p>{report.privacy}</p>
      {report.snapshot_at && <p>Current stock observed {report.snapshot_at}</p>}
      {report.rows.length > 0 ? (
        <div className="table-scroll" role="region" aria-label={label} tabIndex={0}>
          <table className="ops-table">
            <caption>Privacy-qualified public category and region demand intensity</caption>
            <thead>
              <tr>
                <th scope="col">Dimension</th>
                <th scope="col">Public label</th>
                <th scope="col">Current eligible published talent</th>
                <th scope="col">Cohort requests</th>
                <th scope="col">Requests / current talent</th>
              </tr>
            </thead>
            <tbody>
              {report.rows.map((row) => (
                <tr key={row.dimension + row.label}>
                  <th scope="row">{row.dimension}</th>
                  <td>{row.label}</td>
                  <td>{row.current_published_talent}</td>
                  <td>{row.cohort_requests}</td>
                  <td>{row.requests_per_current_talent}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <p>
          No publishable dimension cells. Empty and suppressed populations are intentionally
          indistinguishable.
        </p>
      )}
    </section>
  );
}
