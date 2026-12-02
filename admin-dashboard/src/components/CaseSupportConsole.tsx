'use client';
import { useRef, useState } from 'react';
import { api } from '@/lib/client';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
import { ConfirmDialog } from './ConfirmDialog';
type Sla = {
  status: string;
  priority: string;
  started_at: string;
  first_response_at: string | null;
  first_due_at: string;
  resolution_due_at: string;
  paused_at: string | null;
  history_complete: boolean;
  history_availability: string;
  first_overdue: boolean | null;
  resolution_overdue: boolean | null;
  critical_monitoring: boolean;
  contract: string;
  can_reply: boolean;
  access: { owner_id: string | null; assigned_to: string | null; confidential: boolean };
  history: { id: number; event: string; occurred_at: string; priority: string }[];
};
type Message = {
  id: string;
  author: string;
  body: string;
  created_at: string;
  information_request: boolean;
  redacted: boolean;
};
type Messages = {
  items: Message[];
  has_more: boolean;
  next_before_at: string | null;
  next_before_id: string | null;
};
function ist(value: string) {
  return new Date(value).toLocaleString('en-IN', { timeZone: 'Asia/Kolkata' }) + ' IST';
}
export function CaseSupportConsole({ id }: { id: string }) {
  const me = useAdmin();
  const allowed = !!me.modules?.support && !!me.permissions?.includes('support.read');
  const sla = useResource<Sla>(`operations/cases/${id}/sla`, allowed);
  const [cursor, setCursor] = useState('');
  const history = useResource<Messages>(
    `operations/cases/${id}/messages${cursor}`,
    allowed && !!sla.data?.can_reply,
  );
  const [body, setBody] = useState(''),
    [information, setInformation] = useState(false);
  const [owner, setOwner] = useState(''),
    [staff, setStaff] = useState('');
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(''),
    [confirm, setConfirm] = useState(false);
  const intent = useRef<Record<string, { value: string; key: string }>>({});
  function key(scope: string, value: string) {
    if (intent.current[scope]?.value !== value)
      intent.current[scope] = { value, key: crypto.randomUUID() };
    return intent.current[scope].key;
  }
  async function run(action: () => Promise<unknown>) {
    setBusy(true);
    setError('');
    try {
      await action();
      sla.retry();
      history.retry();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Support action failed');
    } finally {
      setBusy(false);
    }
  }
  if (!allowed) return null;
  return (
    <section className="card">
      <h2>Support SLA and participant conversation</h2>
      {sla.loading && <p role="status">Loading case clock…</p>}
      {(error || sla.error) && <p role="alert">{error || sla.error}</p>}
      {sla.error && <button onClick={sla.retry}>Retry support context</button>}
      {sla.data && (
        <>
          <p>{sla.data.contract}</p>
          <p>{sla.data.history_availability}</p>
          <p>
            <strong>{sla.data.priority}</strong> ·{' '}
            {!sla.data.history_complete
              ? 'Historical SLA status unavailable'
              : sla.data.first_overdue || sla.data.resolution_overdue
                ? 'SLA breached — human escalation required'
                : 'Within current internal targets'}
            {sla.data.critical_monitoring ? ' · Critical monitoring' : ''}
          </p>
          <dl className="ops-data">
            <dt>Original start</dt>
            <dd>{ist(sla.data.started_at)}</dd>
            <dt>First response target</dt>
            <dd>{ist(sla.data.first_due_at)}</dd>
            <dt>Resolution target</dt>
            <dd>
              {sla.data.paused_at
                ? 'Paused after an actual information request; elapsed time is preserved.'
                : ist(sla.data.resolution_due_at)}
            </dd>
          </dl>
          {!sla.data.access.owner_id && me.permissions?.includes('support.manage') && (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                void run(() =>
                  api(`operations/cases/${id}/owner`, 'POST', {
                    owner_id: owner,
                    request_key: key('owner', owner),
                  }),
                );
              }}
            >
              <label>
                Reviewed related case owner UUID
                <input
                  required
                  value={owner}
                  onChange={(e) => setOwner(e.target.value)}
                  pattern="[0-9a-fA-F-]{36}"
                />
              </label>
              <p>
                The owner must be an authorized participant of the related source. Existing
                conversation history cannot be transferred.
              </p>
              <button disabled={busy}>Designate case owner</button>
            </form>
          )}
          {me.permissions?.includes('support.manage') && (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                void run(() =>
                  api(`operations/cases/${id}/staff`, 'POST', {
                    staff_id: staff,
                    revoke: false,
                    request_key: key('staff', staff + '/false'),
                  }),
                );
              }}
            >
              <label>
                Explicit support staff UUID
                <input
                  required
                  value={staff}
                  onChange={(e) => setStaff(e.target.value)}
                  pattern="[0-9a-fA-F-]{36}"
                />
              </label>
              <button disabled={busy}>Authorize case staff</button>
              <button
                type="button"
                disabled={busy || !staff}
                onClick={() =>
                  void run(() =>
                    api(`operations/cases/${id}/staff`, 'POST', {
                      staff_id: staff,
                      revoke: true,
                      request_key: key('staff', staff + '/true'),
                    }),
                  )
                }
              >
                Revoke explicit case staff
              </button>
            </form>
          )}
          {!sla.data.can_reply ? (
            <p>
              Participant messages require assignment or explicit case authorization. Confidential
              internal notes remain a separate contract.
            </p>
          ) : (
            <>
              <h3>Participant-visible replies</h3>
              <p>
                This dedicated conversation never adds support staff to a booking conversation.
                Internal notes and investigation evidence are excluded.
              </p>
              {history.loading && <p role="status">Loading replies…</p>}
              {history.error && (
                <div role="alert">
                  {history.error}
                  <button onClick={history.retry}>Retry replies</button>
                </div>
              )}
              <ol>
                {[...(history.data?.items ?? [])].reverse().map((message) => (
                  <li key={message.id} className="ops-prose">
                    <strong>{message.author}</strong> · {ist(message.created_at)}
                    <p>{message.body}</p>
                    {message.information_request && <p>Information requested</p>}
                  </li>
                ))}
              </ol>
              {!history.data?.items.length && !history.loading && (
                <p>No participant-visible replies yet.</p>
              )}
              <button
                disabled={busy}
                onClick={() => void run(() => api(`operations/cases/${id}/read`, 'POST'))}
              >
                Mark replies read
              </button>
              {history.data?.has_more && (
                <button
                  onClick={() =>
                    setCursor(
                      '?' +
                        new URLSearchParams({
                          before_at: history.data!.next_before_at!,
                          before_id: history.data!.next_before_id!,
                        }),
                    )
                  }
                >
                  Older replies
                </button>
              )}
              <button
                onClick={() => {
                  setCursor('');
                  history.retry();
                }}
              >
                Latest replies
              </button>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  setConfirm(true);
                }}
              >
                <label>
                  Participant-visible support reply
                  <textarea
                    required
                    maxLength={4000}
                    value={body}
                    onChange={(e) => setBody(e.target.value)}
                  />
                </label>
                <label className="checkbox" style={{ minHeight: 44 }}>
                  <input
                    type="checkbox"
                    checked={information}
                    onChange={(e) => setInformation(e.target.checked)}
                  />
                  This reply requests information needed from the case owner
                </label>
                <button
                  disabled={
                    busy ||
                    !body.trim() ||
                    !sla.data.access.owner_id ||
                    ['CLOSED', 'RESOLVED'].includes(sla.data.status)
                  }
                >
                  Review participant reply
                </button>
              </form>
            </>
          )}
          <details>
            <summary>Immutable SLA and assignment events</summary>
            <ol>
              {sla.data.history.map((event) => (
                <li key={event.id}>
                  {event.event} · {event.priority} · {ist(event.occurred_at)}
                </li>
              ))}
            </ol>
          </details>
        </>
      )}
      {confirm && (
        <ConfirmDialog title="Send participant-visible reply" onClose={() => setConfirm(false)}>
          <p>
            This text is visible to the case owner. Do not include confidential internal evidence or
            staff notes.
          </p>
          <button
            disabled={busy}
            onClick={() =>
              void run(async () => {
                await api(`operations/cases/${id}/messages`, 'POST', {
                  request_key: key('reply', JSON.stringify([body, information])),
                  body,
                  information_request: information,
                });
                delete intent.current.reply;
                setBody('');
                setInformation(false);
                setConfirm(false);
                setCursor('');
              })
            }
          >
            Send support reply
          </button>
        </ConfirmDialog>
      )}
    </section>
  );
}
