# Back-end implementation plan

The pull-request-sized steps that implemented [`architecture.md`](architecture.md) and ADR 0016-0025. **All steps are
done**; what each one changed is in its pull request and in `LOG.md`. Criterion status:
[`criterion-status.md`](criterion-status.md).

## Dependency graph and waves
```mermaid
flowchart LR
    B1["B1 contract"]
    B2["B2 skeleton, Java 25"]
    B3["B3 migrations, roles"]
    B4["B4 qopt-ingest"]
    B5["B5 qopt-worker"]
    B6["B6 qopt-api foundation"]
    B7["B7 security, Keycloak"]
    B8["B8 projects, copies, users"]
    B9["B9 problems, suggestions"]
    B10["B10 verifications, analyses"]
    B11["B11 remove qopt-platform"]
    B12["B12 SPA on real API"]
    B13["B13 images, compose"]
    B14["B14 observability"]
    B15["B15 quality gates"]
    B16["B16 continuous deployment"]
    B17["B17 load and stress test"]
    B18["B18 final docs"]
    B2 --> B3 --> B4 & B5 & B6
    B6 --> B7 --> B8 & B9 & B10
    B5 --> B10
    B4 & B5 & B8 & B9 & B10 --> B11
    B1 --> B12
    B8 & B9 & B10 --> B12
    B4 & B5 & B6 --> B13 --> B14
    B11 --> B15
    B12 & B13 & B14 & B15 --> B16 --> B17 --> B18
```
## Steps
| Step | What | ADR | Pull request |
|---|---|---|---|
| B1 | Contract update: PATCH for cancel and deactivate, Keycloak sign-in, analyses, paging, bearer scheme | 0019, 0021 | #160 |
| B2 | Module skeleton: Java 25 services, Java 17 libraries, `qopt-service-commons`, `qopt-migrate` | 0017, 0020 | #159 |
| B3 | Service roles and grants, migrations V14-V17 | 0016, 0017, 0019 | #161 |
| B4 | `qopt-ingest`: key check, batch insert, `IngestBatchReceived`, Redis key cache | 0017, 0018 | #163 |
| B5 | `qopt-worker`: analysis and verification jobs on Kafka, fallback sweep | 0017, 0018 | #165 |
| B6 | `qopt-api` foundation: JPA, Problem Details, springdoc, contract test | 0021 | #164 |
| B7 | Keycloak BFF: browser sessions in Redis, bearer tokens for scripts, role matrix | 0019, 0022 | #158, #167 |
| B8 | Projects, keys, database copies, users, roles | 0021 | #174 |
| B9 | Problems and suggestions | 0021 | #173 |
| B10 | Verifications and analyses | 0012, 0021 | #172 |
| B11 | Remove `qopt-platform`; V18 retires `qopt_app` | 0029 | #188 |
| B12 | SPA on the real API, system test, CI job `system` | 0011, 0025 | #191 |
| B13 | Docker images and the compose stack | 0023 | #162, #170 |
| B14 | Observability: Prometheus, Grafana, Loki, alerts | 0023 | #157, #169 |
| B15 | Quality gates: Sonar, Dependency-Check, Trivy, licences | 0024 | #171 |
| B16 | Continuous deployment to Coolify, rollback | 0025 | #168 |
| B17 | Load and stress test ([`docs/testing/load/`](../testing/load/README.md)) | 0020, 0023 | #194 |
| B18 | Final documentation | - | #189, #192 |

Thesis features after the review (T1 N+1 replay, T2 scenario documents, T3 assistant, T4 loop-closing evidence):
`PLAN.md` and ADR 0026, 0027, 0035.
