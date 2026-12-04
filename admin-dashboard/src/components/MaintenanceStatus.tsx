'use client';
import { useResource } from './UserManagement';
import {
  RecoveryFacts,
  ArchiveFacts,
  type RecoveryStatus,
  type ArchiveStatus,
} from './MaintenanceFacts';
export function MaintenanceStatus({
  kind,
  allowed,
}: {
  kind: 'recovery' | 'archive';
  allowed: boolean;
}) {
  const result = useResource<RecoveryStatus | ArchiveStatus>(`operations/${kind}-status`, allowed);
  if (!allowed) return null;
  return (
    <section className="card ops-prose">
      <h2>{kind === 'recovery' ? 'Projection recovery status' : 'Archive and retention status'}</h2>
      {result.loading && <p role="status">Loading safe maintenance observations…</p>}
      {result.error && (
        <div role="alert">
          <p>{result.error}</p>
          <button onClick={result.retry}>Retry status</button>
        </div>
      )}
      {result.data &&
        (kind === 'recovery' ? (
          <RecoveryFacts value={result.data as RecoveryStatus} />
        ) : (
          <ArchiveFacts value={result.data as ArchiveStatus} />
        ))}
    </section>
  );
}
