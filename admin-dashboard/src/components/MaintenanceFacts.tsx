'use client';
export interface RecoveryStatus {
  definition_version: string;
  execution: string;
  scope: string;
  definitions: { family: string; version: number; source_scope: string; bound: number }[];
  runs: {
    id: string;
    family: string;
    definition_version: number;
    state: string;
    dry_run: boolean;
    batches: number;
    differences: number;
    repaired_cells: number;
    created_at: string;
    updated_at: string;
    finished_at: string | null;
    error_code: string | null;
  }[];
  limitations: string[];
}
export interface ArchiveStatus {
  definition_version: string;
  status: string;
  observed_at: string;
  worker_enabled: boolean;
  policy_approved: boolean;
  scope: string;
  limitations: string[];
  audit_archive?: {
    mode: string;
    source_retirement_status: string;
    source_retirement_reason: string;
    verified_batches: number;
    unresolved_artifacts?: number | null;
    last_verified_at: string | null;
    last_verification_code: string | null;
  } | null;
  anonymous_retirement?: {
    scope: string;
    months: number;
    retired_rows: number;
    completed_batches: number;
    linked_personal_analytics_excluded: boolean;
    financial_business_records_excluded: boolean;
  } | null;
  active_dataset_holds: number | null;
  runs: {
    id: string;
    kind: string;
    status: string;
    dry_run: boolean;
    checked_rows: number | null;
    processed_rows: number | null;
    created_at: string;
    completed_at: string | null;
  }[];
}
export function RecoveryFacts({ value }: { value: RecoveryStatus }) {
  return (
    <>
      <p>
        {value.execution} · {value.definition_version}
      </p>
      <p>{value.scope}</p>
      <p>Read-only observations. Recovery execution requires a separate restricted identity.</p>
      <h3>Versioned definitions</h3>
      <div className="table-scroll" role="region" aria-label="Projection definitions" tabIndex={0}>
        <table>
          <thead>
            <tr>
              <th>Family</th>
              <th>Version</th>
              <th>Bound</th>
              <th>Source scope</th>
            </tr>
          </thead>
          <tbody>
            {value.definitions.map((d) => (
              <tr key={d.family}>
                <td>{d.family}</td>
                <td>{d.version}</td>
                <td>{d.bound}</td>
                <td>{d.source_scope}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <h3>Recent bounded recovery runs</h3>
      {!value.runs.length ? (
        <p>No retained recovery observations. This does not establish projection consistency.</p>
      ) : (
        <div className="table-scroll" role="region" aria-label="Recovery observations" tabIndex={0}>
          <table>
            <thead>
              <tr>
                <th>Family / version</th>
                <th>State</th>
                <th>Mode</th>
                <th>Batches</th>
                <th>Differences</th>
                <th>Repaired</th>
                <th>Observed</th>
                <th>Failure code</th>
              </tr>
            </thead>
            <tbody>
              {value.runs.map((r) => (
                <tr key={r.id}>
                  <td>
                    {r.family} / {r.definition_version}
                  </td>
                  <td>{r.state}</td>
                  <td>{r.dry_run ? 'Dry run' : 'Restricted repair'}</td>
                  <td>{r.batches}</td>
                  <td>{r.differences}</td>
                  <td>{r.repaired_cells}</td>
                  <td>{r.updated_at}</td>
                  <td>{r.error_code ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <ul>
        {value.limitations.map((s) => (
          <li key={s}>{s}</li>
        ))}
      </ul>
    </>
  );
}
export function ArchiveFacts({ value }: { value: ArchiveStatus }) {
  return (
    <>
      <p>
        {value.status} · {value.definition_version} · Observed {value.observed_at}
      </p>
      <p>{value.scope}</p>
      <dl className="metric-grid">
        <div>
          <dt>Worker enabled</dt>
          <dd>{value.worker_enabled ? 'Yes' : 'No'}</dd>
        </div>
        <div>
          <dt>Approved policy</dt>
          <dd>{value.policy_approved ? 'Yes' : 'No'}</dd>
        </div>
        <div>
          <dt>Active dataset holds</dt>
          <dd>{value.active_dataset_holds ?? 'Unavailable'}</dd>
        </div>
      </dl>
      <h3>Immutable audit preservation</h3>
      {value.audit_archive ? (
        <>
          <p>
            {value.audit_archive.mode} · Source retirement{' '}
            {value.audit_archive.source_retirement_status}
          </p>
          <p>{value.audit_archive.source_retirement_reason}</p>
          <p>
            Verified batches: {value.audit_archive.verified_batches}. Last verified:{' '}
            {value.audit_archive.last_verified_at ?? 'No verification observation'}. Code:{' '}
            {value.audit_archive.last_verification_code ?? '—'}.
          </p>
          <p>
            Unresolved archive artifacts:{' '}
            {value.audit_archive.unresolved_artifacts ?? 'Unavailable'}. A later verification does
            not clear earlier unresolved artifacts.
          </p>
        </>
      ) : (
        <p>Audit archive observations unavailable.</p>
      )}
      <h3>Anonymous operational retirement</h3>
      {value.anonymous_retirement ? (
        <>
          <p>
            {value.anonymous_retirement.scope} · {value.anonymous_retirement.months} months. Retired
            rows: {value.anonymous_retirement.retired_rows}; completed batches:{' '}
            {value.anonymous_retirement.completed_batches}.
          </p>
          <p>
            Personal analytics excluded:{' '}
            {value.anonymous_retirement.linked_personal_analytics_excluded ? 'Yes' : 'No'}.
            Financial business records excluded:{' '}
            {value.anonymous_retirement.financial_business_records_excluded ? 'Yes' : 'No'}.
          </p>
        </>
      ) : (
        <p>Anonymous retirement observations unavailable.</p>
      )}
      <h3>Recent preservation runs</h3>
      {!value.runs.length ? (
        <p>No retained run observations. No cleanup or archival success is inferred.</p>
      ) : (
        <div
          className="table-scroll"
          role="region"
          aria-label="Archive and retirement observations"
          tabIndex={0}
        >
          <table>
            <thead>
              <tr>
                <th>Kind</th>
                <th>Status</th>
                <th>Mode</th>
                <th>Checked</th>
                <th>Processed</th>
                <th>Started</th>
                <th>Completed</th>
              </tr>
            </thead>
            <tbody>
              {value.runs.map((r) => (
                <tr key={r.id}>
                  <td>{r.kind}</td>
                  <td>{r.status}</td>
                  <td>{r.dry_run ? 'Dry run' : 'Restricted execution'}</td>
                  <td>{r.checked_rows ?? '—'}</td>
                  <td>{r.processed_rows ?? '—'}</td>
                  <td>{r.created_at}</td>
                  <td>{r.completed_at ?? 'Not recorded'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <ul>
        {value.limitations.map((s) => (
          <li key={s}>{s}</li>
        ))}
      </ul>
    </>
  );
}
