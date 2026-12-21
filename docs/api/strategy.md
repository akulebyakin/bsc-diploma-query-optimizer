# API documentation strategy

How the documentation of the Query Optimizer Platform API is written, checked, versioned and published. Decisions
behind it: ADR 0021 (REST conventions, contract first) and ADR 0031 (texts and examples only in the contract file).
Epic: #199.

## 1. Audience and scope
| Reader | Needs | Entry point |
|---|---|---|
| Developer of an experiment script or another client | Token, first call, workflow, errors | [Getting started](guides/getting-started.md) |
| Developer of the SPA (`qopt-web`) | Exact shapes, codes, mock | [`openapi.yaml`](openapi.yaml), generated types |
| Operator of a monitored application | Connecting the collector to the ingest endpoint | [Ingest API](reference/ingest.openapi.yaml), [Tutorial](guides/tutorial-verify-a-suggestion.md) step 2 |
| Reviewer of the diploma | Completeness, accuracy, method | This page, [README](README.md) |

Documented: the REST API of `qopt-api` under `/api/v1` (40 operations), the ingest endpoint of `qopt-ingest` and the
Kafka events between the services (cross-service contracts). Not documented as API: Actuator endpoints (management
port, not routed publicly, ADR 0023), Keycloak's own endpoints (referenced, not repeated).

## 2. Standards
| Standard | Used for |
|---|---|
| OpenAPI 3.1 (JSON Schema 2020-12) | HTTP contracts |
| RFC 9457 Problem Details | every error body (`application/problem+json`) with a stable `code` |
| RFC 9110 | method and status semantics |
| RFC 6749 / 7636, OpenID Connect | sign-in (OAuth 2.0, PKCE) |
| RFC 6265 | cookies `SESSION`, `XSRF-TOKEN` |
| ISO 8601, UTF-8 | times with offset, JSON |
| Mermaid | diagrams as reviewable text, rendered by GitHub and the site |

## 3. Tools
| Purpose | Tool | Where |
|---|---|---|
| Specification | OpenAPI 3.1 YAML | `docs/api/openapi.yaml` |
| Structural contract test (code = file) | springdoc + openapi-diff | `qopt-api/.../contract/OpenApiContractIT.java` |
| Lint and validation | Redocly CLI (`recommended-strict` and project rules), Spectral with a custom ruleset and its self-test | `redocly.yaml`, `.spectral.yaml`, `lint-tests/`; `npm run lint`; CI job `api-docs` |
| Examples captured from real responses and checked against them | `ApiExamplesIT` (demo data, own JVM), `ExampleReferencesTest` | `docs/api/examples/`; record with `-Dqopt.examples.record=true` |
| Real responses validated against the schemas | JSON Schema 2020-12 (networknt) and an undeclared-property check | `ContractDocument` in `qopt-api` tests |
| Generated client types | openapi-typescript (`npm run api:check`) | `qopt-web` |
| Mock server | Mock Service Worker, validated against the schemas (Ajv) | `qopt-web/src/mocks/` |
| Interactive reference | Swagger UI in `qopt-api` (reviewed file and generated document) | `/swagger-ui.html` |
| Published site | VitePress (Markdown pages, local search, Mermaid) and Redoc pages rendered by `redocly build-docs`; the build fails on a dead link | `.vitepress/config.mts`, `scripts/`; `npm run site:build`; Cloudflare Pages (`npm run deploy:cloudflare`) |
| Diagram check | mermaid-cli renders every Mermaid block | `npm run lint:diagrams` (CI job `api-docs`) |

## 4. Folder structure
```
docs/api/
  README.md          table of contents (start here)
  openapi.yaml       REST API reference (source of truth, read by code and tests at this path)
  strategy.md        this page
  CHANGELOG.md       changes of the API by version
  reference/ingest.openapi.yaml   ingest API of qopt-ingest (collector to platform)
  guides/            task-oriented pages: getting started, tutorial, authentication, overview
  reference/         topic pages: errors, pagination, long-running operations, versioning, ...; other contracts
  examples/          request and response examples captured from the real service, one folder per operationId
```
`openapi.yaml` stays at the top: the SPA, its mock test, the contract test, the build and CI read it there. Schemas live
in its `components/schemas`, one definition for code and reader.

## 5. Naming conventions
| Element | Rule | Example |
|---|---|---|
| Path segment | plural noun, kebab-case, no trailing slash, no verbs (ADR 0021) | `/projects/{projectId}/access-key` |
| Path parameter | lowerCamelCase, `<resource>Id` | `{verificationId}` |
| Query parameter | lowerCamelCase, short | `page`, `size`, `sort`, `order`, `q` |
| operationId | lowerCamelCase, verb + noun | `listProblems`, `startVerification` |
| Schema | UpperCamelCase noun; `*Request` for bodies, `*Patch` for partial updates, `*List` for pages, `*Summary` for list items | `StartVerificationRequest`, `VerificationPatch` |
| Property | lowerCamelCase; times end in `At`; durations carry the unit | `requestedAt`, `durationMs`, `secondsLeft` |
| Enum value, error code | UPPER_SNAKE_CASE | `VERIFICATION_RUNNING` |
| Tag | lower case plural resource | `verifications` |
| Example file | `examples/<operationId>/<status>-<case>.json` | `examples/decide/409-decision-conflict.json` |
| Markdown file | kebab-case | `getting-started.md` |

The lint ruleset (issue #201) enforces the rules that a tool can check.

## 6. Formatting rules
| Item | Rule |
|---|---|
| YAML | two-space indent, ≤ 120 characters per line, flow style only for short maps |
| Operations | `summary` (no final full stop) and `description`; every parameter and property described |
| Bodies | at least one example each; errors use the shared `Problem` schema |
| Markdown | one `#` heading, sentence case, fenced blocks with a language, relative links |
| Secrets | placeholders only (`<access-token>`, keys saying `EXAMPLE`); gitleaks in CI |
| Language | English, plain; behaviour that does not exist is not described |

## 7. How the documentation stays in sync with the code
```mermaid
flowchart LR
    Y[openapi.yaml<br/>changed first] --> M[mock + client + server<br/>same PR]
    M --> C["OpenApiContractIT<br/>code = file (not texts)"]
    M --> E["ApiExamplesIT<br/>examples = real responses"]
    M --> T["npm run api:check<br/>types up to date"]
    Y --> L["Redocly + Spectral<br/>lint, own rules self-tested"]
```

| Check | Fails when |
|---|---|
| `OpenApiContractIT` | operations, parameters, schemas, status codes or security differ (texts and examples not compared, ADR 0031) |
| `ApiExamplesIT` | a captured example differs from the real response on the demo data (times and `reference` compared by form), does not validate, has an undeclared property, or is no longer produced. Demo times moved to 2026-11-27. Only the 500 example is hand-written |
| `ExampleReferencesTest` | an example file is not referenced from its operation and status |
| `npm run api:check`, mock test | generated TypeScript types out of date; a mock response does not match the schemas |
| Redocly, Spectral | invalid file, wrong naming, error body not Problem Details, example not matching; `lint-tests/check.mjs` proves each custom rule fires |

## 8. Versioning
| Rule | |
|---|---|
| Major version | in the URI (`/api/v1`); additive changes stay in v1; breaking → `/api/v2`, v1 kept until clients moved |
| `info.version` | semantic version of the document (minor = additions, patch = texts) |
| Changelog | every version in [`CHANGELOG.md`](CHANGELOG.md); rules in [Versioning](reference/versioning.md) |
| Deprecation | `deprecated: true`, a sentence naming the replacement, a changelog entry |

## 9. Known gaps and limitations
| Gap | Status |
|---|---|
| openapi-diff ignores array item schemas in 3.1 (ADR 0031) | closed for every captured response by schema validation in `ApiExamplesIT` (found and documented `instance`); other responses rely on openapi-diff |
| No rate limits, no idempotency keys | [Caching and rate limits](reference/caching-and-rate-limits.md), [Idempotency](reference/idempotency-and-concurrency.md) describe what exists instead |
| Ingest contract hand-written | linted, not compared with code; errors are `{"error": "..."}` (Spectral `qopt-error-problem-json` off for that file). Kafka events: [Overview](guides/overview.md) section 5.3, no AsyncAPI |
| Example times | demo data moved to 2026-11-27; rows dated relative to load time can be later than their request |
| Site fonts | Redoc pages load web fonts from a CDN; offline they fall back to system fonts |
| `npm audit` of `docs/api` | findings only in development tools (esbuild, mermaid-cli automation, katex in mermaid; pages do not render math); Dependabot proposes updates |
| Stated limitations | `Verification.step` 4 for DONE else null; `run`, `secondsLeft` null; `workloadId` checked, not stored (`VerificationResult.workload` null); `CurrentUser.lastProjectId` null |
| Inconsistency kept | `listSuggestions`, `listVerifications` answer an unknown project with an empty page; other project operations 404 |
| Example data | produced by the real service on synthetic demo data (`docs/database/test-data.md`) |
