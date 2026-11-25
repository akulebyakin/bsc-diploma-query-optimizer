# ADR 0022: Redis for HTTP sessions and two small caches

- Status: accepted (owner, 2026-11-25)
- Date: 2026-11-25
- Deciders: owner; architecture role

## Context
The maximum level of the criterion asks for caching with Redis. A cache added only to tick a box is a liability
(stale data, more failure modes). The design has three real needs:
- the backend for frontend keeps the user's session and OAuth tokens on the server (ADR 0019); keeping them outside the
  JVM lets `qopt-api` restart or scale without signing everyone out;
- every ingest request looks up the project by the SHA-256 digest of its key; this is the hot path;
- reference data (roles with names and descriptions) never changes at run time.

## Options
| Criterion | A. Redis for sessions and two caches | B. Redis caching of API lists as well | C. In-memory caches only |
|---|---|---|---|
| Meets the criterion | Yes | Yes | No |
| Stale data risk | Low (explicit eviction) | Higher (lists change after every analysis) | Low |
| Sessions survive a restart | Yes | Yes | No |

## Decision
Option A.
- Spring Session Data Redis for `qopt-api` sessions (timeout proposal 30 minutes).
- Spring Cache with Redis:
  - `projectByKeyDigest` in `qopt-ingest` (TTL proposal 10 minutes as a fallback; evicted at once by the
    `project.key-rotated` event, ADR 0018, so an old key stops working immediately);
  - `roles` in `qopt-api` (TTL 1 hour).
- Key prefixes per service (`qopt:api:`, `qopt:ingest:`); values serialised as JSON.
- Lists (problems, suggestions, verifications) are not cached: they come from views with one query each and change
  after every analysis or verification.
- Redis runs without persistence for caches; losing it signs users out and empties caches, nothing else.
- Redis requires a password (environment variable) and is not reachable from outside the Docker network.

## Consequences
- Cache hits, misses and evictions are visible through Micrometer cache metrics in Grafana.
- A Redis outage makes `qopt-api` unusable (no sessions) and ingest slower (database lookups); the health check reports
  it and the "service down" alert covers it.
