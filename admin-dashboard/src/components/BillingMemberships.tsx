'use client';
import Link from 'next/link';
import { useState } from 'react';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
interface Membership {
  grant_id: string;
  entitlement: string;
  source_kind: string;
  classification: string;
  provenance: string;
  campaign_id: string | null;
  starts_at: string;
  expires_at: string | null;
  revoked_at: string | null;
  observed_at: string;
  access_current: boolean;
}
interface MembershipPage {
  items: Membership[];
  next_after: string | null;
  scope: string;
  unavailable_classifications: string[];
}
export function BillingMemberships() {
  const me = useAdmin(),
    allowed = !!me.modules?.billing && !!me.permissions?.includes('finance.read');
  const [classification, setClassification] = useState(''),
    [after, setAfter] = useState('00000000-0000-0000-0000-000000000000');
  const result = useResource<MembershipPage>(
    `operations/billing/memberships?${new URLSearchParams({ classification, after })}`,
    allowed,
  );
  return (
    <>
      <p className="eyebrow">Billing / Source provenance</p>
      <h1>Membership provenance</h1>
      <p>
        Classification describes verified source evidence. Current access is a separate eligibility
        fact and does not establish paid membership.
      </p>
      <Link href="/operations/billing">Billing processing</Link>
      {!allowed ? (
        <p role="alert">Finance permission required or billing operations disabled.</p>
      ) : (
        <>
          <label className="card">
            Classification
            <select
              value={classification}
              onChange={(e) => {
                setClassification(e.target.value);
                setAfter('00000000-0000-0000-0000-000000000000');
              }}
            >
              <option value="">All classifications</option>
              {[
                'PAID_VERIFIED',
                'YEAR_ONE_PROMOTIONAL',
                'COMPLIMENTARY',
                'TRIAL',
                'LEGACY',
                'UNKNOWN',
              ].map((v) => (
                <option key={v}>{v}</option>
              ))}
            </select>
          </label>
          {result.loading && <p role="status">Loading membership provenance…</p>}
          {result.error && (
            <p role="alert">
              {result.error}
              <button onClick={result.retry}>Retry</button>
            </p>
          )}
          {result.data && (
            <section className="card ops-prose">
              <h2>Source-backed grant observations</h2>
              <p>{result.data.scope}</p>
              <ul>
                {result.data.unavailable_classifications.map((v) => (
                  <li key={v}>{v}</li>
                ))}
              </ul>
              <div
                className="table-scroll"
                role="region"
                aria-label="Membership provenance"
                tabIndex={0}
              >
                <table className="ops-table">
                  <caption>
                    Bounded grant directory; these rows are not unique subscriber totals. Scroll
                    horizontally on small screens.
                  </caption>
                  <thead>
                    <tr>
                      <th scope="col">Grant</th>
                      <th scope="col">Classification</th>
                      <th scope="col">Evidence</th>
                      <th scope="col">Current access</th>
                      <th scope="col">Source interval</th>
                    </tr>
                  </thead>
                  <tbody>
                    {result.data.items.map((v) => (
                      <tr key={v.grant_id}>
                        <th scope="row">
                          {me.permissions?.includes('subscriptions.read') ? (
                            <Link href={`/operations/grant/${v.grant_id}`}>{v.grant_id}</Link>
                          ) : (
                            v.grant_id
                          )}
                        </th>
                        <td>{v.classification}</td>
                        <td>
                          {v.provenance}
                          {v.campaign_id ? ` · ${v.campaign_id}` : ''}
                        </td>
                        <td>{v.access_current ? 'Current' : 'Not current'}</td>
                        <td>
                          {v.starts_at} to {v.expires_at ?? 'No recorded expiry'}
                          {v.revoked_at ? ` · Revoked ${v.revoked_at}` : ''}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              {!result.data.items.length && (
                <p>
                  No matching source-backed grants. An empty classification does not establish zero
                  paid, trial or complimentary memberships.
                </p>
              )}
              <button
                disabled={after === '00000000-0000-0000-0000-000000000000'}
                onClick={() => setAfter('00000000-0000-0000-0000-000000000000')}
              >
                First page
              </button>
              <button
                disabled={!result.data.next_after}
                onClick={() => setAfter(result.data!.next_after!)}
              >
                Next page
              </button>
            </section>
          )}
        </>
      )}
    </>
  );
}
