'use client';
import type { OperationalHealthReport } from '@/lib/phase7-final';
export function OperationalHealth({ value }: { value: OperationalHealthReport }) {
  const oldest = value.oldest_pending[0];
  return (
    <div className="ops-prose">
      <p>
        Observed {value.observed_at} (UTC). Health is a successful current request observation, not
        a historical uptime guarantee.
      </p>
      <div className="ops-grid">
        <article className="card">
          <h3>Business API</h3>
          <p>{value.api}</p>
        </article>
        <article className="card">
          <h3>Restricted database read</h3>
          <p>{value.database}</p>
        </article>
        <article className="card">
          <h3>Oldest pending work</h3>
          {oldest ? (
            <p>
              {oldest.state} · {oldest.channel}
              <br />
              {typeof oldest.age_seconds === 'number' &&
              Number.isFinite(oldest.age_seconds) &&
              oldest.age_seconds >= 0
                ? Math.floor(Number(oldest.age_seconds)) + ' seconds'
                : 'Age unavailable'}
              <br />
              Source updated {oldest.updated_at}
            </p>
          ) : (
            <p>No retained pending job is observed. This does not prove delivery success.</p>
          )}
        </article>
      </div>
      <p>{value.oldest_pending_scope}</p>
      <h3>Queue states</h3>
      <p>{value.queue_scope}</p>
      {!value.queue_states.length ? (
        <p>No retained queue records are observed.</p>
      ) : (
        <div className="table-scroll" role="region" aria-label="Queue telemetry" tabIndex={0}>
          <table className="ops-table">
            <caption>
              Transactionally maintained retained queue counts, separate from recipient or delivery
              outcomes.
            </caption>
            <thead>
              <tr>
                <th scope="col">Channel</th>
                <th scope="col">State</th>
                <th scope="col">Retained jobs</th>
                <th scope="col">Source updated</th>
              </tr>
            </thead>
            <tbody>
              {value.queue_states.map((row) => (
                <tr key={row.channel + '/' + row.state}>
                  <th scope="row">{row.channel}</th>
                  <td>{row.state}</td>
                  <td>{row.value}</td>
                  <td>{row.updated_at}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <h3>Current process observations</h3>
      <p>{value.http_scope}</p>
      <dl className="ops-data">
        <dt>Completed requests</dt>
        <dd>{value.http_requests}</dd>
        <dt>Completed server errors</dt>
        <dd>{value.http_server_errors}</dd>
        <dt>Mean completed-request latency (ms)</dt>
        <dd>{value.http_mean_latency_ms}</dd>
        <dt>External and cross-replica SLOs</dt>
        <dd>
          UNAVAILABLE. Process-local observations are not fleet-wide latency, error or uptime
          measurements.
        </dd>
      </dl>
      <h3>Durable observed scheduler failures</h3>
      <p>{value.scheduler_failure_scope}</p>
      {!value.scheduler_failures.length ? (
        <p>
          No retained failure observations match the monitoring window. Missing outage observations
          are not a zero-failure guarantee.
        </p>
      ) : (
        <div
          className="table-scroll"
          role="region"
          aria-label="Durable scheduler failures"
          tabIndex={0}
        >
          <table className="ops-table">
            <caption>
              Sanitized failure categories only; no payload, recipient or stack trace.
            </caption>
            <thead>
              <tr>
                <th scope="col">UTC day / operation</th>
                <th scope="col">Safe failure category</th>
                <th scope="col">Observed failures</th>
                <th scope="col">Source updated</th>
              </tr>
            </thead>
            <tbody>
              {value.scheduler_failures.map((row) => (
                <tr key={row.day + '/' + row.operation + '/' + row.code}>
                  <th scope="row">
                    {row.day}
                    <br />
                    {row.operation}
                  </th>
                  <td>{row.code}</td>
                  <td>{row.value}</td>
                  <td>{row.updated_at}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <p>{value.sla}</p>
    </div>
  );
}
