# ADR 0094: Remember where a statement comes from, and sample HTTP requests

- Status: accepted
- Date: 2026-12-26, extended 2026-12-27 (connections, settled places)

## Context
The collector missed NFR1 (p95 +15%, limit 5%; CPU +18%, limit 3%; [report](../experiments/collector-overhead/README.md)).
A profile of PetClinic charged 11% of the CPU to it: 7.6% for walking the call stack (about 100 frames per statement),
1% for waking the sender thread with every event, the rest for the JDBC proxies.

## Options
| Question | Chosen | Rejected |
|---|---|---|
| Place in the code | remember it per endpoint, statement and statement before; walk again once in 16, at most once a second | walk for every statement: half of the cost; take one fixed place per statement: wrong when two places run the same SQL |
| Two places for the same key | walk every time again | keep the first place |
| `ResultSet` | written-out wrapper that counts the rows | reflection proxy: slow for every row and column, and the driver is no longer inlined |
| `PreparedStatement` | written-out wrapper: nearly every statement goes through it | reflection proxy of datasource-proxy: half of what the collector still cost |
| `Connection` | written-out wrapper (2026-12-27): every request takes one, commits and gives it back | reflection proxy of datasource-proxy: 0.7% of the application's CPU |
| `Statement`, `CallableStatement` | datasource-proxy, without its stopwatch | own wrappers for them as well: more code for rare calls |
| Waking the sender | once per full batch, else every flush interval | with every event |
| Requests that are not sampled | get the connection without a proxy | collect and drop: most of the cost remains |
| Default of `qopt.sample-rate` | 1, everything | a lower share: rare statements stay unseen without anyone having asked for it |

## Decision
- `KnownLocations`: a place is trusted after 32 equal walks; after 60 more it is settled and walked again at most once
  in 10 seconds. At most 5,000 keys.
- `qopt.sample-rate` (0 to 1): a random choice per HTTP request, so N+1 is still seen in whole requests. Background work
  keeps its own `qopt.background-sample-rate`.

## Consequences
- A second place that shows up late is noticed after about a second of its executions (10 seconds for a settled place),
  at least 16 on average; until then they carry the first place. In 55,885 statements of PetClinic none did.
- Sampling loses what is rare. A statement executed n times is seen with probability 1 - (1 - rate)^n:

| Executions | Rate 0.5 | Rate 0.2 | Rate 0.1 |
|---|---|---|---|
| 1 | 50% | 20% | 10% |
| 5 | 97% | 67% | 41% |
| 20 | 100% | 99% | 88% |

- With sampling, counts and total times on the platform are those of the collected requests, not of all.
- An event waits for its batch as long as before, at most the flush interval.
