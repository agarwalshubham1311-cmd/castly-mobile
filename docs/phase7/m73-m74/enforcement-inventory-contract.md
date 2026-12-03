# Effective enforcement operational inventory

Forward-only migration: `20261202150000_enforcement_operational_inventory.sql`. This adds observational projections; it does not change approved M7.2 decisions, appeal windows, dual approval, expiry, evidence, rosters, account locks or capability enforcement.

The existing `GET /api/v1/admin/operations/workload` includes six new numeric fields only when `castly.admin.enforcement-enabled` is enabled and the caller has the corresponding existing permission. Otherwise their value is null, never a fabricated zero. The complete request still requires operations.read and the existing administrator session/authorization gate. All administrative flags remain false by default.

| Field | Definition | Additional permission |
|---|---|---|
| active_restrictions | Current non-ACTIVE enforcement accounts whose until_at is absent or not yet elapsed; includes temporary/permanent suspensions | accounts.read |
| temporary_suspensions | Effective TEMPORARILY_SUSPENDED subset | accounts.read |
| permanent_suspensions | Effective PERMANENTLY_SUSPENDED subset | accounts.read |
| pending_appeals | SUBMITTED/UNDER_REVIEW appeals and distinct closed-appeal significant-evidence reopen requests; one count per appeal | accounts.appeals |
| overdue_appeals | SUBMITTED/UNDER_REVIEW appeals with recorded due_at elapsed; closed/reopen-only requests excluded | accounts.appeals |
| pending_permanent_approvals | PENDING PERMANENT proposals with current account base_version and any associated appeal still UNDER_REVIEW | accounts.permanent |

Pending proposals are workflow records, not permission to approve. The original command still rechecks proposer authority, independence, recent MFA, current account version and appeal reviewer restrictions. Reinstatement/modification proposals are not called pending permanent-suspension approvals.

All six fields share one SQL observation snapshot. Inventory is not a count of historical decisions. Trigger-maintained per-source intervals update signed, 16-shard Fenwick cells in deterministic metric/node order. Reads perform bounded indexed prefix lookups instead of scanning accounts/proposals/appeals. Temporary expiry and overdue times use ceilings of UTC epoch seconds, with less than one second of observation lag; source enforcement retains full timestamp precision. No expiry worker or production activation is added.

Source changes, duplicate observations, rollback, account-version invalidation and appeal status changes adjust the projection in the same transaction. Subject links are source-only; administrators cannot enumerate them, directly rebuild counters, modify cells or delete cell history. No browser-role grants, auth schema access, SECURITY DEFINER, BYPASSRLS or administrator credentials are introduced. Invalid negative resulting counts fail closed as a reconciliation error.

The current review links use the existing user directory/account queue screens and preserve their independent permissions. No automated sanctions or notifications are triggered by counts.

Disposable Java fixtures explicitly reset projection points/cells alongside owner-only source TRUNCATE and clear copied discovery restrictions after capability TRUNCATE. Ordinary application roles have no TRUNCATE grant. Owner maintenance/TRUNCATE recovery is part of the still-pending aggregate recovery work; do not claim it is automatically repaired by row triggers.

Targeted API regressions passed: actual suspension/restriction commands, own appeal submission, overdue fixture, effective expiry, stale proposal rejection and independent dual approval. SQL regressions cover source-only writes, no subject enumeration, scoped finance denial, duplicate/rollback integrity, current-version approval projection and invoker modes. Current full fresh/reconciled suites and browser rerun must be read from their completed logs before declaring a final checkpoint.
