'use client';
import Link from 'next/link';
import { useState } from 'react';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
export interface IssueSummary {
  unresolved_total: number;
  oldest_operation: string | null;
  oldest_opened_at: string | null;
  oldest_status: string;
  oldest_age_seconds: number | null;
  observed_at: string;
  scope: string;
  oldest_scope: string;
}
interface Issue {
  id: string;
  due_epoch: number;
  opened_at: string;
  active_case: string | null;
  kind: string;
  state: string;
  review_state: string;
  outcome_code: string;
  revision: number;
}
interface Page {
  items: Issue[];
  summary: IssueSummary;
  scanned: number;
  scan_scope: string;
  next_after_epoch: number | null;
  next_after_opened: string | null;
  next_after_id: string | null;
}
export function BillingIssueOverview({ value }: { value: IssueSummary }) {
  return (
    <section className="card ops-prose">
      <h2>Unresolved reconciliation issues</h2>
      <p>
        <strong>{value.unresolved_total}</strong> currently observed unresolved issues.
      </p>
      <p>{value.scope}</p>
      <p>Observed {value.observed_at}.</p>
      <h3>Oldest unresolved observation</h3>
      {value.oldest_status === 'AVAILABLE' && value.oldest_operation ? (
        <p>
          <Link className="underline" href={`/operations/billing/${value.oldest_operation}`}>
            Open oldest issue
          </Link>{' '}
          · first observed opening {value.oldest_opened_at} (UTC) ·{' '}
          {value.oldest_age_seconds === null
            ? 'Age unavailable'
            : Math.floor(value.oldest_age_seconds / 60) + ' minutes unresolved'}
        </p>
      ) : (
        <p>
          {value.oldest_status === 'EMPTY'
            ? 'No currently observed unresolved issues.'
            : 'Unavailable within the bounded oldest-issue lookup.'}
        </p>
      )}
      <p>{value.oldest_scope}</p>
    </section>
  );
}
export function BillingIssues() {
  const me = useAdmin(),
    allowed = !!me.modules?.billing && !!me.permissions?.includes('finance.read');
  const [kind, setKind] = useState(''),
    [state, setState] = useState(''),
    [hours, setHours] = useState('0'),
    [cursor, setCursor] = useState<{
      afterEpoch: string;
      afterOpened: string;
      afterId: string;
    } | null>(null);
  const result = useResource<Page>(
    `operations/billing/issues?${new URLSearchParams({ kind, state, olderHours: hours, ...(cursor ?? {}) })}`,
    allowed,
  );
  return (
    <>
      <p className="eyebrow">Billing / Reconciliation</p>
      <h1>Unresolved billing issues</h1>
      <p>
        Operational review queue. A reviewed finding and a verified provider outcome are separate
        facts. Source revision changes can require another review.
      </p>
      <p>
        <Link className="underline" href="/operations/billing">
          Processing directory
        </Link>{' '}
        ·{' '}
        <Link className="underline" href="/operations/billing/memberships">
          Membership provenance
        </Link>
      </p>
      {!allowed ? (
        <p role="alert">Finance permission required or billing operations disabled.</p>
      ) : (
        <>
          <form className="card ops-filters" onSubmit={(e) => e.preventDefault()}>
            <label>
              Issue source kind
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
              Issue source outcome
              <select
                value={state}
                onChange={(e) => {
                  setState(e.target.value);
                  setCursor(null);
                }}
              >
                <option value="">All outcomes</option>
                {['STARTED', 'SUCCEEDED', 'RETRYABLE_FAILURE', 'TERMINAL_FAILURE', 'UNCERTAIN'].map(
                  (v) => (
                    <option key={v}>{v}</option>
                  ),
                )}
              </select>
            </label>
            <label>
              Minimum unresolved age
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
          {result.loading && <p role="status">Loading bounded billing issues…</p>}
          {result.error && (
            <p role="alert">
              {result.error}
              <button onClick={result.retry}>Retry issues</button>
            </p>
          )}
          {result.data && (
            <>
              <BillingIssueOverview value={result.data.summary} />
              <section className="card ops-prose">
                <h2>Scoped issue preview</h2>
                <p>{result.data.scan_scope}</p>
                <p>
                  Examined {result.data.scanned} projection candidates. Totals are unfiltered; this
                  page is filtered.
                </p>
                <div
                  className="table-scroll"
                  role="region"
                  aria-label="Unresolved billing issues"
                  tabIndex={0}
                >
                  <table className="ops-table">
                    <caption>
                      Indexed bounded issue cursor; scroll horizontally on small screens.
                    </caption>
                    <thead>
                      <tr>
                        <th scope="col">Issue</th>
                        <th scope="col">Source</th>
                        <th scope="col">Review</th>
                        <th scope="col">First observed opening (UTC)</th>
                      </tr>
                    </thead>
                    <tbody>
                      {result.data.items.map((v) => (
                        <tr key={v.id}>
                          <th scope="row">
                            <Link className="underline" href={`/operations/billing/${v.id}`}>
                              {v.id}
                            </Link>
                          </th>
                          <td>
                            {v.kind} · {v.state} · revision {v.revision}
                          </td>
                          <td>{v.review_state}</td>
                          <td>{v.opened_at}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                {!result.data.items.length && (
                  <p>
                    No matching issues in this bounded page. Continue when a cursor is available, or
                    return to the first page.
                  </p>
                )}
                <button disabled={!cursor} onClick={() => setCursor(null)}>
                  First issue page
                </button>
                <button
                  disabled={!result.data.next_after_id}
                  onClick={() => {
                    const d = result.data!;
                    if (d.next_after_epoch !== null && d.next_after_opened && d.next_after_id)
                      setCursor({
                        afterEpoch: String(d.next_after_epoch),
                        afterOpened: d.next_after_opened,
                        afterId: d.next_after_id,
                      });
                  }}
                >
                  Next issue page
                </button>
              </section>
            </>
          )}
        </>
      )}
    </>
  );
}
