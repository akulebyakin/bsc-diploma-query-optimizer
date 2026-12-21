# ADR 0060: Connection status and collector heartbeat

- Status: accepted (asked for by the owner on 2026-12-21)
- Date: 2026-12-21

## Context
The owner could not tell whether a monitored application is connected and sending. The only signal was
`ConnectionStatus.state` on Settings > Connection: `WAITING` until the first statement, then `RECEIVING` forever. The
collector sent nothing while the application ran no SQL, and a request with a replaced key left no trace.

## Options
| Criterion | A. Derive from `ingest_batch` only | B. Heartbeat + contact table (chosen) |
|---|---|---|
| Running but idle application | looks stopped | `IDLE` |
| Application still sends the old key | invisible | `REJECTED` with a count |
| Cost | none | 1 empty request per minute per application, 1 table |

## Decision
- Collector: when nothing was sent for `qopt.heartbeat-interval` (default 60 s), send an empty batch. Ingest answers
  it with 202 and stores no batch.
- Table `collector_contact` (V26), one row per project: `last_seen_at`, `last_data_at`, and the digest and hint of the
  replaced key with `last_rejected_at` and `rejected_count`. `createAccessKey` keeps the old digest; ingest counts
  requests that carry it. Only the API reads the digest (not `app_read`).
- The API derives the state; first match wins:

| State | Rule | UI |
|---|---|---|
| `REJECTED` | old key seen in the last 10 min, after the last good contact | red dot, "Wrong key" |
| `WAITING` | no contact yet | grey dot, "Not connected" |
| `LIVE` | data in the last 2 min | green dot, "Live" |
| `IDLE` | contact in the last 3 min | grey dot, "Idle" |
| `SILENT` | otherwise | amber dot, "No data" |

- Web: dot + word in the project switcher and Projects list (with "Last data"), a pill on the Problems header, a
  one-line banner with "Check" for `SILENT` and `REJECTED`, and a status block on Settings > Connection. No new
  text beyond one word per state (owner rule: minimal text).

## Consequences
- `RECEIVING` is removed from the contract (`docs/api/CHANGELOG.md`, 0.10.0).
- An application on an older collector shows `SILENT` between bursts of SQL until it is upgraded.
- The windows are constants in `ConnectionState`; changing them is a code change.
