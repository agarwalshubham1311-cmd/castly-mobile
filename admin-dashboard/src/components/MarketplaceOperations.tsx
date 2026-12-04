'use client';
import { useRef, useState } from 'react';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { api } from '@/lib/client';
import {
  directories,
  cancellationCodes,
  caseStates,
  type Kind,
  type OperationRecord,
  type SupportCase,
} from '@/lib/operations';
import type { Page } from '@/lib/users';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
import { TrustReview } from './TrustReview';
import { CaseSupportConsole } from './CaseSupportConsole';
import { ConfirmDialog } from './ConfirmDialog';
import { MaintenanceStatus } from './MaintenanceStatus';
import { OperationalHealth } from './OperationalHealth';
import type { OperationalHealthReport } from '@/lib/phase7-final';
import { BillingIssueOverview, type IssueSummary } from './BillingIssues';
// A retry after a lost response reuses the same actor-bound key; a different intent gets a new key.
function useIntentKey() {
  const current = useRef<{ intent: string; key: string } | null>(null);
  return {
    forIntent(intent: string) {
      if (current.current?.intent !== intent)
        current.current = { intent, key: crypto.randomUUID() };
      return current.current.key;
    },
    reset() {
      current.current = null;
    },
  };
}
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
      cancellationCode: '',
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
      {(kind === 'report' || kind === 'dispute') && (
        <Link href={`/operations/review-queue/${kind}`}>Open roster-protected review queue</Link>
      )}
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
                  Recorded cancellation code
                  <select
                    value={filter.cancellationCode}
                    onChange={(event) =>
                      setFilter({ ...filter, cancellationCode: event.target.value })
                    }
                  >
                    <option value="">All recorded codes and unknown history</option>
                    {cancellationCodes.map((code) => (
                      <option key={code} value={code}>
                        {code.replaceAll('_', ' ')}
                      </option>
                    ))}
                  </select>
                </label>
              )}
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
              <div className="table-scroll">
                <table className="ops-table">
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
                        <td>
                          {v.category}
                          {kind === 'booking' && v.status === 'cancelled' && (
                            <div>
                              Cancellation:{' '}
                              {v.cancellation_code?.replaceAll('_', ' ') ??
                                'No retained reason fact'}
                            </div>
                          )}
                        </td>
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
  cancellation?: { code: string; created_at: string }[];
  participant_restrictions_available?: boolean;
  participant_restrictions?: { participant: string; state: string; until_at: string | null }[];
  restriction_scope?: string;
  case_scope: string;
  cases_have_more: boolean;
  record: OperationRecord;
  timeline: { id: number; status: string; occurred_at: string }[];
  cases: SupportCase[];
  timeline_note: string;
  evidence: string;
  related_disputes: { id: string; status: string; created_at: string }[];
}
export function OperationDetail({ kind, id }: { kind: Kind; id: string }) {
  const router = useRouter();
  const creationKey = useIntentKey();
  const me = useAdmin(),
    allowed = !!me.modules?.operations && !!me.permissions?.includes(directories[kind].permission),
    result = useResource<Detail>(`operations/directory/${kind}/${id}`, allowed);
  const [creating, setCreating] = useState(false),
    [error, setError] = useState('');
  async function create() {
    try {
      const v = await api<SupportCase>('operations/cases', 'POST', {
        request_key: creationKey.forIntent(kind + '/' + id),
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
            <dl className="ops-data">
              <dt>Category</dt>
              <dd>{result.data.record.category}</dd>
              <dt>Client / owner</dt>
              <dd>
                {result.data.record.client_id && me.permissions?.includes('users.read') ? (
                  <Link href={'/users/' + result.data.record.client_id}>
                    {result.data.record.client_id}
                  </Link>
                ) : (
                  (result.data.record.client_id ?? 'Not applicable')
                )}
              </dd>
              <dt>Talent / subject</dt>
              <dd>
                {result.data.record.talent_id && me.permissions?.includes('users.read') ? (
                  <Link href={'/users/' + result.data.record.talent_id}>
                    {result.data.record.talent_id}
                  </Link>
                ) : (
                  (result.data.record.talent_id ?? 'Not applicable')
                )}
              </dd>
              <dt>Source update</dt>
              <dd>{result.data.record.updated_at}</dd>
            </dl>
            <h3>Minimized source facts</h3>
            <dl className="ops-data">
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
          {kind === 'booking' && (
            <section className="card ops-prose">
              <h2>Cancellation and participant restrictions</h2>
              {result.data.cancellation?.length ? (
                result.data.cancellation.map((fact) => (
                  <p key={fact.created_at}>
                    Recorded cancellation: {fact.code.replaceAll('_', ' ')} · {fact.created_at}. A
                    reason is a participant statement, not a verified misconduct finding.
                  </p>
                ))
              ) : (
                <p>No retained cancellation reason fact. Earlier history is not reconstructed.</p>
              )}
              <p>Private voluntary explanations are excluded from this oversight view.</p>
              {result.data.participant_restrictions_available ? (
                <ul>
                  {result.data.participant_restrictions?.map((participant) => (
                    <li key={participant.participant}>
                      {participant.participant}: {participant.state}
                      {participant.until_at ? ` · recorded expiry ${participant.until_at}` : ''}
                    </li>
                  ))}
                </ul>
              ) : (
                <p>
                  Participant restriction review requires accounts.read and an enabled enforcement
                  module.
                </p>
              )}
              <p>{result.data.restriction_scope}</p>
            </section>
          )}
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
          {kind === 'booking' && (
            <section className="card">
              <h2>Associated disputes</h2>
              <p>Only disputes available under your separate dispute-review permission appear.</p>
              {!result.data.related_disputes.length && <p>No visible associated disputes.</p>}
              <ul>
                {result.data.related_disputes.map((dispute) => (
                  <li key={dispute.id} className="ops-reference">
                    <Link href={'/operations/dispute/' + dispute.id}>
                      {dispute.status} · {dispute.id}
                    </Link>
                  </li>
                ))}
              </ul>
            </section>
          )}
          <section className="card">
            <h2>Privacy and assistance</h2>
            <p>{result.data.case_scope}</p>
            {result.data.cases_have_more && (
              <p>Additional visible cases exist. Use the support directory to continue review.</p>
            )}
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
        <TrustReview key={`${kind}/${id}/${me.user_id}/${me.version}`} kind={kind} id={id} />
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
export function SupportDirectory({ investigation = false }: { investigation?: boolean }) {
  const section = investigation ? 'investigations' : 'support',
    channel = investigation ? 'investigations' : 'cases';
  const me = useAdmin(),
    allowed =
      !!me.modules?.operations &&
      !!me.permissions?.includes(investigation ? 'trust.investigate' : 'support.read');
  const [after, setAfter] = useState(zero),
    [status, setStatus] = useState('');
  const result = useResource<Page<SupportCase>>(
    `operations/${channel}?after=${after}&status=${status}`,
    allowed,
  );
  return (
    <>
      <p className="eyebrow">Operations / Support</p>
      <h1>{investigation ? 'Trust investigations' : 'Support cases'}</h1>
      {investigation && me.modules?.investigation_sources && (
        <p>
          <Link className="underline" href="/investigations/sources">
            Review independently authorized investigation sources
          </Link>
        </p>
      )}
      {allowed && (
        <CreateOperationalCase investigation={investigation} onCreated={() => result.retry()} />
      )}
      <p>
        Operational coordination uses recorded case history and approved internal SLA targets. No
        automated penalty follows a deadline; confidential investigations retain separate access.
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
          <div className="table-scroll">
            <table className="ops-table">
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
                      <Link href={'/' + section + '/' + v.id}>{v.id}</Link>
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
export function SupportDetail({
  id,
  investigation = false,
}: {
  id: string;
  investigation?: boolean;
}) {
  const noteKey = useIntentKey();
  const [priority, setPriority] = useState('');
  const channel = investigation ? 'investigations' : 'cases';
  const me = useAdmin(),
    allowed =
      !!me.modules?.operations &&
      !!me.permissions?.includes(investigation ? 'trust.investigate' : 'support.read'),
    result = useResource<CaseDetail>('operations/' + channel + '/' + id, allowed);
  const [status, setStatus] = useState('ASSIGNED'),
    [assigned, setAssigned] = useState(''),
    [note, setNote] = useState(''),
    [error, setError] = useState(''),
    [pending, setPending] = useState(false),
    [confirm, setConfirm] = useState(false);
  async function change() {
    setPending(true);
    setError('');
    try {
      await api('operations/' + channel + '/' + id, 'PATCH', {
        version: result.data!.record.version,
        status,
        assigned_to: assigned || result.data!.record.assigned_to || me.user_id,
        priority: priority || result.data!.record.priority,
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
      await api('operations/' + channel + '/' + id + '/notes', 'POST', {
        request_key: noteKey.forIntent(id + '/' + note),
        note,
      });
      noteKey.reset();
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
      <Link href={investigation ? '/investigations' : '/support'}>
        Back to {investigation ? 'investigations' : 'support cases'}
      </Link>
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
          {me.permissions?.includes(investigation ? 'trust.investigate' : 'support.manage') && (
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
              <label>
                Case priority
                <select
                  value={priority || result.data.record.priority}
                  onChange={(e) => setPriority(e.target.value)}
                >
                  {['LOW', 'NORMAL', 'HIGH', 'URGENT'].map((v) => (
                    <option key={v}>{v}</option>
                  ))}
                </select>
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
            {me.permissions?.includes(investigation ? 'trust.investigate' : 'support.manage') && (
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
      {!investigation && (
        <CaseSupportConsole
          key={`${id}/${me.user_id}/${me.version}/${result.data?.record.version}`}
          id={id}
        />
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
    result = useResource<OperationalHealthReport>('operations/health', allowed);
  const billing = useResource<{ summary: IssueSummary }>(
    'operations/billing/issues?limit=1',
    allowed && !!me.modules?.billing && !!me.permissions?.includes('finance.read'),
  );
  const summary = useResource<
    { kind: string; status: string; value: number; updated_at: string }[]
  >('operations/summary', allowed);
  const workload = useResource<{
    from: string;
    until: string;
    bookings_authorized: boolean;
    support_authorized: boolean;
    numeric: Record<string, number | null>;
    counter_precision: string;
    enforcement_inventory_scope: string;
    counter_observed_at: string;
    overdue: { id: string; status: string; priority: string; started_at: string }[];
    upcoming: { id: string; status: string; scheduled_date: string }[];
    unassigned: { id: string; status: string; priority: string }[];
    scope: string;
  }>('operations/workload', allowed);
  return (
    <>
      <p className="eyebrow">Operations studio</p>
      <h1>Marketplace operations</h1>
      <p>
        Permission-aware oversight. Source facts remain distinct from allegations and unavailable
        telemetry.
      </p>
      <section className="card">
        <h2>Live operational workload</h2>
        <Notice allowed={allowed} {...summary} />
        <div className="ops-grid">
          {summary.data?.map((v) => (
            <Link
              className="card"
              key={v.kind + '/' + v.status}
              href={
                v.kind === 'case'
                  ? '/support'
                  : v.kind === 'investigation'
                    ? '/investigations'
                    : '/operations/' + v.kind
              }
            >
              <p className="eyebrow">
                {v.kind} / {v.status}
              </p>
              <h3>{v.value}</h3>
              <p className="muted">Updated {v.updated_at}</p>
            </Link>
          ))}
        </div>
        <p>
          Current source states, all creation dates. Upcoming bookings use scheduled-date filters.
          SLA counts use the approved versioned internal targets and recorded case history. Billing
          reconciliation has a separate finance-only workspace. Health telemetry identifies
          process-local observations and unavailable cross-replica metrics explicitly.
        </p>
      </section>
      {workload.data?.numeric && (
        <section className="card">
          <h2>Operational alert counts</h2>
          <p>{workload.data.counter_precision}</p>
          <p>Observed {workload.data.counter_observed_at}</p>
          <p>{workload.data.enforcement_inventory_scope}</p>
          <div className="ops-grid">
            {Object.entries(workload.data.numeric)
              .filter(([, value]) => value !== null)
              .map(([name, value]) => (
                <div className="card" key={name}>
                  <p className="eyebrow">{name.replaceAll('_', ' ')}</p>
                  <strong>{value}</strong>
                  {[
                    'active_restrictions',
                    'temporary_suspensions',
                    'permanent_suspensions',
                  ].includes(name) && (
                    <p>
                      <Link className="underline" href="/users">
                        Review restrictions
                      </Link>
                    </p>
                  )}
                  {['pending_appeals', 'overdue_appeals'].includes(name) && (
                    <p>
                      <Link className="underline" href="/account-queues">
                        Review appeal queue
                      </Link>
                    </p>
                  )}
                  {name === 'pending_permanent_approvals' && (
                    <p>
                      <Link className="underline" href="/account-queues">
                        Review permanent proposals
                      </Link>
                    </p>
                  )}
                </div>
              ))}
          </div>
          <h3>Overdue support escalation preview</h3>
          <p>
            First 25 matching records from bounded deadline indexes. Cases remain open for human
            action.
          </p>
          {!workload.data.overdue.length && <p>No visible overdue support cases.</p>}
          <ul>
            {workload.data.overdue.map((row) => (
              <li key={row.id} className="ops-reference">
                <Link href={`/support/${row.id}`}>
                  {row.priority} · {row.status} · {row.id}
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}
      <div className="ops-grid">
        <section className="card">
          <h2>Upcoming accepted bookings</h2>
          <Notice allowed={allowed} {...workload} />
          {workload.data && (
            <>
              <p>
                {workload.data.from} – {workload.data.until} · UTC · first 25
              </p>
              {!workload.data.bookings_authorized ? (
                <p>Booking permission required.</p>
              ) : (
                <>
                  {!workload.data.upcoming.length && <p>No upcoming records in this window.</p>}
                  <ul>
                    {workload.data.upcoming.map((booking) => (
                      <li className="ops-reference" key={booking.id}>
                        <Link href={'/operations/booking/' + booking.id}>
                          {booking.scheduled_date} · {booking.id}
                        </Link>
                      </li>
                    ))}
                  </ul>
                </>
              )}
            </>
          )}
        </section>
        <section className="card">
          <h2>Unassigned active support</h2>
          {workload.data && (
            <>
              <p>{workload.data.scope}</p>
              {!workload.data.support_authorized ? (
                <p>Support permission required.</p>
              ) : (
                <>
                  {!workload.data.unassigned.length && <p>No visible unassigned active cases.</p>}
                  <ul>
                    {workload.data.unassigned.map((support) => (
                      <li className="ops-reference" key={support.id}>
                        <Link href={'/support/' + support.id}>
                          {support.priority} · {support.id}
                        </Link>
                      </li>
                    ))}
                  </ul>
                </>
              )}
            </>
          )}
        </section>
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
        {result.data && <OperationalHealth value={result.data} />}
      </section>
      <MaintenanceStatus kind="recovery" allowed={allowed} />
      {allowed && !!me.modules?.billing && !!me.permissions?.includes('finance.read') && (
        <section className="card ops-prose">
          <h2>Billing operational observations</h2>
          {billing.loading && <p role="status">Loading authorized billing counters…</p>}
          {billing.error && (
            <p role="alert">
              {billing.error} <button onClick={billing.retry}>Retry billing observations</button>
            </p>
          )}
          {billing.data && <BillingIssueOverview value={billing.data.summary} />}
          <p>
            <Link className="underline" href="/operations/billing/issues">
              Review authorized reconciliation queue
            </Link>
          </p>
        </section>
      )}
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

function CreateOperationalCase({
  investigation,
  onCreated,
}: {
  investigation: boolean;
  onCreated: () => void;
}) {
  const me = useAdmin();
  const requestKey = useIntentKey();
  const [priority, setPriority] = useState('NORMAL');
  const [category, setCategory] = useState('user'),
    [reference, setReference] = useState(''),
    [error, setError] = useState(''),
    [confirm, setConfirm] = useState(false),
    [pending, setPending] = useState(false);
  const allowed = me.permissions?.includes(investigation ? 'trust.investigate' : 'support.manage');
  async function create() {
    setPending(true);
    setError('');
    try {
      await api(
        'operations/' + (investigation ? 'investigations' : 'cases'),
        'POST',
        investigation
          ? {
              request_key: requestKey.forIntent(
                JSON.stringify([investigation, category, reference, priority]),
              ),
              report_id: reference,
              priority,
            }
          : {
              request_key: requestKey.forIntent(
                JSON.stringify([investigation, category, reference, priority]),
              ),
              category,
              resource_id: reference,
              priority,
            },
      );
      setConfirm(false);
      requestKey.reset();
      setReference('');
      onCreated();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Case creation failed');
    } finally {
      setPending(false);
    }
  }
  if (!allowed) return null;
  return (
    <section className="card">
      <h2>{investigation ? 'Investigate an existing report' : 'Open a related case'}</h2>
      <p>
        {investigation
          ? 'Reports are unverified allegations until an authorized reviewer decides them. No risk scores or automated account action.'
          : 'Only existing records you are authorized to review may be linked. No new account, financial or dispute authority is granted.'}
      </p>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          setConfirm(true);
        }}
      >
        {!investigation && (
          <label>
            Related entity
            <select value={category} onChange={(e) => setCategory(e.target.value)}>
              {[
                'user',
                'talent',
                'booking',
                'verification',
                'restriction',
                'appeal',
                'subscription',
                'dispute',
                'report',
              ].map((v) => (
                <option key={v}>{v}</option>
              ))}
            </select>
          </label>
        )}
        <label>
          {investigation ? 'Existing report UUID' : 'Related record UUID'}
          <input
            required
            pattern="[0-9a-fA-F-]{36}"
            value={reference}
            onChange={(e) => setReference(e.target.value)}
          />
        </label>
        <label>
          Priority
          <select value={priority} onChange={(e) => setPriority(e.target.value)}>
            {['LOW', 'NORMAL', 'HIGH', 'URGENT'].map((v) => (
              <option key={v}>{v}</option>
            ))}
          </select>
        </label>
        <button disabled={pending}>Review case creation</button>
      </form>
      {error && <p role="alert">{error}</p>}
      {confirm && (
        <ConfirmDialog title="Confirm confidential case creation" onClose={() => setConfirm(false)}>
          <p>
            Recent MFA and related-resource permission will be rechecked. SLA remains unconfigured.
          </p>
          <button disabled={pending} onClick={create}>
            Create case
          </button>
        </ConfirmDialog>
      )}
    </section>
  );
}
