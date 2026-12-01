# Query Optimizer Platform API documentation

The platform finds inefficient SQL in a Spring application, suggests fixes and verifies them by replaying the recorded
load on a copy of the database. This folder documents its HTTP API.

## Start here
| I want to | Read |
|---|---|
| Make a first call in ten minutes | [Getting started](guides/getting-started.md) |
| Go through a real workflow end to end | [Tutorial: from a connected application to a verified decision](guides/tutorial-verify-a-suggestion.md) |
| Understand sign-in, tokens, sessions, roles and security warnings | [Authentication and authorization](guides/authentication.md) |
| See how the API fits into the platform: context, components, request lifecycle, service contracts | [Overview](guides/overview.md) |
| Handle errors, pages, long-running jobs, retries, caches and limits | [Errors](reference/errors.md), [Pagination](reference/pagination.md), [Long-running operations](reference/long-running-operations.md), [Idempotency and concurrency](reference/idempotency-and-concurrency.md), [Caching and rate limits](reference/caching-and-rate-limits.md) |
| Know what changed and what counts as a breaking change | [Changelog](CHANGELOG.md), [Versioning](reference/versioning.md) |
| Connect a collector (ingest API) | [`reference/ingest.openapi.yaml`](reference/ingest.openapi.yaml) |
| Understand how the documentation is organised and kept correct | [Strategy](strategy.md) |
| Look up an operation, a field or a status code | [`openapi.yaml`](openapi.yaml) (OpenAPI 3.1); Swagger UI at `/swagger-ui.html` of `qopt-api` |

The same pages as a site (navigation, search, rendered reference, diagrams): `npm ci && npm run site:build` in
`docs/api`, then `npm run site:preview`; published by the Pages workflow under `/docs/` or to Cloudflare Pages
([strategy](strategy.md), section 3). Swagger UI: `/swagger-ui.html` of `qopt-api` (signed-in users).

## Contents
- [`openapi.yaml`](openapi.yaml) - REST API of `qopt-api` under `/api/v1`, 29 operations.
- [`guides/`](guides/) - [overview](guides/overview.md), [getting started](guides/getting-started.md),
  [tutorial](guides/tutorial-verify-a-suggestion.md), [authentication and authorization](guides/authentication.md).
- [`reference/`](reference/) - topic pages ([errors](reference/errors.md), [pagination](reference/pagination.md),
  [long-running operations](reference/long-running-operations.md),
  [idempotency and concurrency](reference/idempotency-and-concurrency.md),
  [caching and rate limits](reference/caching-and-rate-limits.md), [versioning](reference/versioning.md)) and the
  [ingest API](reference/ingest.openapi.yaml) of `qopt-ingest`.
- [`CHANGELOG.md`](CHANGELOG.md) - changes by version.
- [`strategy.md`](strategy.md) - tools, standards, naming, versioning, sync with the code, known gaps.
- [`examples/`](examples/) - request and response examples, one folder per operationId, captured from the real
  service on the demo data and checked on every build (see the strategy, section 7).
- [`redocly.yaml`](redocly.yaml), [`.spectral.yaml`](.spectral.yaml) - lint rules; [`lint-tests/`](lint-tests/) - their
  self-test.

## Check the documentation locally
```bash
cd docs/api && npm ci
```

```bash
npm run lint
```

```bash
npm run site:build
```

Related: REST conventions and contract sync ([ADR 0021](../decisions/0021-rest-conventions-and-contract-sync.md)),
documentation metadata and examples ([ADR 0031](../decisions/0031-api-documentation-metadata-and-examples.md)),
back-end architecture ([`docs/backend/architecture.md`](../backend/architecture.md)).
