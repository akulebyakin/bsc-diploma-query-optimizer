# qopt-service-commons

Contracts shared by the services `qopt-api`, `qopt-ingest` and `qopt-worker` (ADR 0017) and their shared logging and
tracing set-up (ADR 0023): no business logic apart from the statement fingerprint that ingest stores and the analysis
reproduces (ADR 0029), no Spring Boot application. Java 25 (ADR 0020). The Spring and Micrometer
dependencies are optional: a module that uses only the contracts gets none of them.

| Package | Content |
|---|---|
| `reference` | Enums of the reference tables (`PlatformRole`, `ProblemType`, `ProblemStatus`, `RecommendationKind`, `RecommendationStatus`, `VerificationStatus`, `VerdictCode`); `ReferenceDataIT` in `qopt-migrate` checks that each equals its table |
| `events` | Kafka event records (ADR 0018) with `eventId`, `schemaVersion`, `occurredAt` and the project ID as key; `Topics` with the topic names and the dead-letter suffix |
| `error` | `ErrorCode`: the `Problem.code` values of `docs/api/openapi.yaml` with the HTTP status of each; `ErrorCodeTest` compares the set with the contract |
| `workload` | `StatementFingerprint`: the fingerprint text and SHA-256 of a normalized statement, stored by `qopt-ingest` and reproduced by the analysis of `qopt-worker` (ADR 0029); `V7_1FingerprintTest` in `qopt-migrate` compares it with the frozen copy of migration V7.1 (ADR 0028) |
| `observability` | Auto-configuration shared by the services: defaults `logging.structured.format.console=ecs` and `management.tracing.sampling.probability=1.0` (lowest precedence, a service can override them), the `X-Trace-Id` response header filter (after the observation filter, before Spring Security), `TraceReferences` (short reference `7F3A-21C9` of a trace ID for Problem Details) |

## Observability in a service
A service gets the shared set-up by adding, next to this module, `org.springframework.boot:spring-boot-micrometer-tracing-opentelemetry`
and `io.micrometer:micrometer-tracing-bridge-otel` (versions from the Spring Boot BOM; no exporter). The set-up is
active only when Micrometer Tracing is on the class path and `qopt.observability.enabled` is not `false`, so the tests
of `qopt-migrate`, which use only the contracts, keep their log format.
Each line then carries `traceId` and `spanId` (from the MDC) and `service.name` (`spring.application.name`).

The enum names `PlatformRole` and `VerdictCode` were kept from the removed `qopt-platform` (the implementation plan calls them
`Role` and `Verdict`): `Verdict` is already a type in `qopt-verdict`, which `qopt-worker` uses next to these enums.
