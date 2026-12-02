# Billing processing ledger — local implementation contract

2 December 2026. Forward migration `20261202100000_billing_processing_ledger.sql`. `CASTLY_BILLING_OPERATIONS_ENABLED=false` by default. This metadata flag does not enable subscriptions, checkout, credentials, Google provider access or notifications. Existing provider authentication/configuration and account enforcement remain required. No hosted changes are authorized.

## Recorded facts and source authority

`billing_private.processing` stores generated operation/attempt UUIDs, SHA-256 request/provider/payload references, optional account reference, fixed kind/state/outcome codes, attempt count and server timestamps/lease. It stores no raw purchase token, receipt payload, credential, provider error or payment amount. `processing_events` is append-only and records attempts/outcomes, duplicate observations and verified renewal/replacement/revocation/voided-purchase observations. A voided-purchase observation is not a verified refund amount or evidence of settled money. Reference hashes are derived operational identifiers, not anonymous data.

Only the Spring Google processing path binds transaction-local source/operation/attempt context. `castly_api` still uses the private request-identity fallback. Authenticated/mobile roles receive no schema usage. Ordinary API operations cannot enumerate the ledger or write source records. Scoped `finance.read` administrative sessions can read metadata; they cannot mutate processing, replay providers, change entitlements or issue refunds. No service-role, SECURITY DEFINER, BYPASSRLS, authenticated membership or auth-schema usage is introduced.

## Transaction and retry semantics

1. A separate transaction commits STARTED before business processing. RTDN keys derive from authenticated message identity; verification requests get distinct attempt-operation identities because provider facts may change on restoration/renewal.
2. A key lock and unique request key serialize initial duplicates. Same key with changed payload/reference fails closed. Active attempts reject a competing invocation with a retryable response.
3. The business transaction obtains an operation advisory fence and verifies that its attempt is still current before executing business work. A newer attempt cannot steal an active business execution merely because its lease elapsed.
4. Existing account/purchase locks, replaced-token checks, source-event deduplication, terminal revocation protection and signed RTDN security remain authoritative. No entitlement is granted on ledger metadata alone.
5. SUCCEEDED and source observations commit atomically with business changes. A rolled-back transaction cannot leave a success observation. Deterministic invalid/forbidden/conflicting source failures are terminal; temporary provider failures are retryable. Unknown database/commit outcomes remain UNCERTAIN. Outcome recording never overwrites a later attempt or an already committed success. If recording is unavailable, the durable lease remains reviewable; the public exception is preserved and only a fixed sanitized warning is logged.
6. Authenticated RTDN with an unverified purchase owner remains retryable and does not install an ignored completed receipt. Once the original verified ownership relationship exists, a retry can claim its previously unknown subject through a checked source relationship. This does not expose a raw token or allow another actor to claim ownership.

## Counter and history integrity

Sixteen sharded state cells change in the source transaction with fixed row-lock order. They represent recorded states, not inferred financial outcomes. Expired STARTED leases require an explicit uncertainty view; do not describe these counters as an exact expired-lease backlog. No API or ordinary administrator can rewrite history or forge totals. All tables enforce RLS and functions remain invoker.

## Scope still pending

The ledger foundation does not complete B8. Dedicated issue coordination/assignment/notes/resolution, UI, lifecycle/provenance projection, additional operational indicators and complete final regression remain required. Existing current access never establishes PAID_VERIFIED. Unknown financial amounts remain unavailable. No arbitrary provider retry or entitlement override is authorized.
