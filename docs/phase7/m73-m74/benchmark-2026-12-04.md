# Final-schema mixed local benchmark — 2026-12-04

Status: completed one clean final-schema 10,000-account mixed run on 2026-12-04 at 10:46:51 UTC. **136/136 measured business HTTP requests succeeded, 50 restricted SQL reads completed, and zero functional workload failures occurred.** These are finite local measurements, not production capacity certification.

Compiled backend SHA-256: `6333280969e7e611206226ca0fd9a64091afd58aa5e2c2f1a6304594a02409ec`. All **53 migration hashes** matched before/after the run. Machine-readable evidence: `artifacts/phase7/m73-m74/final-mixed-benchmark-2026-12-04/`.

## Scope and isolation

`backend/scripts/phase7-mixed-benchmark.cjs` uses only database `castly_m734_final_benchmark_test` inside disposable container `castly-m734-benchmark-db`. It preserves the prior account-only benchmark database and does not touch the shared Spring, policy, reconciliation or hosted databases. The container is limited to two CPUs and 2 GiB when initially created. Existing container limits are reported rather than silently changed. New containers expose PostgreSQL only at `127.0.0.1:55435`, supporting Docker Desktop and Windows Java. For an existing Linux-only container without a published port, a temporary loopback TCP bridge reaches its private Docker address. On Windows an existing unbound container is rejected with instructions to rename and preserve it before creating a new isolated port-bound fixture; no existing database is deleted to change networking. No credentials or connection settings are taken from a project `.env` file.

Preparation explicitly replays the repository's local bootstrap and sorted forward migrations into this new database. It records every migration SHA-256 and rejects a changed migration set before or after measurement. A compiled-JAR hash accompanies results. A measurement therefore cannot silently be presented as final-schema after another migration arrives.

Trusted local fixture setup inserts synthetic source records using the disposable owner, leaving all source triggers installed. That seed is **not** measured or represented as normal application authorization. Measured API requests pass real locally signed ES256 JWT verification, recent MFA/admin-session checks where applicable, the Spring business layer, and restricted `castly_api` RLS. Separate persistent SQL reads run with effective `castly_api`, transaction-local identity and actual restricted admin sessions. Those SQL claim fixtures are explicitly labeled separately from authenticated API measurements. `auth` schema access remains revoked.

## Dataset and workload

The default 10,000-account tier seeds approximately 2,000 published talent profiles, 1,000 bookings, 500 legacy subscription grants, 200 support cases, 100 disputes, 100 moderation reports and up to 3,000 consented activity event facts (activation plus two qualifying actions per synthetic subject). Actual counts, including trigger-created analytics cells and inventory cells, are recorded. Seeded legacy access is not verified sales/revenue. Accepted booking fixtures do not fabricate historical transition timestamps. Activity is collected prospectively with explicit synthetic consent; registration timestamps alone are not qualifying usage or historical retention evidence.

Twelve concurrent API workers exercise bounded indexed directories, executive/trust reports, booking creation, support creation and bounded audited report exports. Two additional SQL workers read the RLS-protected directory and aggregate reports. Admin rate limits remain unchanged; each actor stays inside its normal allowance. Concurrent source writes retain synchronous projection updates, exposing local aggregate lock contention/write overhead rather than bypassing the projections.

Artifacts include per-workload HTTP status distributions and observed p50/p95/sample maxima, SQL read latency, source seed duration, PostgreSQL database size, restricted query plans with buffers (including a real booking INSERT rolled back after EXPLAIN ANALYZE to expose individual synchronous trigger timings), Docker CPU/memory samples, and PostgreSQL active connections/lock waits. Connection counts are database-side observations, not direct Hikari pending-thread instrumentation. No production p99 or throughput/SLO certification is inferred from these short samples.

The reviewed recovery command protocol runs under effective `castly_projection_worker`: separate READ COMMITTED START, bounded STEP (500) and PUBLISH transactions. The mixed run measures a booking-day dry run during concurrent booking writes, followed by quiet account-total dry-run and idempotent rebuild. `SOURCE_CHANGED` is a safe refusal and must not be represented as completed repair. No source corruption is deliberately injected. Only these representative contribution scopes are measured; unknown historical events are not reconstructed. Retention/archive throughput remains **UNEXECUTED**; no arbitrary privileged job endpoint is substituted. Larger 100,000/1,000,000-account tiers are optional, resource-dependent and must not inherit results from the older account-only benchmark.

## Results

The clean run recreated only the named final benchmark database, seeded all source data with triggers installed, then measured twelve concurrent API workers, two persistent SQL readers and a restricted recovery attempt. Seed time was **44.688 seconds**: accounts **26.701s**, mixed source fixtures **17.987s**. This is synthetic owner-fixture construction time, not normal API throughput. Measured concurrent workload wall time was **3.801s**; quiet recovery measurements followed separately.

| Workload | Samples | HTTP results | Observed per-worker p95 (ms) |
| --- | ---: | --- | ---: |
| Bounded user directory, four workers | 80 | 80 × 200 | 309.863–362.443 |
| Executive analytics | 10 | 10 × 200 | 673.764 |
| Trust analytics | 10 | 10 × 200 | 361.987 |
| Booking creation, two workers | 20 | 20 × 201 | 512.743–565.709 |
| Support creation, two workers | 10 | 10 × 200 | 737.764–805.177 |
| Audited booking report export, two workers | 6 | 6 × 200 | 706.769–732.412 |
| Restricted persistent directory SQL | 25 | Completed | 22.027 |
| Restricted persistent dashboard SQL | 25 | Completed | 50.657 |

Ranges describe separate workers, not a pooled percentile. Six export samples are too few for tail inference. Twelve initial real MFA/JWT/admin-session authentications succeeded separately and are not counted as business workload requests. Raw sample counts and sample maxima accompany the artifacts.

Source fixture counts before measured writes: **10,016 accounts** (10,000 tier accounts plus sixteen synthetic administrators), **2,000 talents**, **1,000 bookings**, **500 subscription grants**, **200 support cases**, **100 disputes**, **100 moderation reports**, **3,000 consented event facts**, **116 operational metric cells**, and **1,360 inventory cells**. Twenty measured booking writes and ten support writes were additional; all used their normal Spring APIs and synchronous projection triggers.

| Restricted maintenance measurement | Time | Result |
| --- | ---: | --- |
| Booking-day dry run concurrent with booking writes | 583.708ms | `STALE / SOURCE_CHANGED`; zero repair, correct safe refusal |
| Quiet account-total dry run | 1.989s | `COMPLETED`, 21 batches, 23 commands, zero differences |
| Quiet idempotent account-total rebuild | 2.049s | `COMPLETED`, 21 batches, 23 commands, zero differences / repaired cells |

Recovery was exercised on representative contribution scopes, not every registry/source family. The no-drift rebuild performed no unnecessary target mutation. It does not demonstrate corruption-repair throughput; corruption, restart and withdrawal correctness belong to the separate regression/security suites.

Database size after measurement: **106,591,923 bytes**. Two finite Docker/connection snapshots observed **197.92%** maximum container CPU (approximately two logical cores, not 197% of the whole host), **245.9 MiB** maximum container memory, **8** business connections, **4** active connections and **0** lock waiters. The existing container had **no explicit CPU or memory ceiling**; the environment reported five logical CPUs and about 35.7 GB host memory. Two snapshots cannot rule out brief lock contention or Hikari waits; direct Hikari pending-thread metrics were not measured.

The restricted directory plan used `user_directory_pkey` and executed in **2.134ms**. The dashboard read scanned its small 116-cell aggregate relation and executed in **6.815ms**; claiming an index scan for this plan would be incorrect. A separately rolled-back restricted booking INSERT executed in **17.830ms**, with reported trigger times including `m73_project` **5.081ms**, `m72_project` **1.940ms**, and `marketplace_observed` **1.618ms**. Trigger timings include nested work; they must not be summed as exclusive projection overhead. These plans expose synchronous write amplification without disabling guards or projections. No evidence here justifies Redis, Kafka, partitioning or a service split.

The first fixture setup attempt failed because the synthetic direct-SQL support creator omitted transaction-local audit context. The harness now binds the same request ID/reason/IP/agent fields expected by the existing audit trigger. No application authorization, trigger, grant or migration was weakened. `initial-fixture-setup-failure.json` preserves that diagnostic; the final clean `results.json` supersedes the setup attempt, and no current `failure.json` remains.

**Not executed:** final-schema 100,000 and 1,000,000-account mixed tiers; sustained saturation/failover; retention/archive throughput; complete registry-family rebuild throughput; hosted/native measurements. The owner requested meaningful bounded mixed measurements ahead of excessive runs, so the isolated slot was released for full regression/browser suites after the clean 10k run. Older account-only tiers cannot substitute for these unexecuted mixed tiers.

## Windows PowerShell reproduction

Run from the repository root, after its approved local Java 21 backend build has produced `backend/target/castly-api-0.1.0-SNAPSHOT.jar`. Docker Desktop must use Linux containers. The script requires Node.js, Docker CLI and Java 21 on PATH; it never compiles the backend or resets shared test fixtures.

```powershell
java -version
docker version
$env:CASTLY_BENCHMARK_TIERS = '10000'
node .\backend\scripts\phase7-mixed-benchmark.cjs --all
if ($LASTEXITCODE -ne 0) { throw 'Mixed benchmark failed or is incomplete; inspect failure.json and backend-local.log.' }
Get-Content .\artifacts\phase7\m73-m74\final-mixed-benchmark-2026-12-04\results.json
Remove-Item Env:CASTLY_BENCHMARK_TIERS
```

For a split preparation/execution checkpoint use `--prepare` and then `--run`. Preparation destroys only the named **new final benchmark database**. It creates a randomly generated local login password in an owner-only OS temporary file; the password is never included in artifacts, Git or command arguments. Do not distribute that temporary file. Reprepare if the final migration manifest changes. Keep production services, providers, notification workers, paid billing and retention activation disabled.

## Limits and Phase 8 boundary

This is synthetic local engineering evidence on one PostgreSQL instance and one Spring replica. Native devices, hosted providers, production geography/network latency, cross-replica saturation/failover and production-scale SLO certification remain Phase 8. Unknown external metrics remain unavailable. Docker/SQL sampling itself adds overhead; the raw samples and finite sample counts must accompany reported measurements.
