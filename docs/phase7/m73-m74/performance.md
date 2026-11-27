# Local registered-account SQL benchmark

Synthetic local PostgreSQL17, one client, warm repeated queries. This is **not** mixed-entity/API/load or million-user production capacity evidence. Each reported p99 is the maximum of only 40 samples; it is not a reliable tail-SLO estimate.

| Accounts | Database bytes | Directory SQL p50 / p95 / sample max (ms) | Aggregate SQL p50 / p95 / sample max (ms) |
| --- | --- | --- | --- |
| 10,000 | 28022451 | 4.273 / 7.158 / 10.666 | 0.501 / 0.957 / 2.171 |
| 100,000 | 157423283 | 2.475 / 4.281 / 5.905 | 0.528 / 2.143 / 4.912 |
| 1,000,000 | 1381701299 | 3.348 / 7.498 / 9.764 | 0.615 / 2.885 / 7.835 |

Query plans and exact benchmark migration hashes are in the performance artifact folder. The run began before the final consent/activity/queue extensions and nonblocking case-assignment correction; the account-directory and metric-cell query/index contracts are unchanged, but these results do not validate the complete final schema or its write overhead. Re-run the committed script to measure the final schema.

No representative booking/subscription/case/worker mixed workload, concurrent API percentiles, export load, pool utilization, lock contention or peak memory was measured. These are explicit remaining gates. No partitioning or extra infrastructure was justified by the evidence.

## What the saved plans actually show

All three tiers used `Limit → Index Scan(user_directory_pkey)` for the account directory and `Limit → Aggregate → Index Scan(metric_cells_pkey)` for aggregate reads. Forty plans per query/tier are retained. Maximum shared read blocks for directory reads were 0 / 2 / 6 at 10k / 100k / 1m respectively; aggregate reads had zero shared read blocks. No temporary read/write blocks were recorded in these samples. Shared buffer hits are not CPU or memory-utilization measurements.

Synthetic seed time was 7.448 / 56.630 / 665.071 seconds respectively, and includes account insertion plus then-installed projection triggers. **This is not a separately measured aggregate-refresh duration.** There was no final-schema aggregation refresh/rebuild timing, peak RAM/CPU measurement, API concurrency/pool utilization or mixed-source throughput test. The new workload/related-dispute indexes were added after this benchmark; these plans do not validate the new queries.
