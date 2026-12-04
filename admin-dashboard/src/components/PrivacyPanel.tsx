'use client';
import { useRef, useState } from 'react';
import { api } from '@/lib/client';
import { useAdmin } from './AdminShell';
import { useResource } from './UserManagement';
import { MaintenanceStatus } from './MaintenanceStatus';
import { ConfirmDialog } from './ConfirmDialog';
type Policy = {
  version: number;
  first_response_seconds: number[];
  resolution_seconds: number[];
  routine_days: number;
  investigation_days: number;
  evidence_days: number;
  analytics_months: number;
  export_hours: number;
  audit_years: number;
};
type Privacy = {
  eligible_now: boolean;
  scope: string;
  holds: {
    id: string;
    reason: string;
    actor_id: string;
    created_at: string;
    released_at: string | null;
  }[];
  requests: {
    id: string;
    kind: string;
    approved: boolean | null;
    completed_at: string | null;
    created_at: string;
  }[];
};
export function PrivacyPanel() {
  const me = useAdmin(),
    allowed = !!me.modules?.support && !!me.permissions?.includes('privacy.read');
  const policy = useResource<Policy>('operations/support-policy', allowed);
  const runs = useResource<
    {
      id: string;
      status: string;
      dry_run: boolean;
      checked_cases: number;
      redacted_messages: number;
      redacted_notes: number;
      projection_warnings: number;
    }[]
  >('operations/privacy/runs', allowed);
  const [reference, setReference] = useState(''),
    [selected, setSelected] = useState('');
  const cases = useResource<Privacy>(`operations/privacy/cases/${selected}`, allowed && !!selected);
  const [reason, setReason] = useState(''),
    [error, setError] = useState(''),
    [busy, setBusy] = useState(false);
  const [confirm, setConfirm] = useState<{ title: string; path: string; payload: object } | null>(
    null,
  );
  const [dry, setDry] = useState<
    { case_id: string; eligible: boolean; messages: number; notes: number }[] | null
  >(null);
  const intent = useRef<Record<string, { value: string; key: string }>>({});
  function key(scope: string, value: string) {
    if (intent.current[scope]?.value !== value)
      intent.current[scope] = { value, key: crypto.randomUUID() };
    return intent.current[scope].key;
  }
  async function apply() {
    if (!confirm) return;
    setBusy(true);
    setError('');
    try {
      await api(confirm.path, 'POST', confirm.payload);
      setConfirm(null);
      cases.retry();
      runs.retry();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Privacy action failed');
    } finally {
      setBusy(false);
    }
  }
  return (
    <>
      <p className="eyebrow">Support / Privacy operations</p>
      <h1>Privacy, legal holds and retention</h1>
      <p>
        Local development defaults. Production retention activation requires separate legal/privacy
        approval and a restricted worker identity. This dashboard cannot execute a purge.
      </p>
      {!allowed ? (
        <p role="alert">Permission required or module disabled.</p>
      ) : (
        <>
          <MaintenanceStatus kind="archive" allowed={allowed} />
          <section className="card">
            <h2>Case privacy review</h2>
            <form
              onSubmit={(e) => {
                e.preventDefault();
                setSelected(reference);
                setError('');
              }}
            >
              <label>
                Case UUID
                <input
                  required
                  maxLength={36}
                  pattern="[0-9a-fA-F-]{36}"
                  value={reference}
                  onChange={(e) => setReference(e.target.value)}
                />
              </label>
              <button>Review case privacy</button>
            </form>
            {cases.loading && <p role="status">Loading privacy context…</p>}
            {cases.error && <p role="alert">{cases.error}</p>}
            {cases.data && (
              <>
                <p>{cases.data.scope}</p>
                <p>Eligible at this snapshot: {cases.data.eligible_now ? 'Yes' : 'No'}</p>
                <label>
                  Administrative hold/release justification
                  <textarea
                    maxLength={1000}
                    value={reason}
                    onChange={(e) => setReason(e.target.value)}
                  />
                </label>
                <p>Keep participant evidence in the separate confidential note contract.</p>
                {me.permissions?.includes('privacy.manage') && (
                  <button
                    disabled={busy || reason.trim().length < 3}
                    onClick={() =>
                      setConfirm({
                        title: 'Create legal hold',
                        path: `operations/privacy/cases/${selected}/holds`,
                        payload: { reason, request_key: key('hold', selected + '/' + reason) },
                      })
                    }
                  >
                    Review legal hold
                  </button>
                )}
                <ul>
                  {cases.data.holds.map((hold) => (
                    <li key={hold.id} className="ops-prose">
                      <strong>{hold.released_at ? 'Released' : 'Active hold'}</strong> ·{' '}
                      {hold.reason}
                      {!hold.released_at && me.permissions?.includes('privacy.manage') && (
                        <button
                          disabled={
                            busy || hold.actor_id === me.user_id || reason.trim().length < 3
                          }
                          onClick={() =>
                            setConfirm({
                              title: 'Independently release legal hold',
                              path: `operations/privacy/holds/${hold.id}/release`,
                              payload: {
                                reason,
                                request_key: key('release', hold.id + '/' + reason),
                              },
                            })
                          }
                        >
                          Review independent release
                        </button>
                      )}
                      {hold.actor_id === me.user_id && !hold.released_at && (
                        <p>A different authorized administrator must release your hold.</p>
                      )}
                    </li>
                  ))}
                </ul>
                <h3>Owner privacy requests</h3>
                {!cases.data.requests.length && <p>No privacy requests.</p>}
                <ul>
                  {cases.data.requests.map((request) => (
                    <li key={request.id}>
                      {request.kind} ·{' '}
                      {request.completed_at
                        ? 'Completed'
                        : request.approved === null
                          ? 'Pending review'
                          : request.approved
                            ? 'Approved; eligibility still applies'
                            : 'Declined'}
                      {request.approved === null && me.permissions?.includes('privacy.manage') && (
                        <>
                          <button
                            disabled={busy}
                            onClick={() =>
                              setConfirm({
                                title: 'Independently approve privacy request',
                                path: `operations/privacy/requests/${request.id}/decision`,
                                payload: {
                                  approved: true,
                                  code:
                                    request.kind === 'ACCESS_REVIEW'
                                      ? 'ACCESS_PROVIDED'
                                      : 'APPROVED_CONTENT_ERASURE',
                                  request_key: key('decision', request.id + '/approve'),
                                },
                              })
                            }
                          >
                            Review approval
                          </button>
                          <button
                            disabled={busy}
                            onClick={() =>
                              setConfirm({
                                title: 'Decline privacy request',
                                path: `operations/privacy/requests/${request.id}/decision`,
                                payload: {
                                  approved: false,
                                  code: 'DECLINED_PERMISSION',
                                  request_key: key('decision', request.id + '/decline'),
                                },
                              })
                            }
                          >
                            Review decline
                          </button>
                        </>
                      )}
                    </li>
                  ))}
                </ul>
              </>
            )}
          </section>
          <section className="card">
            <h2>Bounded retention dry run</h2>
            <p>
              Observe at most 25 closed cases with remaining content. Counts are a bounded snapshot,
              not a full backlog total. No data is deleted by this action.
            </p>
            <button
              disabled={busy}
              onClick={async () => {
                setBusy(true);
                setError('');
                try {
                  const value = await api<{
                    items: {
                      case_id: string;
                      eligible: boolean;
                      messages: number;
                      notes: number;
                    }[];
                  }>('operations/privacy/dry-run');
                  setDry(value.items);
                } catch (e) {
                  setError(e instanceof Error ? e.message : 'Dry run failed');
                } finally {
                  setBusy(false);
                }
              }}
            >
              Observe retention eligibility
            </button>
            {dry && (
              <ul>
                {dry.map((row) => (
                  <li key={row.case_id} className="ops-reference">
                    {row.case_id} · {row.eligible ? 'Eligible' : 'Retained by policy/obligation'} ·{' '}
                    {row.messages} message bodies / {row.notes} note bodies
                  </li>
                ))}
              </ul>
            )}
          </section>
          {policy.error && <p role="alert">{policy.error}</p>}
          {policy.data && (
            <PolicyForm
              key={policy.data.version}
              value={policy.data}
              canEdit={!!me.permissions?.includes('privacy.manage')}
              onSaved={policy.retry}
            />
          )}
          <section className="card">
            <h2>Retention command audit</h2>
            {runs.loading && <p role="status">Loading command outcomes…</p>}
            {runs.error && <p role="alert">{runs.error}</p>}
            {!runs.data?.length && !runs.loading && (
              <p>No cleanup commands have run. The worker is disabled by default.</p>
            )}
            <ul>
              {runs.data?.map((run) => (
                <li key={run.id}>
                  {run.dry_run ? 'Dry run' : 'Cleanup'} · {run.status} · checked {run.checked_cases}
                  ; redacted {run.redacted_messages} message bodies and {run.redacted_notes} note
                  bodies; warnings {run.projection_warnings}
                </li>
              ))}
            </ul>
          </section>
        </>
      )}
      {!!error && <p role="alert">{error}</p>}
      {confirm && (
        <ConfirmDialog title={confirm.title} onClose={() => setConfirm(null)}>
          <p>
            Recent MFA and independent authorization are rechecked. Holds and source obligations
            remain authoritative. This action never changes a booking, payment or enforcement
            outcome.
          </p>
          <button disabled={busy} onClick={() => void apply()}>
            Confirm privacy action
          </button>
        </ConfirmDialog>
      )}
    </>
  );
}
function PolicyForm({
  value,
  canEdit,
  onSaved,
}: {
  value: Policy;
  canEdit: boolean;
  onSaved: () => void;
}) {
  const [policy, setPolicy] = useState(value),
    [reason, setReason] = useState(''),
    [error, setError] = useState(''),
    [busy, setBusy] = useState(false),
    [confirm, setConfirm] = useState(false);
  return (
    <section className="card">
      <h2>Versioned internal policy · {value.version}</h2>
      <p>
        Elapsed UTC calendar time, displayed in IST. Target changes apply prospectively; assignment,
        priority changes and reopening never reset elapsed time or erase recorded breaches.
        Financial statutory retention is not inferred.
      </p>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          setConfirm(true);
        }}
      >
        <div className="ops-filters">
          {(['P0', 'P1', 'P2', 'P3'] as const).map((priority, index) => (
            <div key={priority}>
              <label>
                {priority} first response (hours)
                <input
                  required
                  type="number"
                  min={1 / 3600}
                  max={8760}
                  step="any"
                  disabled={!canEdit}
                  value={policy.first_response_seconds[index] / 3600}
                  onChange={(e) =>
                    setPolicy({
                      ...policy,
                      first_response_seconds: policy.first_response_seconds.map((v, i) =>
                        i === index ? Math.round(Number(e.target.value) * 3600) : v,
                      ),
                    })
                  }
                />
              </label>
              <label>
                {priority} resolution (hours)
                <input
                  required
                  type="number"
                  min={1 / 3600}
                  max={8760}
                  step="any"
                  disabled={!canEdit}
                  value={policy.resolution_seconds[index] / 3600}
                  onChange={(e) =>
                    setPolicy({
                      ...policy,
                      resolution_seconds: policy.resolution_seconds.map((v, i) =>
                        i === index ? Math.round(Number(e.target.value) * 3600) : v,
                      ),
                    })
                  }
                />
              </label>
            </div>
          ))}
        </div>
        <div className="ops-filters">
          {(
            [
              ['routine_days', 'Routine content after closure (days)'],
              ['investigation_days', 'Investigation content after closure (days)'],
              ['evidence_days', 'Temporary evidence copies after final resolution (days)'],
              ['analytics_months', 'Anonymized aggregates (months)'],
              ['export_hours', 'Stored generated exports, if used (hours)'],
              ['audit_years', 'Administrative audit metadata (years)'],
            ] as const
          ).map(([field, label]) => (
            <label key={field}>
              {label}
              <input
                required
                type="number"
                min={1}
                max={
                  field === 'analytics_months'
                    ? 120
                    : field === 'export_hours'
                      ? 168
                      : field === 'audit_years'
                        ? 20
                        : 3650
                }
                disabled={!canEdit}
                value={policy[field]}
                onChange={(e) => setPolicy({ ...policy, [field]: Number(e.target.value) })}
              />
            </label>
          ))}
        </div>
        {canEdit && (
          <>
            <label>
              Policy-change reason
              <textarea
                required
                minLength={3}
                maxLength={1000}
                value={reason}
                onChange={(e) => setReason(e.target.value)}
              />
            </label>
            <button disabled={busy}>Review new policy version</button>
          </>
        )}
      </form>
      {error && <p role="alert">{error}</p>}
      {confirm && (
        <ConfirmDialog title="Append local policy version" onClose={() => setConfirm(false)}>
          <p>
            Existing elapsed times and immutable history are retained. This does not activate
            production cleanup or notification delivery.
          </p>
          <button
            disabled={busy}
            onClick={async () => {
              setBusy(true);
              setError('');
              try {
                await api('operations/support-policy', 'POST', {
                  version: policy.version,
                  first_response_seconds: policy.first_response_seconds,
                  resolution_seconds: policy.resolution_seconds,
                  routine_days: policy.routine_days,
                  investigation_days: policy.investigation_days,
                  evidence_days: policy.evidence_days,
                  analytics_months: policy.analytics_months,
                  export_hours: policy.export_hours,
                  audit_years: policy.audit_years,
                  reason,
                });
                setConfirm(false);
                onSaved();
              } catch (e) {
                setError(e instanceof Error ? e.message : 'Policy update failed');
              } finally {
                setBusy(false);
              }
            }}
          >
            Confirm policy version
          </button>
        </ConfirmDialog>
      )}
    </section>
  );
}
