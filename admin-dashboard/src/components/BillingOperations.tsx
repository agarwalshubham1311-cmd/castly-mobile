'use client';
import Link from 'next/link';
import { useState } from 'react';
import { BillingCases } from './BillingCases';
import { BillingIssueOverview, type IssueSummary } from './BillingIssues';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
interface ProcessingRecord {
  id: string;
  kind: string;
  state: string;
  observed_state?: string;
  outcome_code: string;
  attempts: number;
  created_at: string;
  updated_at: string;
  lease_until: string;
  provider_reference: string;
}
interface Directory {
  issue_summary: IssueSummary;
  case_workload: Record<string, number>;
  case_totals: { status: string; value: number; updated_at: string }[];
  items: ProcessingRecord[];
  next_before_at: string | null;
  next_before_id: string | null;
  counters: { kind: string; state: string; value: number; updated_at: string }[];
  counter_scope: string;
  age_scope: string;
}
interface Detail {
  record: ProcessingRecord;
  timeline: { id: string; event: string; code: string; occurred_at: string }[];
  timeline_capped: boolean;
  provenance: string;
}
export function BillingOperations({ id }: { id?: string }) {
  const me = useAdmin();
  const allowed = !!me.modules?.billing && !!me.permissions?.includes('finance.read');
  const [state, setState] = useState(''),
    [kind, setKind] = useState(''),
    [hours, setHours] = useState('0'),
    [cursor, setCursor] = useState<{ beforeAt: string; beforeId: string } | null>(null);
  const query = new URLSearchParams({ state, kind, olderHours: hours, ...(cursor ?? {}) });
  const listing = useResource<Directory>(`operations/billing?${query}`, allowed && !id);
  const detail = useResource<Detail>(`operations/billing/${id}`, allowed && !!id);
  const loading = id ? detail.loading : listing.loading,
    error = id ? detail.error : listing.error;
  return (
    <>
      <p className="eyebrow">Operations / Billing</p>
      <h1>{id ? 'Billing processing history' : 'Billing processing'}</h1>
      <p>
        Minimized processing observations. Active access does not prove paid membership. No provider
        replay, entitlement override or refund controls are available here.
      </p>
      <p>
        <Link href="/operations/billing/memberships">Membership provenance</Link> ·{' '}
        <Link href="/operations/billing/issues">Unresolved billing issues</Link>
      </p>
      {!allowed ? (
        <p role="alert">Finance permission required or billing operations disabled.</p>
      ) : (
        <>
          {loading && <p role="status">Loading billing metadata…</p>}
          {error && (
            <p role="alert">
              {error}
              <button onClick={id ? detail.retry : listing.retry}>Retry</button>
            </p>
          )}
          {!id && (
            <form className="card ops-filters" onSubmit={(e) => e.preventDefault()}>
              <label>
                Recorded state
                <select
                  value={state}
                  onChange={(e) => {
                    setState(e.target.value);
                    setCursor(null);
                  }}
                >
                  <option value="">All states</option>
                  {[
                    'STARTED',
                    'SUCCEEDED',
                    'RETRYABLE_FAILURE',
                    'TERMINAL_FAILURE',
                    'UNCERTAIN',
                  ].map((v) => (
                    <option key={v}>{v}</option>
                  ))}
                </select>
              </label>
              <label>
                Processing kind
                <select
                  value={kind}
                  onChange={(e) => {
                    setKind(e.target.value);
                    setCursor(null);
                  }}
                >
                  <option value="">All kinds</option>
                  {['VERIFY', 'RTDN', 'RECONCILE'].map((v) => (
                    <option key={v}>{v}</option>
                  ))}
                </select>
              </label>
              <label>
                Minimum operation age
                <select
                  value={hours}
                  onChange={(e) => {
                    setHours(e.target.value);
                    setCursor(null);
                  }}
                >
                  {[
                    ['0', 'Any age'],
                    ['1', '1 hour'],
                    ['24', '24 hours'],
                    ['168', '7 days'],
                  ].map(([v, label]) => (
                    <option key={v} value={v}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
            </form>
          )}
          {listing.data && !id && (
            <>
              <BillingIssueOverview value={listing.data.issue_summary} />
              <section className="card ops-prose">
                <h2>Finance case workload</h2>
                <div className="ops-grid">
                  {Object.entries(listing.data.case_workload).map(([key, value]) => (
                    <div key={key}>
                      <h3>{key.replaceAll('_', ' ')}</h3>
                      <p>{value}</p>
                    </div>
                  ))}
                </div>
                <p>
                  Exact current case counters. Recorded processing outcomes and administrative
                  resolutions are separate.
                </p>
              </section>
              <section className="card">
                <h2>Recorded state totals</h2>
                <p>{listing.data.counter_scope}</p>
                <div className="ops-grid">
                  {listing.data.counters.map((c) => (
                    <div key={c.kind + c.state}>
                      <h3>
                        {c.kind} · {c.state}
                      </h3>
                      <p>{c.value}</p>
                      <small>Updated {c.updated_at}</small>
                    </div>
                  ))}
                </div>
                {!listing.data.counters.length && (
                  <p>
                    No processing observations recorded since ledger installation. This is not
                    evidence of historical success.
                  </p>
                )}
              </section>
              <section className="card">
                <h2>Filtered processing directory</h2>
                <p>{listing.data.age_scope}</p>
                <div
                  className="table-scroll"
                  role="region"
                  aria-label="Billing processing directory"
                  tabIndex={0}
                >
                  <table className="ops-table">
                    <caption>
                      Bounded preview, separate from totals. Scroll horizontally on small screens.
                    </caption>
                    <thead>
                      <tr>
                        <th scope="col">Operation</th>
                        <th scope="col">Kind</th>
                        <th scope="col">Observed state</th>
                        <th scope="col">Attempts</th>
                        <th scope="col">Created (UTC)</th>
                      </tr>
                    </thead>
                    <tbody>
                      {listing.data.items.map((v) => (
                        <tr key={v.id}>
                          <th scope="row">
                            <Link href={`/operations/billing/${v.id}`}>{v.id}</Link>
                          </th>
                          <td>{v.kind}</td>
                          <td>{v.observed_state ?? v.state}</td>
                          <td>{v.attempts}</td>
                          <td>{v.created_at}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                {!listing.data.items.length && <p>No matching recorded processing operations.</p>}
                <button disabled={!cursor} onClick={() => setCursor(null)}>
                  First page
                </button>
                <button
                  disabled={!listing.data.next_before_id || !listing.data.next_before_at}
                  onClick={() =>
                    setCursor({
                      beforeAt: listing.data!.next_before_at!,
                      beforeId: listing.data!.next_before_id!,
                    })
                  }
                >
                  Next page
                </button>
              </section>
            </>
          )}
          {detail.data && id && <BillingCases key={me.user_id + '/' + id} operation={id} />}
          {detail.data && id && (
            <section className="card">
              <h2>
                {detail.data.record.kind} · {detail.data.record.state}
              </h2>
              <p>{detail.data.provenance}</p>
              <dl>
                <dt>Provider reference prefix</dt>
                <dd>{detail.data.record.provider_reference}</dd>
                <dt>Outcome code</dt>
                <dd>{detail.data.record.outcome_code}</dd>
                <dt>Attempts</dt>
                <dd>{detail.data.record.attempts}</dd>
                <dt>Created (UTC)</dt>
                <dd>{detail.data.record.created_at}</dd>
                <dt>Last observed update (UTC)</dt>
                <dd>{detail.data.record.updated_at}</dd>
              </dl>
              <h3>Immutable processing observations</h3>
              <ol>
                {detail.data.timeline.map((e) => (
                  <li key={e.id}>
                    {e.occurred_at} · {e.event} · {e.code}
                  </li>
                ))}
              </ol>
              {detail.data.timeline_capped && (
                <p>
                  Only the latest 100 observations are displayed; this is not the complete history.
                </p>
              )}
              <Link href="/operations/billing">Back to billing processing</Link>
            </section>
          )}
        </>
      )}
    </>
  );
}
