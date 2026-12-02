'use client';
import Link from 'next/link';
import { useRef, useState } from 'react';
import { api } from '@/lib/client';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
import { ConfirmDialog } from './ConfirmDialog';
type Task = {
  resource_id: string;
  source_status: string;
  source_created_at: string;
  assigned_to: string | null;
  priority: string;
  severity: string | null;
  severity_rank: number;
  priority_rank: number;
  version: number;
  reason_case_id: string | null;
};
type Queue = { items: Task[]; next: Task | null; classification: string; scope: string };
export function ReviewQueue({ kind }: { kind: 'report' | 'dispute' }) {
  const me = useAdmin(),
    allowed =
      !!me.modules?.operations &&
      !!me.permissions?.includes(kind === 'report' ? 'reports.review' : 'bookings.manage');
  const [cursor, setCursor] = useState(''),
    [severity, setSeverity] = useState(''),
    [unassigned, setUnassigned] = useState(false);
  const query = new URLSearchParams({ severity, unassigned: String(unassigned) });
  if (cursor) new URLSearchParams(cursor).forEach((v, k) => query.set(k, v));
  const data = useResource<Queue>(`operations/review/queue/${kind}?${query}`, allowed);
  const [selected, setSelected] = useState<string | null>(null);
  return (
    <>
      <p className="eyebrow">Existing source reviewer roster required</p>
      <h1>{kind === 'report' ? 'Moderation review queue' : 'Dispute review queue'}</h1>
      <p>
        Severity and priority guide human review. They never change booking outcomes, financial
        transactions or account restrictions. Unassessed severity is not a finding.
      </p>
      {!allowed ? (
        <p role="alert">Permission required or module disabled.</p>
      ) : (
        <>
          <section className="card">
            <div className="ops-filters">
              <label>
                Manual severity
                <select
                  value={severity}
                  onChange={(e) => {
                    setSeverity(e.target.value);
                    setCursor('');
                  }}
                >
                  {['', 'LOW', 'MEDIUM', 'HIGH', 'CRITICAL'].map((v) => (
                    <option key={v} value={v}>
                      {v || 'All severity levels'}
                    </option>
                  ))}
                </select>
              </label>
              <label className="checkbox" style={{ minHeight: 44 }}>
                <input
                  type="checkbox"
                  checked={unassigned}
                  onChange={(e) => {
                    setUnassigned(e.target.checked);
                    setCursor('');
                  }}
                />
                Unassigned only
              </label>
            </div>
            <button
              onClick={() => {
                setCursor('');
                data.retry();
              }}
            >
              Refresh review queue
            </button>
          </section>
          {data.loading && <p role="status">Loading bounded review queue…</p>}
          {data.error && <p role="alert">{data.error}</p>}
          {data.data && (
            <>
              <p>{data.data.classification}</p>
              <p>{data.data.scope}</p>
              <p>
                On narrow screens, scroll the table horizontally for assignment and review controls.
              </p>
              <div
                className="table-scroll"
                role="region"
                aria-label="Source review records"
                tabIndex={0}
              >
                <table className="ops-table">
                  <caption>
                    Critical severity first, then priority and oldest source creation. No SLA
                    deadline is invented.
                  </caption>
                  <thead>
                    <tr>
                      <th>Source</th>
                      <th>Status</th>
                      <th>Severity</th>
                      <th>Priority</th>
                      <th>Created · IST</th>
                      <th>Assignment</th>
                      <th>Review</th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.data.items.map((row) => (
                      <tr key={row.resource_id}>
                        <td className="ops-reference">
                          <Link href={`/operations/${kind}/${row.resource_id}`}>
                            {row.resource_id}
                          </Link>
                        </td>
                        <td>{row.source_status}</td>
                        <td>
                          <strong>
                            {row.severity === 'CRITICAL'
                              ? 'Critical · Human attention'
                              : row.severity || 'Unassessed'}
                          </strong>
                        </td>
                        <td>{row.priority}</td>
                        <td>
                          {new Date(row.source_created_at).toLocaleString('en-IN', {
                            timeZone: 'Asia/Kolkata',
                          })}
                        </td>
                        <td className="ops-reference">{row.assigned_to || 'Unassigned'}</td>
                        <td>
                          <button onClick={() => setSelected(row.resource_id)}>
                            Review coordination
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              {!data.data.items.length && <p>No review records match these filters.</p>}
              {data.data.next && (
                <button
                  onClick={() => {
                    const row = data.data!.next!;
                    setCursor(
                      new URLSearchParams({
                        severity_rank: String(row.severity_rank),
                        priority_rank: String(row.priority_rank),
                        created: row.source_created_at,
                        after: row.resource_id,
                      }).toString(),
                    );
                  }}
                >
                  Next review page
                </button>
              )}
            </>
          )}
          {selected && (
            <Coordination
              key={`${kind}/${selected}/${me.user_id}/${me.version}`}
              kind={kind}
              id={selected}
              refresh={data.retry}
            />
          )}
        </>
      )}
    </>
  );
}
function Coordination({
  kind,
  id,
  refresh,
}: {
  kind: 'report' | 'dispute';
  id: string;
  refresh: () => void;
}) {
  const me = useAdmin(),
    detail = useResource<{
      record: Task;
      history: {
        id: number;
        priority: string;
        severity: string | null;
        source_status: string;
        version: number;
        reason_case_id: string | null;
        occurred_at: string;
      }[];
      evidence_contract: string;
    }>(`operations/review/queue/${kind}/${id}`, true);
  const [assigned, setAssigned] = useState(me.user_id || ''),
    [priority, setPriority] = useState('NORMAL'),
    [severity, setSeverity] = useState('MEDIUM'),
    [caseId, setCaseId] = useState(''),
    [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(''),
    [confirm, setConfirm] = useState(false);
  const intents = useRef<Record<string, { value: string; key: string }>>({});
  function key(scope: string, value: string) {
    if (intents.current[scope]?.value !== value)
      intents.current[scope] = { value, key: crypto.randomUUID() };
    return intents.current[scope].key;
  }
  async function run(action: () => Promise<void>) {
    setBusy(true);
    setError('');
    try {
      await action();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Review coordination failed');
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="card">
      <h2>Source review coordination</h2>
      {detail.loading && <p role="status">Loading review context…</p>}
      {(error || detail.error) && <p role="alert">{error || detail.error}</p>}
      <button onClick={detail.retry}>Reload review context</button>
      {detail.data && (
        <>
          <p>{detail.data.evidence_contract}</p>
          <Link href={`/operations/${kind}/${id}`}>Open original source and evidence workflow</Link>
          <p>
            Document the reason in an authorized source case. Its content retention and legal holds
            remain separate from immutable coordination metadata.
          </p>
          {me.permissions?.includes(kind === 'report' ? 'trust.investigate' : 'support.manage') && (
            <button
              disabled={busy}
              onClick={() =>
                void run(async () => {
                  const path = kind === 'report' ? 'operations/investigations' : 'operations/cases';
                  const input =
                    kind === 'report'
                      ? { report_id: id, priority: 'NORMAL', request_key: key('case', id) }
                      : {
                          category: 'dispute',
                          resource_id: id,
                          priority: 'NORMAL',
                          request_key: key('case', id),
                        };
                  const row = await api<{ id: string }>(path, 'POST', input);
                  setCaseId(row.id);
                })
              }
            >
              Create confidential reason case
            </button>
          )}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              setConfirm(true);
            }}
          >
            <div className="ops-filters">
              <label>
                Authorized case UUID
                <input
                  required
                  pattern="[0-9a-fA-F-]{36}"
                  value={caseId}
                  onChange={(e) => setCaseId(e.target.value)}
                />
              </label>
              <label>
                Assigned reviewer UUID (empty to unassign)
                <input
                  pattern="[0-9a-fA-F-]{36}"
                  value={assigned}
                  onChange={(e) => setAssigned(e.target.value)}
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
              <label>
                Documented severity
                <select value={severity} onChange={(e) => setSeverity(e.target.value)}>
                  {['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'].map((v) => (
                    <option key={v}>{v}</option>
                  ))}
                </select>
              </label>
            </div>
            <label>
              Confidential coordination reason
              <textarea
                required
                minLength={3}
                maxLength={2000}
                value={reason}
                onChange={(e) => setReason(e.target.value)}
              />
            </label>
            <button disabled={busy}>Review assignment and severity</button>
          </form>
          <h3>Immutable coordination history</h3>
          <ul>
            {detail.data.history.map((event) => (
              <li key={event.id}>
                Version {event.version} · {event.source_status} · {event.severity || 'Unassessed'} ·{' '}
                {event.priority} ·{' '}
                {new Date(event.occurred_at).toLocaleString('en-IN', { timeZone: 'Asia/Kolkata' })}{' '}
                IST
                {event.reason_case_id && (
                  <span>
                    {' '}
                    · Case <span className="ops-reference">{event.reason_case_id}</span>
                  </span>
                )}
              </li>
            ))}
          </ul>
        </>
      )}
      {confirm && detail.data && (
        <ConfirmDialog title="Confirm source review coordination" onClose={() => setConfirm(false)}>
          <p>
            Recent MFA, source permissions, independent reviewer roster and current record version
            are rechecked. This cannot issue an account, booking or payment decision.
          </p>
          <button
            disabled={busy}
            onClick={() =>
              void run(async () => {
                const version = detail.data!.record.version;
                const payload = {
                  version,
                  assigned_to: assigned || null,
                  priority,
                  severity,
                  case_id: caseId,
                  request_key: key(
                    'change',
                    JSON.stringify([version, assigned, priority, severity, caseId, reason]),
                  ),
                  reason,
                };
                await api(`operations/review/queue/${kind}/${id}`, 'PATCH', payload);
                setConfirm(false);
                setReason('');
                detail.retry();
                refresh();
              })
            }
          >
            Confirm reviewed coordination
          </button>
        </ConfirmDialog>
      )}
    </section>
  );
}
