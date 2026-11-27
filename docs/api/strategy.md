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

Documented: the REST API of `qopt-api` under `/api/v1` (26 operations), the ingest endpoint of `qopt-ingest` and the
Kafka events between the services (cross-service contracts). Not documented as API: Actuator endpoints (management
port, not routed publicly, ADR 0023), Keycloak's own endpoints (referenced, not repeated).

## 2. Standards
- **OpenAPI 3.1** (JSON Schema 2020-12) for the HTTP contracts.
- **RFC 9457** Problem Details for every error body (`application/problem+json`), with a stable `code`.
- **RFC 9110** for method and status semantics; **RFC 6749 / 7636** (OAuth 2.0, PKCE) and **OpenID Connect** for
  sign-in; **RFC 6265** cookies (`SESSION`, `XSRF-TOKEN`).
- **ISO 8601** times with offset; JSON in UTF-8.
- **Mermaid** for diagrams, so that they are text, reviewed in pull requests and rendered by GitHub and the site.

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
| Published site | VitePress (Markdown pages, local search, Mermaid) and Redoc pages rendered by `redocly build-docs`; the build fails on a dead link | `.vitepress/config.mts`, `scripts/`; `npm run site:build`; GitHub Pages (`pages.yml`, under `/docs/`) or Cloudflare Pages (`npm run deploy:cloudflare`) |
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
`openapi.yaml` stays at the top of `docs/api/` rather than in `reference/`: the SPA, its mock test, the contract test,
`qopt-api`'s build and the CI workflows read it from there, and moving it buys nothing for a reader. Schemas are not
kept in a separate folder: they are `components/schemas` of the contract, so that each schema has one definition that
both the code and the reader see.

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
- YAML: two-space indentation, lines of at most 120 characters, flow style (`{ ... }`) only for short maps.
- Every operation has a `summary` (imperative or noun phrase, no final full stop) and a `description`; every
  parameter and schema property has a `description`.
- Every request and response body has at least one example; error responses use the shared `Problem` schema.
- Markdown: one `#` heading per page, sentence-case headings, a fenced block with a language for every command or
  body (`bash`, `http`, `json`, `ts`, `mermaid`), relative links inside the repository.
- No real secrets anywhere: placeholders such as `<access-token>` and keys that say `EXAMPLE` (gitleaks runs in CI).
- English; plain, precise wording; behaviour that does not exist is not described.

## 7. How the documentation stays in sync with the code
1. A change of the API is made in `openapi.yaml` first, then in the mock, the client and the server, in one pull
   request (ADR 0021).
2. `OpenApiContractIT` fails when the code's operations, parameters, schemas, status codes or security differ from the
   file (texts and examples are not compared, ADR 0031).
3. Every example in `docs/api/examples/` is a response (or request) of the real service on the demo data, captured by
   `ApiExamplesIT`; the test fails when a response differs from its file (times and the error `reference` are compared
   by form), when a response does not validate against its schema or has an undeclared property, or when a file is
   no longer produced. `ExampleReferencesTest` checks that each file is referenced from the operation and status it
   was captured for. The demo data's times are moved to a fixed day (2026-11-27), so "last 24 hours" means the same
   rows on every run. One example is hand-written and listed as such: the 500 response, which cannot be caused on
   purpose.
4. `npm run api:check` fails when the generated TypeScript types are out of date; the mock test validates every mock
   response against the schemas.
5. Redocly and Spectral fail the build on an invalid file, wrong naming, an error body that is not Problem Details or
   an example that does not match its schema; the rules for descriptions, roles and examples start as warnings and
   become errors in the pull requests that complete them (#202, #203). `lint-tests/check.mjs` proves that every custom
   error rule reports a deliberately wrong document.

## 8. Versioning
- The major version is in the URI (`/api/v1`). Additive changes (new optional field, new operation, new enum value
  documented as possible) stay in v1; a breaking change creates `/api/v2`, and v1 is kept until its clients moved.
- `info.version` is the version of the document (semantic versioning: minor for additions, patch for texts).
- Every version has an entry in [`CHANGELOG.md`](CHANGELOG.md); the rules are in
  [Versioning](reference/versioning.md).
- Deprecation: `deprecated: true` on the operation or field, a sentence naming the replacement, and a changelog entry.

## 9. Known gaps and limitations
Updated as the epic progresses; each item names why it is accepted or which issue closes it.
- openapi-diff does not compare array item schemas in OpenAPI 3.1 documents (ADR 0031). Closed for every captured
  response by the schema validation in `ApiExamplesIT`, which found one undeclared member (`instance` of Problem
  Details) that is now documented; responses that no example exercises are still covered by openapi-diff only.
- No rate limits and no idempotency keys exist in the API; [Caching and rate limits](reference/caching-and-rate-limits.md)
  and [Idempotency and concurrency](reference/idempotency-and-concurrency.md) say so and describe what exists instead.
- The ingest contract (`reference/ingest.openapi.yaml`) is written by hand from `qopt-protocol` and `qopt-ingest` and is
  linted, but no test compares it with the code, unlike the web API. Its errors are `{"error": "..."}`, not Problem
  Details (Spectral rule `qopt-error-problem-json` is off for that file only). The Kafka events are described in
  [Overview](guides/overview.md) section 5.3 from the records in `qopt-service-commons`; there is no AsyncAPI document.
- Times in the examples come from the synthetic demo data moved to 2026-11-27; rows that the demo data dates relative to
  its load time end up after that day, so some examples show times later than the request they belong to.
- The back end is not deployed yet (owner task, `docs/backend/deployment.md` section 11.1), so there is no public
  Swagger UI link; the local stack is the sandbox until then. The routes for Swagger UI are in both compose files
  (ADR 0025, amendment of 2026-11-27).
- The site is not published yet: GitHub Pages needs working GitHub Actions and, for a private repository, a paid plan;
  Cloudflare Pages needs the owner's account (`npm run deploy:cloudflare`). The site builds locally and in CI (artifact
  `api-docs-site`). The rendered Redoc pages load web fonts from a CDN; without network access they fall back to
  system fonts.
- `npm audit` of `docs/api` reports findings in its tools, all development dependencies (esbuild of the VitePress dev
  server; basic-ftp, extract-zip and zod of mermaid-cli's browser automation; katex in mermaid). Only mermaid's bundle
  reaches the published pages; its katex part renders math in diagrams, which these pages do not use. Recorded on
  2026-11-27; Dependabot proposes updates (`.github/dependabot.yml`).
- Behaviour that the reference states plainly instead of hiding (found while documenting every field, #202):
  `Verification.step` is 4 for DONE and null otherwise, `run` and `secondsLeft` are always null (the worker records no
  progress); the `workloadId` of a verification is checked but not stored, and `VerificationResult.workload` is null;
  `CurrentUser.lastProjectId` and `ProblemDetail.noSuggestionReason` are always null; `startVerification` does not
  refuse a suggestion whose statement changes data (`changesData`), only the client disables the button. These are
  limitations of the implementation, listed for the thesis, not documentation errors.
- An inconsistency kept as it is and documented: `listSuggestions` and `listVerifications` answer an unknown project
  with an empty page while the other project operations answer 404.
- Example data comes from the synthetic demo data set (`docs/database/test-data.md`), not from a production system:
  the values are produced by the real service, but the underlying rows are made up.
