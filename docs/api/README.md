# Query Optimizer Platform API documentation

The platform finds inefficient SQL in a Spring application, suggests fixes and verifies them by replaying the recorded
load on a copy of the database. This folder documents its HTTP API.

## Start here
| I want to | Read |
|---|---|
| Make a first call in ten minutes | [Getting started](guides/getting-started.md) |
| Go through a real workflow end to end | [Tutorial: from a connected application to a verified decision](guides/tutorial-verify-a-suggestion.md) |
| Understand sign-in, tokens, sessions, roles and security warnings | [Authentication and authorization](guides/authentication.md) |
| Understand how the documentation is organised and kept correct | [Strategy](strategy.md) |
| Look up an operation, a field or a status code | [`openapi.yaml`](openapi.yaml) (OpenAPI 3.1); Swagger UI at `/swagger-ui.html` of `qopt-api` |

Guides, topic pages, examples and the published site are being added under epic #199; this table grows with them.

## Contents
- [`openapi.yaml`](openapi.yaml) - REST API of `qopt-api` under `/api/v1`, 26 operations.
- [`guides/`](guides/) - [getting started](guides/getting-started.md),
  [tutorial](guides/tutorial-verify-a-suggestion.md), [authentication and authorization](guides/authentication.md).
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

Related: REST conventions and contract sync ([ADR 0021](../decisions/0021-rest-conventions-and-contract-sync.md)),
documentation metadata and examples ([ADR 0031](../decisions/0031-api-documentation-metadata-and-examples.md)),
back-end architecture ([`docs/backend/architecture.md`](../backend/architecture.md)).
