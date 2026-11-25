# qopt-service-commons

Contracts shared by the services `qopt-api`, `qopt-ingest` and `qopt-worker` (ADR 0017): no business logic, no Spring
Boot application, no dependencies. Java 25 (ADR 0020).

| Package | Content |
|---|---|
| `reference` | Enums of the reference tables (`PlatformRole`, `ProblemType`, `ProblemStatus`, `RecommendationKind`, `RecommendationStatus`, `VerificationStatus`, `VerdictCode`); `ReferenceDataIT` in `qopt-migrate` checks that each equals its table |
| `events` | Kafka event records (ADR 0018) with `eventId`, `schemaVersion`, `occurredAt` and the project ID as key; `Topics` with the topic names and the dead-letter suffix |
| `error` | `ErrorCode`: the `Problem.code` values of `docs/api/openapi.yaml` with the HTTP status of each; `ErrorCodeTest` compares the set with the contract |

The enum names `PlatformRole` and `VerdictCode` were kept from `qopt-platform` (the implementation plan calls them
`Role` and `Verdict`): `Verdict` is already a type in `qopt-verdict`, which `qopt-worker` uses next to these enums.
