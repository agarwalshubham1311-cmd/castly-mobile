'use client';
import { useState } from 'react';
import { api } from '@/lib/client';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
import { ConfirmDialog } from './ConfirmDialog';
function caseTime(value: string) {
  return (
    new Date(value).toLocaleString('en-IN', {
      timeZone: 'Asia/Kolkata',
      dateStyle: 'medium',
      timeStyle: 'short',
    }) + ' IST'
  );
}
interface CaseRecord {
  id: string;
  status: string;
  priority: string;
  assigned_to: string | null;
  version: number;
  created_at: string;
  updated_at: string;
}
interface NotePage {
  items: { id: string; note: string; created_at: string }[];
  has_more: boolean;
  next_before_at: string | null;
  next_before_id: string | null;
}
interface CaseDetail {
  note_page?: NotePage;
  record: CaseRecord;
  notes: { id: string; note: string; created_at: string }[];
  history: {
    id: number;
    status: string;
    assigned_to: string | null;
    version: number;
    occurred_at: string;
  }[];
  source_revision?: number;
  source_state?: string;
  clock?: { resolution_seconds: number | null; resolution_overdue: boolean | null };
}
interface Index {
  items: CaseRecord[];
  scope: string;
}
export function BillingCases({ operation }: { operation: string }) {
  const me = useAdmin(),
    allowed =
      !!me.modules?.billing && !!me.modules?.support && !!me.permissions?.includes('finance.read');
  const writable = allowed && !!me.permissions?.includes('billing.manage');
  const listing = useResource<Index>(`operations/billing/${operation}/cases`, allowed),
    staff = useResource<{ user_id: string }[]>('operations/billing/eligible-staff', writable);
  const [selected, setSelected] = useState<string | null>(null);
  const id = selected ?? listing.data?.items[0]?.id;
  const [noteCursor, setNoteCursor] = useState<{ before_at: string; before_id: string } | null>(
    null,
  );
  const noteResult = useResource<NotePage>(
    `operations/billing/cases/${id}/notes?${new URLSearchParams(noteCursor ?? {})}`,
    allowed && !!id && !!noteCursor,
  );
  const detail = useResource<CaseDetail>(`operations/billing/cases/${id}`, allowed && !!id);
  function saved(data: CaseDetail) {
    setSelected(data.record.id);
    setNoteCursor(null);
    listing.retry();
    detail.retry();
  }
  return (
    <section className="card ops-prose">
      <h2>Reconciliation case coordination</h2>
      <p>
        Finance-confidential operational findings. Resolving a case does not retry a provider,
        change access, verify payment or issue a refund. Do not copy provider tokens or payment
        records into notes.
      </p>
      {!allowed ? (
        <p>Case coordination requires the support module and finance scope.</p>
      ) : (
        <>
          {listing.loading && <p role="status">Loading scoped billing cases…</p>}
          {listing.error && (
            <p role="alert">
              {listing.error}
              <button onClick={listing.retry}>Retry cases</button>
            </p>
          )}
          {listing.data && (
            <>
              <p>{listing.data.scope}</p>
              {listing.data.items.length > 0 ? (
                <label>
                  Billing case
                  <select
                    value={id ?? ''}
                    onChange={(e) => {
                      setSelected(e.target.value);
                      setNoteCursor(null);
                    }}
                  >
                    {listing.data.items.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.status} · {c.id}
                      </option>
                    ))}
                  </select>
                </label>
              ) : (
                <p>No reconciliation case is recorded for this operation.</p>
              )}
            </>
          )}
          {writable &&
            listing.data &&
            !listing.data.items.some((c) => !['RESOLVED', 'CLOSED'].includes(c.status)) && (
              <CaseEditor
                key={operation + '/' + me.user_id}
                operation={operation}
                staff={staff.data ?? []}
                onSaved={saved}
                onReload={() => {
                  setNoteCursor(null);
                  listing.retry();
                  detail.retry();
                }}
              />
            )}
          {detail.loading && <p role="status">Loading confidential billing history…</p>}
          {detail.error && (
            <p role="alert">
              {detail.error}
              <button onClick={detail.retry}>Reload current case</button>
            </p>
          )}
          {detail.data && id && !detail.loading && (
            <>
              <h3>
                {detail.data.record.status} · {detail.data.record.priority}
              </h3>
              <p>
                Case version {detail.data.record.version}. Updated{' '}
                {caseTime(detail.data.record.updated_at)}.
              </p>
              <p>
                Source revision {detail.data.source_revision} · {detail.data.source_state}. A
                resolution requires this source observation to remain current.
              </p>
              {detail.data.clock && (
                <p>
                  Resolution elapsed:{' '}
                  {detail.data.clock.resolution_seconds === null
                    ? 'Unavailable'
                    : Math.floor(detail.data.clock.resolution_seconds / 60) + ' minutes'}
                  .{' '}
                  {detail.data.clock.resolution_overdue === null
                    ? 'SLA history unavailable'
                    : detail.data.clock.resolution_overdue
                      ? 'Recorded resolution breach'
                      : 'No recorded resolution breach'}
                  . Internal confidential cases have no participant first-response target.
                </p>
              )}
              {writable && (
                <CaseEditor
                  key={
                    id +
                    '/' +
                    detail.data.record.version +
                    '/' +
                    detail.data.source_revision +
                    '/' +
                    me.user_id
                  }
                  operation={operation}
                  record={detail.data.record}
                  sourceRevision={detail.data.source_revision}
                  staff={staff.data ?? []}
                  onSaved={saved}
                  onReload={() => {
                    setNoteCursor(null);
                    listing.retry();
                    detail.retry();
                  }}
                />
              )}
              {staff.error && writable && (
                <p role="alert">
                  Finance assignment directory unavailable.
                  <button onClick={staff.retry}>Retry eligible reviewers</button>
                </p>
              )}
              <h3>Confidential findings</h3>
              {noteResult.loading && noteCursor && (
                <p role="status">Loading bounded finance findings…</p>
              )}
              {noteResult.error && noteCursor && (
                <p role="alert">
                  {noteResult.error}
                  <button onClick={noteResult.retry}>Retry findings</button>
                </p>
              )}
              <ul>
                {(noteCursor ? (noteResult.data?.items ?? []) : detail.data.notes).map((n) => (
                  <li key={n.id}>
                    {caseTime(n.created_at)}
                    <p>{n.note}</p>
                  </li>
                ))}
              </ul>
              <div className="row">
                <button disabled={!noteCursor} onClick={() => setNoteCursor(null)}>
                  Latest findings
                </button>
                <button
                  disabled={
                    noteResult.loading ||
                    !(noteCursor ? noteResult.data : detail.data.note_page)?.has_more
                  }
                  onClick={() => {
                    const page = noteCursor ? noteResult.data : detail.data?.note_page;
                    if (page?.next_before_at && page.next_before_id)
                      setNoteCursor({
                        before_at: page.next_before_at,
                        before_id: page.next_before_id,
                      });
                  }}
                >
                  Older findings
                </button>
              </div>
              <h3>Immutable resolution and assignment history</h3>
              <ol>
                {detail.data.history.map((h) => (
                  <li key={h.id}>
                    {caseTime(h.occurred_at)} · {h.status} · version {h.version}
                    {h.assigned_to ? ' · assigned to ' + h.assigned_to : ''}
                  </li>
                ))}
              </ol>
            </>
          )}
        </>
      )}
    </section>
  );
}
function CaseEditor({
  record,
  sourceRevision,
  operation,
  staff,
  onSaved,
  onReload,
}: {
  record?: CaseRecord;
  sourceRevision?: number;
  operation: string;
  staff: { user_id: string }[];
  onSaved: (data: CaseDetail) => void;
  onReload: () => void;
}) {
  const me = useAdmin(),
    [state, setState] = useState(record?.status ?? 'OPEN'),
    [assignee, setAssignee] = useState(record?.assigned_to ?? ''),
    [priority, setPriority] = useState(record?.priority ?? 'NORMAL'),
    [note, setNote] = useState(''),
    [confirm, setConfirm] = useState(false),
    [pending, setPending] = useState(false),
    [error, setError] = useState(''),
    [key, setKey] = useState<string | null>(null);
  async function save() {
    setPending(true);
    setError('');
    const requestKey = key ?? crypto.randomUUID();
    setKey(requestKey);
    try {
      const data = await api<CaseDetail>(
        record ? `operations/billing/cases/${record.id}` : `operations/billing/${operation}/cases`,
        record ? 'PATCH' : 'POST',
        {
          request_key: requestKey,
          priority,
          note,
          ...(record
            ? {
                version: record.version,
                source_revision: sourceRevision,
                status: state,
                assigned_to: assignee || null,
              }
            : {}),
        },
      );
      setConfirm(false);
      onSaved(data);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Coordination request failed');
    } finally {
      setPending(false);
    }
  }
  const choices =
    !record?.assigned_to || staff.some((s) => s.user_id === record.assigned_to)
      ? staff
      : [{ user_id: record.assigned_to }, ...staff];
  return (
    <>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          setConfirm(true);
        }}
      >
        <div className="ops-filters">
          {record && (
            <>
              <label>
                Coordination status
                <select value={state} onChange={(e) => setState(e.target.value)}>
                  {['OPEN', 'ASSIGNED', 'IN_PROGRESS', 'ESCALATED', 'RESOLVED', 'CLOSED'].map(
                    (v) => (
                      <option key={v}>{v}</option>
                    ),
                  )}
                </select>
              </label>
              <label>
                Assigned finance reviewer
                <select value={assignee} onChange={(e) => setAssignee(e.target.value)}>
                  <option value="">Unassigned</option>
                  {choices.map((s) => (
                    <option key={s.user_id} value={s.user_id}>
                      {s.user_id === me.user_id ? 'Me' : `Finance reviewer ${s.user_id}`}
                    </option>
                  ))}
                </select>
              </label>
            </>
          )}
          <label>
            {record ? 'Updated case priority' : 'Case priority'}
            <select value={priority} onChange={(e) => setPriority(e.target.value)}>
              {['LOW', 'NORMAL', 'HIGH', 'URGENT'].map((v) => (
                <option key={v}>{v}</option>
              ))}
            </select>
          </label>
        </div>
        <label>
          {record ? 'Coordination finding' : 'Initial finance finding'}
          <textarea
            required
            minLength={12}
            maxLength={4000}
            value={note}
            onChange={(e) => setNote(e.target.value)}
          />
        </label>
        <button className="primary" disabled={pending}>
          {record ? 'Review coordination change' : 'Review new reconciliation case'}
        </button>
      </form>
      {error && (
        <p role="alert">
          {error}
          <button onClick={onReload}>Reload current case</button>
        </p>
      )}
      {confirm && (
        <ConfirmDialog
          title={
            record ? 'Confirm finance coordination change' : 'Confirm scoped reconciliation case'
          }
          onClose={() => {
            if (!pending) setConfirm(false);
          }}
        >
          <p>
            {record
              ? `Case version ${record.version}, source revision ${sourceRevision}: ${record.status} → ${state}.`
              : 'Open a finance-confidential operational review case.'}{' '}
            No provider, payment or entitlement command will run.
          </p>
          <p>{note}</p>
          <button className="primary" disabled={pending} onClick={save}>
            {record ? 'Confirm coordination change' : 'Confirm case creation'}
          </button>
          {error && (
            <p role="alert">
              {error}
              <button onClick={onReload}>Reload current case</button>
            </p>
          )}
        </ConfirmDialog>
      )}
    </>
  );
}
