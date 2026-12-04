'use client';
import { useState } from 'react';
import type { LifecycleTimingReport, SubscriptionLifecycleReport } from '@/lib/phase7-final';
import type { CohortMetric } from '@/lib/operations';
function MetricFacts({ metrics, label }: { metrics: Record<string, CohortMetric>; label: string }) {
  return (
    <div className="table-scroll" role="region" aria-label={label} tabIndex={0}>
      <table className="ops-table">
        <caption>
          {label}: source-specific definitions; suppressed and unavailable values are not zero.
        </caption>
        <thead>
          <tr>
            <th scope="col">Metric</th>
            <th scope="col">Value</th>
            <th scope="col">Availability</th>
            <th scope="col">Definition and limitation</th>
          </tr>
        </thead>
        <tbody>
          {Object.entries(metrics).map(([name, metric]) => (
            <tr key={name}>
              <th scope="row">{name.replaceAll('_', ' ')}</th>
              <td>{metric.value ?? '—'}</td>
              <td>{metric.status}</td>
              <td>
                {metric.definition}
                {metric.reason && <p>{metric.reason}</p>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
function OverdueAppeals({
  report,
}: {
  report: NonNullable<LifecycleTimingReport['overdue_appeals']>;
}) {
  const [page, setPage] = useState(0);
  const size = 50;
  const pages = Math.max(1, Math.ceil(report.rows.length / size));
  const current = Math.min(page, pages - 1);
  const visible = report.rows.slice(current * size, (current + 1) * size);
  return (
    <section>
      <h3>Recorded overdue appeal trends</h3>
      <p>
        {report.status} · observed {report.observed_at} · coverage began{' '}
        {report.coverage_started_at}
      </p>
      <p>{report.scope}</p>
      <p>{report.precision}</p>
      <p>
        Review-cycle backlog is separate from unique appeal submissions. Missing completed-day
        coverage is unavailable, never zero.
      </p>
      {!visible.length ? (
        <p>No completed-day appeal backlog observations are retained for this window.</p>
      ) : (
        <>
          <div
            className="table-scroll"
            role="region"
            aria-label="Completed-day overdue appeal observations"
            tabIndex={0}
          >
            <table className="ops-table">
              <caption>
                Recorded completed UTC-day end backlog · page {current + 1} of {pages}
              </caption>
              <thead>
                <tr>
                  <th scope="col">UTC snapshot day</th>
                  <th scope="col">Review cycles</th>
                  <th scope="col">Availability and definition</th>
                </tr>
              </thead>
              <tbody>
                {visible.map(({ day, metric }) => (
                  <tr key={day}>
                    <th scope="row">{day}</th>
                    <td>{metric.value ?? '—'}</td>
                    <td>
                      {metric.status}
                      <p>{metric.definition}</p>
                      {metric.reason && <p>{metric.reason}</p>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="row">
            <button disabled={current === 0} onClick={() => setPage(current - 1)}>
              Previous appeal trend page
            </button>
            <p aria-live="polite">
              Appeal trend page {current + 1} of {pages}
            </p>
            <button disabled={current + 1 >= pages} onClick={() => setPage(current + 1)}>
              Next appeal trend page
            </button>
          </div>
        </>
      )}
    </section>
  );
}
export function LifecycleTiming({ report }: { report: LifecycleTimingReport }) {
  const [page, setPage] = useState(0);
  const flattened = report.rows.flatMap((row) =>
    Object.entries(row.metrics).map(([name, metric]) => ({ ...row, name, metric })),
  );
  const size = 50,
    pages = Math.max(1, Math.ceil(flattened.length / size)),
    current = Math.min(page, pages - 1);
  const visible = flattened.slice(current * size, (current + 1) * size);
  return (
    <section className="card ops-prose">
      <h2>Recorded operational timing</h2>
      <p>
        {report.status} · observed {report.observed_at} · UTC
      </p>
      <p>{report.scope}</p>
      <p>{report.provenance}</p>
      <p>{report.privacy}</p>
      <p>
        Open cases have no invented completion timestamp. A recorded breach can be assessed
        separately from an actual reply or completed resolution. Different policy versions remain
        separate.
      </p>
      {!flattened.length ? (
        <p>
          No retained timing cohorts match this reporting window. Missing historical facts are not
          reconstructed.
        </p>
      ) : (
        <>
          <div
            className="table-scroll"
            role="region"
            aria-label="Recorded timing cohorts"
            tabIndex={0}
          >
            <table className="ops-table">
              <caption>
                Recorded timing cohorts · page {current + 1} of {pages}; at most50 rows displayed.
              </caption>
              <thead>
                <tr>
                  <th scope="col">UTC cohort / source</th>
                  <th scope="col">Metric</th>
                  <th scope="col">Value</th>
                  <th scope="col">Availability and definition</th>
                </tr>
              </thead>
              <tbody>
                {visible.map((row) => (
                  <tr key={`${row.day}/${row.kind}/${row.state}/${row.policy_version}/${row.name}`}>
                    <th scope="row">
                      {row.day}
                      <br />
                      {row.kind} · {row.state}
                      <br />
                      Policy {row.policy_version || 'not applicable'}
                      <br />
                      {row.coverage}
                    </th>
                    <td>{row.name.replaceAll('_', ' ')}</td>
                    <td>{row.metric.value ?? '—'}</td>
                    <td>
                      {row.metric.status}
                      <p>{row.metric.definition}</p>
                      {row.metric.reason && <p>{row.metric.reason}</p>}
                      <small>Source updated {row.source_updated_at}</small>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="row">
            <button disabled={current === 0} onClick={() => setPage(current - 1)}>
              Previous timing page
            </button>
            <p aria-live="polite">
              Timing page {current + 1} of {pages}
            </p>
            <button disabled={current + 1 >= pages} onClick={() => setPage(current + 1)}>
              Next timing page
            </button>
          </div>
        </>
      )}
      {report.overdue_appeals && <OverdueAppeals report={report.overdue_appeals} />}
    </section>
  );
}
export function SubscriptionLifecycle({ report }: { report: SubscriptionLifecycleReport }) {
  const [page, setPage] = useState(0),
    size = 50;
  const pages = Math.max(1, Math.ceil(report.cohorts.length / size)),
    current = Math.min(page, pages - 1),
    visible = report.cohorts.slice(current * size, (current + 1) * size);
  return (
    <section className="card ops-prose">
      <h2>Subscription lifecycle cohorts</h2>
      <p>
        {report.status} · observed {report.observed_at} · UTC
      </p>
      <p>{report.scope}</p>
      <p>{report.provenance}</p>
      <p>
        Verified access facts and paid consideration are separate. Active grants, cancellations or
        provider labels never become inferred revenue, paid churn or free-to-paid conversion.
      </p>
      <MetricFacts metrics={report.metrics} label="Subscription lifecycle metrics" />
      <h3>Recorded lifecycle observations</h3>
      {!report.cohorts.length ? (
        <p>
          No retained source lifecycle observations match this window. Absence is not proof that a
          historical event never occurred.
        </p>
      ) : (
        <>
          <div
            className="table-scroll"
            role="region"
            aria-label="Subscription lifecycle cohorts"
            tabIndex={0}
          >
            <table className="ops-table">
              <caption>
                Recorded lifecycle cohorts · bounded page {current + 1} of {pages}; dates follow the
                stated source definition.
              </caption>
              <thead>
                <tr>
                  <th scope="col">UTC source day</th>
                  <th scope="col">Observation / classification</th>
                  <th scope="col">Grants</th>
                  <th scope="col">Owners</th>
                  <th scope="col">Availability</th>
                </tr>
              </thead>
              <tbody>
                {visible.map((row, index) => (
                  <tr key={`${row.day}/${row.event}/${row.classification}/${index}`}>
                    <th scope="row">{row.day}</th>
                    <td>
                      {row.event}
                      <br />
                      {row.classification ?? 'Not classified'}
                      {row.definition && <p>{row.definition}</p>}
                    </td>
                    <td>{row.grants ?? '—'}</td>
                    <td>{row.owners ?? '—'}</td>
                    <td>
                      {row.availability}
                      {row.reason && <p>{row.reason}</p>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="row">
            <button disabled={!current} onClick={() => setPage(current - 1)}>
              Previous lifecycle page
            </button>
            <p aria-live="polite">
              Lifecycle page {current + 1} of {pages}
            </p>
            <button disabled={current + 1 >= pages} onClick={() => setPage(current + 1)}>
              Next lifecycle page
            </button>
          </div>
        </>
      )}
      {!!report.membership_inventory?.length && (
        <>
          <h3>Membership source classification</h3>
          <div
            className="table-scroll"
            role="region"
            aria-label="Membership source classification"
            tabIndex={0}
          >
            <table className="ops-table">
              <caption>
                Membership source inventory; overlapping owner classifications must not be summed
                into paid subscribers.
              </caption>
              <thead>
                <tr>
                  <th scope="col">Classification</th>
                  <th scope="col">Grants / reported value</th>
                  <th scope="col">Owners</th>
                  <th scope="col">Availability and meaning</th>
                </tr>
              </thead>
              <tbody>
                {report.membership_inventory.map((row) => (
                  <tr key={row.classification}>
                    <th scope="row">{row.classification}</th>
                    <td>{row.grants ?? row.value ?? '—'}</td>
                    <td>{row.owners ?? '—'}</td>
                    <td>
                      {row.availability ?? row.status ?? 'UNAVAILABLE'}
                      <p>{row.definition}</p>
                      {row.reason && <p>{row.reason}</p>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
      <h3>Current access observations</h3>
      <p>
        These are grant-derived access observations, separate from verified paying subscribers.
        Missing observations remain unavailable.
      </p>
      {!report.access_trends?.length ? (
        <p>No retained access observations match this window.</p>
      ) : (
        <div
          className="table-scroll"
          role="region"
          aria-label="Current access trend observations"
          tabIndex={0}
        >
          <table className="ops-table">
            <caption>Source-defined access trends; no historical state is guessed.</caption>
            <thead>
              <tr>
                <th scope="col">UTC day</th>
                <th scope="col">Distinct owners</th>
                <th scope="col">Availability and definition</th>
              </tr>
            </thead>
            <tbody>
              {report.access_trends.map((row) => (
                <tr key={row.day}>
                  <th scope="row">{row.day}</th>
                  <td>{row.owners ?? '—'}</td>
                  <td>
                    {row.availability}
                    <p>{row.definition}</p>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <h3>Access retention cohorts</h3>
      <p>
        The same source-defined entrance cohort supplies numerator and denominator. Access retention
        is not paid subscriber retention, revenue churn or conversion.
      </p>
      {!report.retention_cohorts?.length ? (
        <p>No mature retained access cohorts are available for this window.</p>
      ) : (
        <div
          className="table-scroll"
          role="region"
          aria-label="Access retention cohorts"
          tabIndex={0}
        >
          <table className="ops-table">
            <caption>
              Source-defined access entrance cohorts; maturity and suppression remain explicit.
            </caption>
            <thead>
              <tr>
                <th scope="col">UTC entrance day</th>
                <th scope="col">Entrants</th>
                <th scope="col">Retained</th>
                <th scope="col">Retention percent</th>
                <th scope="col">Availability and definition</th>
              </tr>
            </thead>
            <tbody>
              {report.retention_cohorts.map((row) => (
                <tr key={row.day}>
                  <th scope="row">{row.day}</th>
                  <td>{row.entrants ?? '—'}</td>
                  <td>{row.retained ?? '—'}</td>
                  <td>{row.retention_percent == null ? '—' : row.retention_percent + '%'}</td>
                  <td>
                    {row.availability}
                    <p>{row.definition}</p>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <h3>Source limits</h3>
      <ul>
        {report.limitations.map((item) => (
          <li key={item}>{item}</li>
        ))}
      </ul>
    </section>
  );
}
