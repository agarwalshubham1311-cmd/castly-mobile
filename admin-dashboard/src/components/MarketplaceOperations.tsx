'use client';
import { useState } from 'react';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { api } from '@/lib/client';
import {
  directories,
  caseStates,
  type Kind,
  type OperationRecord,
  type SupportCase,
} from '@/lib/operations';
import type { Page } from '@/lib/users';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
import { TrustReview } from './TrustReview';
import { ConfirmDialog } from './ConfirmDialog';
const zero = '00000000-0000-0000-0000-000000000000';
function Notice({
  allowed,
  error,
  loading,
  retry,
}: {
  allowed: boolean;
  error: string;
  loading: boolean;
  retry: () => void;
}) {
  if (!allowed)
    return <p role="alert">Permission required or module disabled. Contact an administrator.</p>;
  if (error)
    return (
      <div role="alert">
        <p>{error}</p>
        <button onClick={retry}>Retry</button>
      </div>
    );
  if (loading)
    return (
      <p role="status" className="card">
        Loading current operational records…
      </p>
    );
  return null;
}
export function OperationsDirectory({ kind }: { kind: Kind }) {
  const me = useAdmin(),
    contract = directories[kind],
    allowed = !!me.modules?.operations && !!me.permissions?.includes(contract.permission);
  const [filter, setFilter] = useState({
      status: '',
      category: '',
      reference: '',
      from: '',
      until: '',
      scheduled: '',
    }),
    [applied, setApplied] = useState(''),
    [after, setAfter] = useState(zero);
  const result = useResource<Page<OperationRecord>>(
    `operations/directory/${kind}?after=${after}${applied}`,
    allowed,
  );
  return (
    <>
      <p className="eyebrow">Marketplace / Oversight</p>
      <h1>{contract.title}</h1>
      <p className="muted">
        Read-only source facts. Existing participant, reviewer and account policies remain
        authoritative.
      </p>
      <Notice allowed={allowed} {...result} />
      {allowed && (
        <>
          <form
            className="card"
            onSubmit={(e) => {
              e.preventDefault();
              setAfter(zero);
              setApplied(
                '&' + new URLSearchParams(Object.entries(filter).filter(([, v]) => !!v)).toString(),
              );
            }}
          >
            <div className="ops-filters">
              <label>
                Status
                <select
                  value={filter.status}
                  onChange={(e) => setFilter({ ...filter, status: e.target.value })}
                >
                  <option value="">All statuses</option>
                  {contract.statuses.map((s) => (
                    <option key={s}>{s}</option>
                  ))}
                </select>
              </label>
              <label>
                Category / product / source
                <input
                  maxLength={80}
                  value={filter.category}
                  onChange={(e) => setFilter({ ...filter, category: e.target.value })}
                />
              </label>
              <label>
                Exact record or participant UUID
                <input
                  value={filter.reference}
                  pattern="[0-9a-fA-F-]{36}"
                  onChange={(e) => setFilter({ ...filter, reference: e.target.value })}
                />
              </label>
              <label>
                Created from (UTC)
                <input
                  type="date"
                  value={filter.from}
                  onChange={(e) => setFilter({ ...filter, from: e.target.value })}
                />
              </label>
              <label>
                Created until (UTC)
                <input
                  type="date"
                  value={filter.until}
                  onChange={(e) => setFilter({ ...filter, until: e.target.value })}
                />
              </label>
              {kind === 'booking' && (
                <label>
                  Scheduled date
                  <input
                    type="date"
                    value={filter.scheduled}
                    onChange={(e) => setFilter({ ...filter, scheduled: e.target.value })}
                  />
                </label>
              )}
            </div>
            <button className="primary">Apply filters</button>
          </form>
          {result.data && (
            <div className="card">
              <div className="table-wrap">
                <table>
                  <caption>{contract.title} · bounded page, up to 25 records</caption>
                  <thead>
                    <tr>
                      <th>Reference</th>
                      <th>Status</th>
                      <th>Category</th>
                      <th>Created / scheduled</th>
                    </tr>
                  </thead>
                  <tbody>
                    {result.data.items.map((v) => (
                      <tr key={v.id}>
                        <td>
                          <Link href={`/operations/${kind}/${v.id}`}>{v.id}</Link>
                        </td>
                        <td>
                          <span className="badge">{v.status}</span>
                        </td>
                        <td>{v.category}</td>
                        <td>
                          {v.created_at.slice(0, 10)}
                          {v.scheduled_date && <div>{v.scheduled_date}</div>}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              {!result.data.items.length && <p>No matching records.</p>}
              <div className="row">
                <button onClick={() => setAfter(zero)} disabled={after === zero}>
                  First page
                </button>
                <button
                  disabled={!result.data.next_after}
                  onClick={() => setAfter(result.data!.next_after!)}
                >
                  Next page
                </button>
              </div>
            </div>
          )}
        </>
      )}
    </>
  );
}
interface Detail {
  record: OperationRecord;
  timeline: { id: number; status: string; occurred_at: string }[];
  cases: SupportCase[];
  timeline_note: string;
  evidence: string;
}
export function OperationDetail({ kind, id }: { kind: Kind; id: string }) {
  const router = useRouter();
  const me = useAdmin(),
    allowed = !!me.modules?.operations && !!me.permissions?.includes(directories[kind].permission),
    result = useResource<Detail>(`operations/directory/${kind}/${id}`, allowed);
  const [creating, setCreating] = useState(false),
    [error, setError] = useState('');
  async function create() {
    try {
      const v = await api<SupportCase>('operations/cases', 'POST', {
        request_key: crypto.randomUUID(),
        category: kind === 'grant' ? 'subscription' : kind,
        resource_id: id,
        priority: 'NORMAL',
      });
      router.push('/support/' + v.id);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Case creation failed');
    } finally {
      setCreating(false);
    }
  }
  return (
    <>
      <Link href={`/operations/${kind}`}>Back to {directories[kind].title}</Link>
      <h1>Record oversight</h1>
      <p className="ops-reference">{id}</p>
      <Notice allowed={allowed} {...result} />
      {result.data && (
        <>
          <section className="card">
            <h2>{result.data.record.status}</h2>
            <dl>
              <dt>Category</dt>
              <dd>{result.data.record.category}</dd>
              <dt>Client / owner</dt>
              <dd>
                {result.data.record.client_id ? (
                  <Link href={'/users/' + result.data.record.client_id}>
                    {result.data.record.client_id}
                  </Link>
                ) : (
                  'Not applicable'
                )}
              </dd>
              <dt>Talent / subject</dt>
              <dd>
                {result.data.record.talent_id ? (
                  <Link href={'/users/' + result.data.record.talent_id}>
                    {result.data.record.talent_id}
                  </Link>
                ) : (
                  'Not applicable'
                )}
              </dd>
              <dt>Source update</dt>
              <dd>{result.data.record.updated_at}</dd>
            </dl>
            <h3>Minimized source facts</h3>
            <dl>
              {Object.entries(JSON.parse(result.data.record.facts) as Record<string, unknown>).map(
                ([key, value]) => (
                  <div key={key}>
                    <dt>{key.replaceAll('_', ' ')}</dt>
                    <dd>{String(value ?? 'Unavailable')}</dd>
                  </div>
                ),
              )}
            </dl>
          </section>
          <section className="card">
            <h2>Lifecycle timeline</h2>
            <p>{result.data.timeline_note}</p>
            <ol>
              {result.data.timeline.map((v) => (
                <li key={v.id}>
                  {v.status} · {v.occurred_at}
                </li>
              ))}
            </ol>
          </section>
          <section className="card">
            <h2>Privacy and assistance</h2>
            <p>{result.data.evidence}</p>
            <p>
              No booking override, amount change, refund or account enforcement is available here.
            </p>
            {me.permissions?.includes('support.manage') && kind !== 'grant' && (
              <button onClick={() => setCreating(true)}>Open support case</button>
            )}
            {error && <p role="alert">{error}</p>}
            <ul>
              {result.data.cases.map((v) => (
                <li key={v.id}>
                  <Link href={'/support/' + v.id}>
                    {v.status} · {v.id}
                  </Link>
                </li>
              ))}
            </ul>
          </section>
        </>
      )}
      {(kind === 'dispute' || kind === 'report') && result.data && (
        <TrustReview kind={kind} id={id} />
      )}
      {creating && (
        <ConfirmDialog title="Open a confidential support case" onClose={() => setCreating(false)}>
          <p>This coordinates assistance only. Recent MFA and source access are required.</p>
          <button onClick={create}>Confirm case creation</button>
        </ConfirmDialog>
      )}
    </>
  );
}
export function SupportDirectory() {
  const me = useAdmin(),
    allowed = !!me.modules?.operations && !!me.permissions?.includes('support.read');
  const [after, setAfter] = useState(zero),
    [status, setStatus] = useState('');
  const result = useResource<Page<SupportCase>>(
    `operations/cases?after=${after}&status=${status}`,
    allowed,
  );
  return (
    <>
      <p className="eyebrow">Operations / Support</p>
      <h1>Support cases</h1>
      <p>
        Operational coordination. SLA targets are unconfigured; no deadlines or penalties are
        inferred.
      </p>
      <Notice allowed={allowed} {...result} />
      {allowed && (
        <label>
          Status
          <select
            value={status}
            onChange={(e) => {
              setStatus(e.target.value);
              setAfter(zero);
            }}
          >
            <option value="">All statuses</option>
            {caseStates.map((v) => (
              <option key={v}>{v}</option>
            ))}
          </select>
        </label>
      )}
      {result.data && (
        <section className="card">
          <div className="table-wrap">
            <table>
              <caption>Confidential cases · bounded page</caption>
              <thead>
                <tr>
                  <th>Case</th>
                  <th>Status</th>
                  <th>Priority</th>
                  <th>Assignment</th>
                </tr>
              </thead>
              <tbody>
                {result.data.items.map((v) => (
                  <tr key={v.id}>
                    <td>
                      <Link href={'/support/' + v.id}>{v.id}</Link>
                      <div>{v.category}</div>
                    </td>
                    <td>{v.status}</td>
                    <td>{v.priority}</td>
                    <td>{v.assigned_to ?? 'Unassigned'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!result.data.items.length && <p>No matching support cases.</p>}
          <button
            disabled={!result.data.next_after}
            onClick={() => setAfter(result.data!.next_after!)}
          >
            Next page
          </button>
          <button disabled={after === zero} onClick={() => setAfter(zero)}>
            First page
          </button>
        </section>
      )}
    </>
  );
}
interface CaseDetail {
  record: SupportCase;
  history: {
    id: number;
    status: string;
    assigned_to: string | null;
    version: number;
    occurred_at: string;
  }[];
  notes: { id: string; note: string; created_at: string }[];
  sla: string;
}
export function SupportDetail({ id }: { id: string }) {
  const me = useAdmin(),
    allowed = !!me.modules?.operations && !!me.permissions?.includes('support.read'),
    result = useResource<CaseDetail>('operations/cases/' + id, allowed);
  const [status, setStatus] = useState('IN_PROGRESS'),
    [assigned, setAssigned] = useState(''),
    [note, setNote] = useState(''),
    [error, setError] = useState(''),
    [pending, setPending] = useState(false),
    [confirm, setConfirm] = useState(false);
  async function change() {
    setPending(true);
    setError('');
    try {
      await api('operations/cases/' + id, 'PATCH', {
        version: result.data!.record.version,
        status,
        assigned_to: assigned || result.data!.record.assigned_to || me.user_id,
        priority: result.data!.record.priority,
      });
      setConfirm(false);
      result.retry();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Change failed');
    } finally {
      setPending(false);
    }
  }
  async function addNote() {
    setPending(true);
    setError('');
    try {
      await api('operations/cases/' + id + '/notes', 'POST', {
        request_key: crypto.randomUUID(),
        note,
      });
      setNote('');
      result.retry();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Note failed');
    } finally {
      setPending(false);
    }
  }
  return (
    <>
      <Link href="/support">Back to support cases</Link>
      <h1>Support investigation</h1>
      <p className="ops-reference">{id}</p>
      <Notice allowed={allowed} {...result} />
      {error && <p role="alert">{error}</p>}
      {result.data && (
        <>
          <section className="card">
            <h2>{result.data.record.status}</h2>
            <p>
              {result.data.record.category} · {result.data.record.priority} · version{' '}
              {result.data.record.version}
            </p>
            <p>Related reference: {result.data.record.resource_id}</p>
            <p>{result.data.sla}</p>
            <p>Assigned to: {result.data.record.assigned_to ?? 'Unassigned'}</p>
          </section>
          <section className="card">
            <h2>Assignment and state history</h2>
            <ol>
              {result.data.history.map((v) => (
                <li key={v.id}>
                  v{v.version}: {v.status} · {v.assigned_to ?? 'Unassigned'} · {v.occurred_at}
                </li>
              ))}
            </ol>
          </section>
          {me.permissions?.includes('support.manage') && (
            <section className="card">
              <h2>Guarded case transition</h2>
              <p>
                Assignment, progression, waiting, escalation, resolution, closure and reopening are
                checked by Spring and PostgreSQL. Conflicts require a reload.
              </p>
              <label>
                New status
                <select value={status} onChange={(e) => setStatus(e.target.value)}>
                  {caseStates.map((v) => (
                    <option key={v}>{v}</option>
                  ))}
                </select>
              </label>
              <label>
                Active support administrator UUID (blank keeps current or assigns me)
                <input value={assigned} onChange={(e) => setAssigned(e.target.value)} />
              </label>
              <button disabled={pending} onClick={() => setConfirm(true)}>
                Review transition
              </button>
            </section>
          )}
          <section className="card">
            <h2>Confidential internal notes</h2>
            <p>Never included in reports, analytics or participant messages.</p>
            <ul>
              {result.data.notes.map((v) => (
                <li key={v.id}>
                  {v.note}
                  <div className="muted">{v.created_at}</div>
                </li>
              ))}
            </ul>
            {me.permissions?.includes('support.manage') && (
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  void addNote();
                }}
              >
                <label>
                  Investigation note
                  <textarea
                    required
                    minLength={3}
                    maxLength={2000}
                    value={note}
                    onChange={(e) => setNote(e.target.value)}
                  />
                </label>
                <button disabled={pending}>Append note</button>
              </form>
            )}
          </section>
        </>
      )}
      {confirm && (
        <ConfirmDialog
          title="Confirm operational case transition"
          onClose={() => setConfirm(false)}
        >
          <p>
            Move to {status} using version {result.data?.record.version}. This changes no
            participant or financial authority.
          </p>
          <button disabled={pending} onClick={change}>
            Confirm
          </button>
        </ConfirmDialog>
      )}
    </>
  );
}
export function OperationsOverview() {
  const me = useAdmin(),
    allowed = !!me.modules?.operations && !!me.permissions?.includes('operations.read'),
    result = useResource<Record<string, string>>('operations/health', allowed);
  return (
    <>
      <p className="eyebrow">Operations studio</p>
      <h1>Marketplace operations</h1>
      <p>
        Permission-aware oversight. Source facts remain distinct from allegations and unavailable
        telemetry.
      </p>
      <div className="ops-grid">
        {Object.entries(directories)
          .filter(([, v]) => me.permissions?.includes(v.permission))
          .map(([key, v]) => (
            <Link className="card" key={key} href={'/operations/' + key}>
              <h2>{v.title}</h2>
              <p>Review bounded directory and source lifecycle.</p>
            </Link>
          ))}
        {me.permissions?.includes('support.read') && (
          <Link className="card" href="/support">
            <h2>Support cases</h2>
            <p>Assignment, escalation and investigation.</p>
          </Link>
        )}
      </div>
      <section className="card">
        <h2>Operational health</h2>
        <Notice allowed={allowed} {...result} />
        {result.data && (
          <dl>
            {Object.entries(result.data).map(([k, v]) => (
              <div key={k}>
                <dt>{k.replaceAll('_', ' ')}</dt>
                <dd>{v}</dd>
              </div>
            ))}
          </dl>
        )}
      </section>
      <section className="card">
        <h2>Existing trust and account workflows</h2>
        <Link href="/account-queues">Restrictions, approvals and appeals</Link>
        <p>
          Billing reconciliation, worker diagnostics and private evidence require their dedicated
          reviewed contracts. No send, replay or SQL execution controls are exposed.
        </p>
      </section>
    </>
  );
}
