'use client';
import Link from 'next/link';
import { useState } from 'react';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
const kinds = [
  ['access-denials', 'Privileged-access denials', 'audit.read'],
  ['booking-misconduct', 'Booking safety concerns', 'bookings.read'],
  ['verification-inconsistencies', 'Verification fact differences', 'users.read'],
  ['billing-anomalies', 'Billing processing observations', 'finance.read'],
  ['account-compromise', 'Account-compromise administrative findings', 'accounts.read'],
  ['restriction-history', 'Restriction decisions', 'accounts.read'],
] as const;
interface Observation {
  reference: string;
  source_kind: string;
  classification: string;
  definition: string;
  code: string;
  state: string;
  recorded_at: string | null;
  time_status: string;
}
interface SourcePage {
  items: Observation[];
  next_after: string | null;
  observed_at: string;
  definition: string;
  scope: string;
}
interface Detail {
  record: Observation;
  observed_at: string;
  privacy: string;
  case_scope: string;
  timeline: { event: string; code: string; occurred_at: string }[];
  timeline_scope: string;
  related_cases: {
    id: string;
    category: string;
    status: string;
    priority: string;
    version: number;
  }[];
}
interface Related {
  status: string;
  reason?: string;
  definition?: string;
  timeline?: (Observation & { source_aliases: string[] })[];
  timeline_scope?: string;
  groups: { source_kind: string; items: Observation[]; scope: string }[];
}
export function InvestigationSourceWorkspace() {
  const me = useAdmin();
  return <SourceWorkspace key={me.user_id + '/' + me.version} />;
}
function SourceWorkspace() {
  const me = useAdmin();
  const available = kinds.filter((kind) => me.permissions?.includes(kind[2]));
  const allowed =
    !!me.modules?.investigation_sources && !!me.permissions?.includes('trust.investigate');
  const [kind, setKind] = useState<string>(available[0]?.[0] ?? 'access-denials');
  const [after, setAfter] = useState('');
  const [selected, setSelected] = useState('');
  const result = useResource<SourcePage>(
    `operations/investigations/sources/${kind}?${new URLSearchParams({ after, limit: '25' })}`,
    allowed,
  );
  const inspect = (value: Observation) => {
    setKind(value.source_kind);
    setAfter('');
    setSelected(value.reference);
  };
  return (
    <>
      <p className="eyebrow">Trust / Source review</p>
      <h1>Investigation sources</h1>
      <p>
        <Link className="underline" href="/investigations">
          Existing allegation investigations
        </Link>
      </p>
      <p className="ops-prose">
        Source-specific permissions and recent MFA apply to every request. Findings, observed system
        facts and unverified allegations remain distinct. These views do not authorize enforcement,
        evidence downloads, billing replay or refunds.
      </p>
      {!allowed ? (
        <p role="alert">Investigation-source review is disabled or trust permission is missing.</p>
      ) : (
        <>
          <form className="card ops-filters" onSubmit={(event) => event.preventDefault()}>
            <label>
              Source adapter
              <select
                value={kind}
                onChange={(event) => {
                  setKind(event.target.value);
                  setAfter('');
                  setSelected('');
                }}
              >
                {available.map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </label>
          </form>
          {result.loading && <p role="status">Loading authorized source observations…</p>}
          {result.error && (
            <p role="alert">
              {result.error} Original reviewer rosters and feature gates still apply.{' '}
              <button onClick={result.retry}>Retry</button>
            </p>
          )}
          {result.data && (
            <section className="card ops-prose">
              <h2>Bounded source observations</h2>
              <p>{result.data.definition}</p>
              <p>{result.data.scope}</p>
              <p>Observed {result.data.observed_at}</p>
              <SourceTable items={result.data.items} inspect={inspect} />
              {!result.data.items.length && (
                <p>
                  No visible observations in this page. Continue if a cursor is present; this is not
                  a population total.
                </p>
              )}
              <div className="row">
                <button
                  onClick={() => {
                    setAfter('');
                    result.retry();
                  }}
                >
                  First page / refresh
                </button>
                {result.data.next_after && (
                  <button onClick={() => setAfter(result.data!.next_after!)}>
                    Next bounded page
                  </button>
                )}
              </div>
            </section>
          )}
          {selected && (
            <SourceDetail
              key={kind + '/' + selected}
              kind={kind}
              reference={selected}
              inspect={inspect}
            />
          )}
        </>
      )}
    </>
  );
}
function SourceTable({
  items,
  inspect,
  label = 'Source observations',
}: {
  label?: string;
  items: Observation[];
  inspect: (value: Observation) => void;
}) {
  return (
    <div className="table-scroll" role="region" aria-label={label} tabIndex={0}>
      <table className="ops-table">
        <caption>{label} · minimized operational observations, not evidence of guilt</caption>
        <thead>
          <tr>
            <th scope="col">Reference</th>
            <th scope="col">Classification</th>
            <th scope="col">Recorded fact</th>
            <th scope="col">Source time</th>
            <th scope="col">Review</th>
          </tr>
        </thead>
        <tbody>
          {items.map((value) => (
            <tr key={value.source_kind + value.reference}>
              <th scope="row" className="ops-reference">
                {value.reference}
              </th>
              <td>{value.classification}</td>
              <td>
                {value.code} · {value.state}
              </td>
              <td>{value.recorded_at ?? 'Historical occurrence time unavailable'}</td>
              <td>
                <button onClick={() => inspect(value)}>Inspect source</button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
function SourceDetail({
  kind,
  reference,
  inspect,
}: {
  kind: string;
  reference: string;
  inspect: (value: Observation) => void;
}) {
  const [showRelated, setShowRelated] = useState(false);
  const detail = useResource<Detail>(
    `operations/investigations/sources/${kind}/${encodeURIComponent(reference)}`,
    true,
  );
  const related = useResource<Related>(
    `operations/investigations/sources/${kind}/${encodeURIComponent(reference)}/related`,
    showRelated,
  );
  return (
    <section className="card ops-prose">
      <h2>Source provenance and related records</h2>
      {detail.loading && <p role="status">Rechecking source permissions…</p>}
      {detail.error && (
        <p role="alert">
          {detail.error} <button onClick={detail.retry}>Retry source</button>
        </p>
      )}
      {detail.data && (
        <>
          <h3>{detail.data.record.classification}</h3>
          <p>{detail.data.record.definition}</p>
          <p>
            {detail.data.record.code} · {detail.data.record.state}
          </p>
          <p>
            Source time:{' '}
            {detail.data.record.recorded_at ??
              'UNAVAILABLE — current fact difference, no historical timestamp reconstructed'}
            . Observed {detail.data.observed_at}.
          </p>
          <p>{detail.data.privacy}</p>
          <h3>Recorded source timeline</h3>
          <p>{detail.data.timeline_scope}</p>
          {detail.data.timeline.length ? (
            <ol>
              {detail.data.timeline.map((event, index) => (
                <li key={event.occurred_at + '/' + index}>
                  {event.occurred_at} · {event.event} · {event.code}
                </li>
              ))}
            </ol>
          ) : (
            <p>No reliable recorded timeline is available for this current source observation.</p>
          )}
          <h3>Existing case navigation</h3>
          <p>{detail.data.case_scope}</p>
          {detail.data.related_cases.length ? (
            <ul>
              {detail.data.related_cases.map((value) => (
                <li key={value.id}>
                  <Link
                    className="underline"
                    href={
                      value.category === 'billing'
                        ? `/operations/billing/${reference}`
                        : `/support/${value.id}`
                    }
                  >
                    {value.category} · {value.status} · {value.priority} · {value.id}
                  </Link>
                </li>
              ))}
            </ul>
          ) : (
            <p>No visible linked cases in this bounded view.</p>
          )}
          <button
            onClick={() => {
              setShowRelated(true);
              if (showRelated) related.retry();
            }}
          >
            Review bounded related source observations
          </button>
        </>
      )}
      {related.loading && <p role="status">Reauthorizing related sources…</p>}
      {related.error && (
        <p role="alert">
          {related.error} <button onClick={related.retry}>Retry related sources</button>
        </p>
      )}
      {related.data && (
        <>
          <p>
            {related.data.status} · {related.data.reason ?? related.data.definition}
          </p>
          <h3>Bounded correlated timeline</h3>
          <p>{related.data.timeline_scope}</p>
          {related.data.timeline?.length ? (
            <ol>
              {related.data.timeline.map((value) => (
                <li key={value.source_kind + value.reference}>
                  {value.recorded_at ?? 'Historical time unavailable'} · {value.classification} ·{' '}
                  {value.code} · source views: {value.source_aliases.join(', ')}
                </li>
              ))}
            </ol>
          ) : (
            <p>No visible timestamped or current observations in this bounded correlation.</p>
          )}
          {related.data.groups.map((group) => (
            <section key={group.source_kind}>
              <h3>{group.source_kind.replaceAll('-', ' ')}</h3>
              <p>{group.scope}</p>
              <SourceTable
                items={group.items}
                inspect={inspect}
                label={group.source_kind.replaceAll('-', ' ') + ' observations'}
              />
              {!group.items.length && (
                <p>No visible matching observations in this bounded source view.</p>
              )}
            </section>
          ))}
        </>
      )}
    </section>
  );
}
