# Caching and rate limits

## 1. HTTP caching
- API responses carry no validators (`ETag`, `Last-Modified`) and are not meant to be cached by clients or proxies.
  The responses that contain a new access key (`registerProject`, `createAccessKey`) set `Cache-Control: no-store`
  explicitly; other API responses get the cache headers of Spring Security's default header writer, which forbid
  caching. Conditional requests (`If-None-Match`) are not supported.
- The web interface's static files (served by `qopt-web`) are cached for a year under content-hashed names; its
  `index.html` is sent with `Cache-Control: no-cache` (`qopt-web/nginx.conf`).

## 2. Server-side caches (what a client may notice)
`qopt-api` and `qopt-ingest` keep a few values in Redis (ADR 0022). Each cache is cleared by the event that makes it
stale, and has a time to live as a fallback if that event is lost. When Redis is unavailable, the services read the
database instead.

| Cache | Service | Content | Cleared by | Time to live | Effect for a client |
|---|---|---|---|---|---|
| `latestAnalysis` | qopt-api | `GET /projects/{id}/analyses/latest` | `AnalysisCompleted` | 5 min | A new run is visible when the event arrives, at the latest after 5 min |
| `recordedRequests` | qopt-api | request counts of `getVerificationOptions` | `VerificationCompleted` of that suggestion | 5 min | Counts may be up to 5 min old; `startVerification` re-reads the database |
| `roles` | qopt-api | `GET /roles` | - | 1 h | Reference data; changes only with a migration |
| assistant conversations | qopt-api (Redis `qopt:api:assistant:conversation:<id>`) | the last 20 messages of a conversation and its pinned problem (ADR 0046) | - | 24 h after the last message (`QOPT_ASSISTANT_HISTORY_TTL`) | After that `getConversation` and `sendMessage` answer 404; the user starts a new conversation. Not a cache of platform data: the tools read the database on every question |
| key digests | qopt-ingest | project key lookups of the ingest endpoint | `ProjectKeyRotated` | 10 min (`QOPT_INGEST_KEY_CACHE_TTL`) | After `createAccessKey` the old key is refused when the event arrives; if the event is lost, at the latest after the time to live |

Everything else (problems, suggestions, verifications, users, connection status) is read from the database on every
request, so polling sees changes at once.

## 3. Rate limits
**The platform API has no general rate limit and no quota.** There are no `RateLimit` headers. It is not implemented:
an installation serves one organisation, every caller is signed in, and the load test of the local stack
(`docs/testing/load/README.md`) measured how the services behave under load instead. This is a known gap
([strategy](../strategy.md), section 9). The one exception is `sendMessage` of the query tuning assistant (since 0.9.0,
ADR 0046): every message costs money at a model provider, so it is limited per user and answers `429` with
`Retry-After` (table below).

Limits that do exist:

| Limit | Where | Value | Answer when exceeded |
|---|---|---|---|
| Failed sign-ins | Keycloak brute-force detection | lock after 5 failures, 60 s doubling up to 15 min | Keycloak login page shows the lock |
| Page size | paged operations | 1 to 200 | 422 `VALIDATION_FAILED` (`OUT_OF_RANGE`) |
| Verification repetitions | `startVerification` | 10 to 50 | 422 `VALIDATION_FAILED` (`OUT_OF_RANGE`) |
| Active verifications per suggestion | `startVerification` | 1 | 409 `VERIFICATION_RUNNING` |
| Worker concurrency | `qopt-worker` | one replay at a time per worker | jobs wait in the queue (`queuePosition`) |
| Ingest body size | `qopt-ingest` | 8 MB (`QOPT_INGEST_MAX_BODY_SIZE`) | 400 `{"error": "request body larger than ... bytes"}` |
| Statements per ingest batch | `qopt-ingest` | 5 000 | 400 |
| Assistant messages per user | `sendMessage` (Redis counter per user and minute) | 10 per minute (`QOPT_ASSISTANT_REQUESTS_PER_MINUTE`) | 429 `ASSISTANT_RATE_LIMITED`, `Retry-After` = seconds to the next minute (also `retryAfterSeconds`) |
| Assistant tokens per user | `sendMessage` (Redis counter per user and UTC day) | 200 000 input + output tokens a day (`QOPT_ASSISTANT_DAILY_TOKEN_BUDGET`) | 429 `ASSISTANT_BUDGET_EXCEEDED`, `Retry-After` = seconds to UTC midnight; the message that crosses the budget is still answered |
| Assistant message length | `sendMessage` | 1 to 2 000 characters (code points after NFC) | 422 `ASSISTANT_INPUT_REFUSED` |

The assistant counters are shared by all qopt-api instances through Redis; if Redis is unavailable, the assistant answers
503 `ASSISTANT_UNAVAILABLE` and the rest of the API is not affected. The input guard runs before the limit, so a
refused message (empty, too long, injection pattern) costs nothing and is not counted
([limitations](../../ai-assistant/05-limitations.md)).

**Advice for clients.** Poll status resources every 5 seconds, not faster; fetch a token once per 5 minutes, not per
request; read pages of up to 200 items. If a rate limit is added, the [versioning policy](versioning.md) applies: it is
announced in the [changelog](../CHANGELOG.md), and the usual form would be 429 with `Retry-After`.
