'use client';
import Link from 'next/link';
import { useState } from 'react';
import { api } from '@/lib/client';
import { utcRange } from '@/lib/operations';
import type { ReportCatalog, DedicatedReport } from '@/lib/report-templates';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
import { ConfirmDialog } from './ConfirmDialog';
export function ReportTemplateCatalog() {
  const me = useAdmin(),
    enabled = !!me.modules?.report_templates;
  const catalog = useResource<ReportCatalog>('report-templates', enabled);
  if (!enabled) return null;
  return (
    <section className="card ops-prose">
      <h2>Dedicated report templates</h2>
      <p>
        Individual report schemas with source definitions, privacy suppression and availability.
        Actual financial or unsupported historical facts remain unavailable.
      </p>
      {catalog.loading && <p role="status">Loading authorized report definitions…</p>}
      {catalog.error && (
        <p role="alert">
          {catalog.error} <button onClick={catalog.retry}>Retry catalogue</button>
        </p>
      )}
      {catalog.data && (
        <>
          <p>
            {catalog.data.note} At most {catalog.data.maximum_rows} rows per report.
          </p>
          <div className="ops-grid">
            {catalog.data.items.map((item) => (
              <Link className="card" key={item.id} href={`/reports/templates/${item.id}`}>
                <h3>{item.title}</h3>
                <p>{item.time_semantics}</p>
                <span className="underline">Review report</span>
              </Link>
            ))}
          </div>
          {!catalog.data.items.length && (
            <p>No report read permissions are available for this account.</p>
          )}
        </>
      )}
    </section>
  );
}
export function DedicatedReportViewer({ id }: { id: string }) {
  const me = useAdmin();
  return <ReportView key={me.user_id + '/' + me.version + '/' + id} id={id} />;
}
function ReportView({ id }: { id: string }) {
  const me = useAdmin(),
    enabled = !!me.modules?.report_templates;
  const catalog = useResource<ReportCatalog>('report-templates', enabled);
  const definition = catalog.data?.items.find((item) => item.id === id);
  const [draft, setDraft] = useState(() => ({ ...utcRange(30), status: '', classification: '' }));
  const [applied, setApplied] = useState(draft),
    [confirm, setConfirm] = useState(false),
    [pending, setPending] = useState(false),
    [error, setError] = useState('');
  const allowed = enabled && !!definition && !!me.permissions?.includes(definition.permission);
  const data = useResource<DedicatedReport>(
    `report-templates/${encodeURIComponent(id)}?${new URLSearchParams(applied)}`,
    allowed,
  );
  const canExport =
    allowed && !!me.modules?.exports && !!me.permissions?.includes('reports.export');
  async function download() {
    setPending(true);
    setError('');
    try {
      const value = await api<{ filename: string; csv: string }>(
        `report-templates/${encodeURIComponent(id)}/export`,
        'POST',
        applied,
      );
      const url = URL.createObjectURL(new Blob([value.csv], { type: 'text/csv;charset=utf-8' }));
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = value.filename;
      anchor.click();
      URL.revokeObjectURL(url);
      setConfirm(false);
    } catch (problem) {
      setError(problem instanceof Error ? problem.message : 'Report export unavailable');
      setConfirm(false);
    } finally {
      setPending(false);
    }
  }
  return (
    <>
      <p className="eyebrow">Reports / Dedicated review</p>
      <h1>{definition?.title ?? 'Dedicated report'}</h1>
      <p>
        <Link className="underline" href="/report-templates">
          Authorized report catalogue
        </Link>
      </p>
      {!enabled && <p role="alert">Dedicated report review is disabled.</p>}
      {catalog.loading && <p role="status">Checking report permissions…</p>}
      {catalog.error && (
        <p role="alert">
          {catalog.error} <button onClick={catalog.retry}>Retry permissions</button>
        </p>
      )}
      {catalog.data && !definition && (
        <p role="alert">This report is unavailable or its source-read permission is missing.</p>
      )}
      {definition && (
        <>
          <section className="card ops-prose">
            <h2>Definition and source</h2>
            <p>{definition.time_semantics}</p>
            <p>{definition.provenance}</p>
            <ul>
              {definition.limitations.map((item) => (
                <li key={item}>{item}</li>
              ))}
            </ul>
          </section>
          <form
            className="card ops-prose"
            onSubmit={(event) => {
              event.preventDefault();
              setApplied(draft);
            }}
          >
            <h2>Report window and filters</h2>
            <div className="row">
              {[1, 7, 30, 90].map((days) => (
                <button
                  type="button"
                  key={days}
                  onClick={() => {
                    const next = { ...draft, ...utcRange(days) };
                    setDraft(next);
                    setApplied(next);
                  }}
                >
                  {days === 1 ? 'Today' : `Last ${days} days`}
                </button>
              ))}
            </div>
            <div className="ops-filters">
              <label>
                From (UTC)
                <input
                  required
                  type="date"
                  min="1970-01-01"
                  max={utcRange(1).until}
                  value={draft.from}
                  onChange={(event) => setDraft({ ...draft, from: event.target.value })}
                />
              </label>
              <label>
                Until (UTC)
                <input
                  required
                  type="date"
                  min="1970-01-01"
                  max={utcRange(1).until}
                  value={draft.until}
                  onChange={(event) => setDraft({ ...draft, until: event.target.value })}
                />
              </label>
              {definition.filters.includes('status') && (
                <label>
                  Exact current source state
                  <input
                    maxLength={40}
                    value={draft.status}
                    onChange={(event) => setDraft({ ...draft, status: event.target.value })}
                  />
                </label>
              )}
              {definition.filters.includes('classification') && (
                <label>
                  Membership classification
                  <select
                    value={draft.classification}
                    onChange={(event) => setDraft({ ...draft, classification: event.target.value })}
                  >
                    <option value="">All recorded classifications</option>
                    {[
                      'YEAR_ONE_PROMOTIONAL',
                      'LEGACY',
                      'UNKNOWN',
                      'PAID_VERIFIED',
                      'TRIAL',
                      'COMPLIMENTARY',
                    ].map((item) => (
                      <option key={item} value={item}>
                        {item}
                        {['PAID_VERIFIED', 'TRIAL', 'COMPLIMENTARY'].includes(item)
                          ? ' — source unavailable'
                          : ''}
                      </option>
                    ))}
                  </select>
                </label>
              )}
            </div>
            <button className="primary">Apply bounded report window</button>
          </form>
          {data.loading && <p role="status">Reading authorized aggregate source facts…</p>}
          {data.error && (
            <p role="alert">
              {data.error} <button onClick={data.retry}>Retry report</button>
            </p>
          )}
          {data.data && (
            <section className="card ops-prose">
              <h2>Report observations</h2>
              <p>
                Availability: <strong>{data.data.status}</strong> · observed {data.data.observed_at}{' '}
                · {data.data.timezone}
              </p>
              <p>
                Applied UTC window: {data.data.period.from} through {data.data.period.until}.
              </p>
              <p>{data.data.privacy}</p>
              <p>
                Missing or suppressed values are shown as —, never inferred as zero. Current
                observations and source creation/registration cohorts are distinct.
              </p>
              {data.data.rows.length ? (
                <div
                  className="table-scroll"
                  role="region"
                  aria-label={definition.title + ' data'}
                  tabIndex={0}
                >
                  <table className="ops-table">
                    <caption>
                      {definition.title} · bounded aggregate snapshot, source-specific availability
                    </caption>
                    <thead>
                      <tr>
                        {definition.columns.map((column) => (
                          <th scope="col" key={column.key}>
                            {column.key.replaceAll('_', ' ')}
                          </th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {data.data.rows.map((row, index) => (
                        <tr key={index}>
                          {definition.columns.map((column, position) =>
                            position === 0 ? (
                              <th scope="row" key={column.key}>
                                {display(row[column.key])}
                              </th>
                            ) : (
                              <td key={column.key}>{display(row[column.key])}</td>
                            ),
                          )}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              ) : (
                <p>
                  No retained source facts match this window and its applicable filters. No
                  historical values are reconstructed.
                </p>
              )}
              <details>
                <summary>Column definitions</summary>
                <dl>
                  {definition.columns.map((column) => (
                    <div key={column.key}>
                      <dt>{column.key.replaceAll('_', ' ')}</dt>
                      <dd>{column.definition}</dd>
                    </div>
                  ))}
                </dl>
              </details>
              {canExport ? (
                <>
                  <p>
                    CSV requires recent MFA and both this report’s source-read permission and export
                    permission. The export recomputes the authorized snapshot and can differ from an
                    older preview.
                  </p>
                  <button onClick={() => setConfirm(true)}>Review dedicated CSV export</button>
                </>
              ) : (
                <p>
                  CSV download additionally requires export permission and an enabled export module.
                </p>
              )}
            </section>
          )}
        </>
      )}
      {error && <p role="alert">{error}</p>}
      {confirm && (
        <ConfirmDialog title="Export dedicated report" onClose={() => setConfirm(false)}>
          <p>
            Download the {definition?.title} snapshot for {applied.from} to {applied.until} (UTC).
            The bounded export is audited. Downloaded copies cannot be remotely expired; retain them
            under approved policy.
          </p>
          <button disabled={pending} onClick={download}>
            {pending ? 'Preparing export…' : 'Confirm dedicated download'}
          </button>
        </ConfirmDialog>
      )}
    </>
  );
}
function display(value: string | number | boolean | null | undefined) {
  return value === null || value === undefined
    ? '—'
    : typeof value === 'boolean'
      ? value
        ? 'Yes'
        : 'No'
      : String(value);
}
