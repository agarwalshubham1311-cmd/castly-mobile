# Booking oversight additions — local checkpoint

3 December 2026. Existing participant booking transitions, account restrictions, reviewer rosters and source RLS are unchanged.

`GET /api/v1/admin/operations/directory/booking` accepts optional `cancellationCode` from the approved ten-code taxonomy, with the existing UUID keyset, status/category/participant/date filters and maximum50 page size. Unsupported codes and cancellation filters on other directory kinds return400. Absence of a retained reason is unknown history, distinct from an actually recorded NOT_SPECIFIED. The fixed BFF query allowlist accepts this bounded field; no SQL identifier or free-text predicate is accepted. A forward index supports code/keyset lookup.

Booking details add only code/time cancellation metadata, never the voluntary private explanation. A SAFETY_CONCERN remains an allegation, not a verified finding. Participant restrictions require both the existing enforcement module and accounts.read; denied scope returns unavailable/empty observations. Current effective state uses the original expiry semantics; no decision narratives, notes, evidence references or denied-capability arrays are returned. Account links additionally require users.read. This observation never cancels, changes or excuses an existing booking obligation.

Associated support cases are restricted to the same source domain and existing case-read RLS, at most50 with explicit continuation metadata. Recorded ESCALATED is a support state, not misconduct. Finance and investigation records remain in their dedicated workspaces. Existing associated-dispute RLS remains authoritative; no evidence or conversation preview is added.

Forward `20261203120000_booking_oversight_filters.sql` adds only `(code,booking_id)` index. No historical migration, policy, grant, identity, trigger, feature activation or external infrastructure change.

## Completed evidence

- Fresh and reconciled restricted-role Java targeted suites:3 passed each. Actual participant cancellation, default legacy-client code, invalid filters, analyst denial, private-text exclusion, separate restriction permission and revocation, expiry, original accepted state, actual case creation/escalation, case-read denial and unchanged requested booking outcome.
- Real Next BFF / Spring / JWT-JWKS / PostgreSQL browser scenario:1 passed. Actual filtered GET, original record navigation, escalation and unchanged status; Axe AA and viewport overflow checks at360×800,390×844,430×932,1440×1000; four decoded PNG captures.
- SQL reconciliation:1140 gates passed with the new index. Admin typecheck/lint/format/build and21 helper/security tests passed.
- Initial two new Java failures were expected-list coercion in Spring's filtered JsonPath assertions; HTTP bodies already contained the exact correct states. Replaced those with exact identity-plus-state assertions at the SQL-defined stable ordering, retaining expected states and cardinality. The first browser attempt used getByLabel exact matching on a wrapping label containing options; the actual accessible combobox name was correct. Using its exact semantic combobox role passed without UI or authorization relaxation.

This is an incremental tested checkpoint. Complete full final regression and remaining M7.3/M7.4 engineering before local acceptance. No push, hosted execution or deployment.
