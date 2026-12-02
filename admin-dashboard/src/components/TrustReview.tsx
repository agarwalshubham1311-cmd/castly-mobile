'use client';
import { useEffect, useState } from 'react';
import { api } from '@/lib/client';
import { ConfirmDialog } from './ConfirmDialog';
type Review = {
  dispute?: { status: string; statement: string; appeal_statement?: string; resolution?: string };
  report?: { status: string; description: string; category: string };
  evidence?: { id: string; kind: string; state: string; note?: string; consent_version: string }[];
  decisions?: {
    id: string;
    status?: string;
    decision?: string;
    resolution?: string;
    reason?: string;
    created_at: string;
  }[];
};
export function TrustReview({ kind, id }: { kind: 'dispute' | 'report'; id: string }) {
  const [review, setReview] = useState<Review | null>(null),
    [error, setError] = useState(''),
    [pending, setPending] = useState(false),
    [decision, setDecision] = useState(kind === 'dispute' ? 'UNDER_REVIEW' : 'dismissed'),
    [reason, setReason] = useState(''),
    [confirm, setConfirm] = useState(false),
    [image, setImage] = useState<{ url: string; ttl: number } | null>(null);
  const [target, setTarget] = useState<{
    items: { key: string; text: string }[];
    classification: string;
  } | null>(null);
  useEffect(() => {
    if (!target) return;
    const timer = setTimeout(() => setTarget(null), 60000);
    return () => clearTimeout(timer);
  }, [target]);
  useEffect(() => {
    if (!image) return;
    const timer = setTimeout(() => setImage(null), image.ttl);
    return () => clearTimeout(timer);
  }, [image]);
  async function load() {
    setPending(true);
    setError('');
    try {
      setReview(await api<Review>(`operations/review/${kind}/${id}`));
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Review unavailable');
    } finally {
      setPending(false);
    }
  }
  async function submit() {
    setPending(true);
    setError('');
    try {
      await api(
        `operations/review/${kind}/${id}/decision`,
        'POST',
        kind === 'dispute'
          ? { expected_status: review!.dispute!.status, status: decision, reason }
          : { decision, reason },
      );
      setConfirm(false);
      setReason('');
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Decision failed');
    } finally {
      setPending(false);
    }
  }
  async function preview(evidenceId: string) {
    setPending(true);
    setError('');
    setImage(null);
    try {
      const v = await api<{ url: string; expires_in: number }>(
        `operations/review/dispute/${id}/evidence/${evidenceId}/preview`,
        'POST',
        {},
      );
      setImage({ url: v.url, ttl: Math.min(v.expires_in, 60) * 1000 });
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Preview denied');
    } finally {
      setPending(false);
    }
  }
  return (
    <section className="card">
      <h2>Authorized safety review</h2>
      <p>
        Requires the existing reviewer roster, recent TOTP MFA and source access. Decisions use the
        original state machine, conflict checks and independent appeal rules. No financial
        settlement or account penalty is added.
      </p>
      <button disabled={pending} onClick={load}>
        Load private review context
      </button>
      {pending && <p role="status">Checking review authorization…</p>}
      {error && <p role="alert">{error}</p>}
      {review && (
        <>
          <h3>Participant statement</h3>
          <p>{review.dispute?.statement ?? review.report?.description}</p>
          {review.dispute?.appeal_statement && <p>Appeal: {review.dispute.appeal_statement}</p>}
          <p>Current status: {review.dispute?.status ?? review.report?.status}</p>
          <h3>Evidence metadata</h3>
          <ul>
            {review.evidence?.map((v) => (
              <li key={v.id}>
                {v.kind} · {v.state} · consent {v.consent_version}
                {v.note && <p>{v.note}</p>}
                {v.kind === 'image' && v.state === 'READY' && (
                  <button disabled={pending} onClick={() => preview(v.id)}>
                    Authorize temporary preview
                  </button>
                )}
              </li>
            ))}
          </ul>
          {image && (
            <div>
              <p>Private preview expires within one minute. Do not copy or export.</p>
              {/* Approved URL comes only from the existing Storage gateway after roster/consent/RLS checks. */}
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img
                src={image.url}
                referrerPolicy="no-referrer"
                alt="Private dispute evidence authorized for review"
                style={{ maxWidth: '100%', maxHeight: 420 }}
              />
              <button onClick={() => setImage(null)}>Close preview</button>
            </div>
          )}
          {kind === 'report' && review.report?.status === 'OPEN' && (
            <>
              <button
                disabled={pending}
                onClick={async () => {
                  setPending(true);
                  setError('');
                  setTarget(null);
                  try {
                    setTarget(
                      await api(`operations/review/report/${id}/target-evidence`, 'POST', {}),
                    );
                  } catch (e) {
                    setError(e instanceof Error ? e.message : 'Reported target preview denied');
                  } finally {
                    setPending(false);
                  }
                }}
              >
                Show authorized reported target
              </button>
              {target && (
                <section>
                  <h3>Original reported target snapshot</h3>
                  <p>{target.classification}</p>
                  <dl>
                    {target.items.map((item) => (
                      <div key={item.key}>
                        <dt>{item.key}</dt>
                        <dd className="ops-prose">{item.text}</dd>
                      </div>
                    ))}
                  </dl>
                  {!target.items.length && (
                    <p>
                      No supported text snapshot was recorded for this target. Private image paths
                      are never returned here.
                    </p>
                  )}
                  <button onClick={() => setTarget(null)}>Close reported target</button>
                </section>
              )}
            </>
          )}
          <h3>Decision history</h3>
          <ol>
            {review.decisions?.map((v) => (
              <li key={v.id}>
                {v.status ?? v.decision} · {v.resolution ?? v.reason} · {v.created_at}
              </li>
            ))}
          </ol>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              setConfirm(true);
            }}
          >
            <label>
              Existing authorized outcome
              <select value={decision} onChange={(e) => setDecision(e.target.value)}>
                {(kind === 'dispute'
                  ? ['UNDER_REVIEW', 'RESOLVED', 'ESCALATED', 'FINAL_RESOLVED']
                  : ['dismissed', 'warning', 'review_hidden']
                ).map((v) => (
                  <option key={v}>{v}</option>
                ))}
              </select>
            </label>
            <label>
              Decision reason
              <textarea
                value={reason}
                required
                minLength={3}
                maxLength={1000}
                onChange={(e) => setReason(e.target.value)}
              />
            </label>
            <button disabled={pending}>Review decision</button>
          </form>
        </>
      )}
      {confirm && (
        <ConfirmDialog title="Confirm existing safety decision" onClose={() => setConfirm(false)}>
          <p>
            Submit {decision}. The existing reviewer roster and transition rules will be rechecked
            transactionally. Reasons may be visible to affected participants under the existing
            policy.
          </p>
          <button disabled={pending} onClick={submit}>
            Confirm decision
          </button>
        </ConfirmDialog>
      )}
    </section>
  );
}
