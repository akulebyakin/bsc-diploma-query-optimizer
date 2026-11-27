# Versioning and deprecation

## 1. Two version numbers
| Number | Where | Meaning |
|---|---|---|
| API major version | the path, `/api/v1` | A client written for v1 keeps working as long as v1 exists |
| Document version | `info.version` of `openapi.yaml`, e.g. `0.3.0` | Semantic version of the contract document; listed in the [changelog](../CHANGELOG.md) |

The document version starts with 0 because the platform has no external users yet; the rules below already apply.

## 2. What is a breaking change
| Change | Breaking? | Where it goes |
|---|---|---|
| New operation, new optional request field, new response field | No | v1, minor document version |
| New value of an enum in a response | No, if clients treat unknown values as "other" (they must) | v1, minor |
| New error code for a new situation | No, if clients fall back on the HTTP status for unknown codes (they must) | v1, minor |
| Text, example or description changes | No | v1, patch |
| Removing or renaming an operation, field or enum value; making an optional request field required; changing a type or the meaning of a value; changing a status code | Yes | `/api/v2` |
| A nullable response field becoming non-null | No | v1 |
| A non-null response field becoming nullable | Yes in principle; allowed in 0.x only when the old declaration was wrong (the server already sent `null`) and recorded in the changelog | v1 in 0.x |

Clients therefore must ignore unknown response fields and handle unknown enum values and error codes.

## 3. Deprecation
1. The operation or field is marked `deprecated: true` in `openapi.yaml`, with a sentence naming the replacement.
2. The changelog records the deprecation with the date.
3. It keeps working for at least one minor release of the document, and as long as a known client uses it; then it
   is removed in the next major version.

The API does not send `Deprecation` or `Sunset` headers yet; the contract and the changelog are the channel.

## 4. How a change is made (ADR 0021)
1. Change `openapi.yaml` first, then the mock in `qopt-web`, the client types (`npm run api:types`) and the server, in
   one pull request.
2. `OpenApiContractIT` fails until the code matches the file; `ApiExamplesIT` fails until the examples are recorded
   again; `npm run lint` checks the file.
3. Raise `info.version` and add a changelog entry.

## 5. Other contracts
- **Ingest** (`qopt-ingest`, collector to platform): versioned by `protocolVersion` in the body (currently 1); a batch
  with another version is refused with 400. See [Overview](../guides/overview.md), section 5.
- **Events** (Kafka, between the services): each event carries `schemaVersion` (currently 1); a consumer rejects a
  version it does not know, and the record goes to the dead-letter topic.
