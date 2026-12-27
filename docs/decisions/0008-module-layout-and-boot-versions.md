# ADR 0008: Module layout and Spring Boot versions - shared collector core, starters for Boot 3 and Boot 4, platform on Boot 4

- Status: accepted; amended by ADR 0020 (services on Java 25, libraries on Java 17), ADR 0017 (service modules) and ADR 0095 (each starter is one library)
- Date: 2026-11-01
- Deciders: owner
- Amends ADR 0004 (consequence "Spring Boot 4 / Hibernate 7 is out of MVP scope") and ADR 0007 (module list and Boot version). Both stay accepted otherwise.

## Context
ADR 0004 packaged the collector as one Spring Boot 3 starter and left Boot 4 applications as future work. ADR 0007 put the platform on Spring Boot without fixing the major version. By 2026-11-01:
- Spring Boot 3.5 is out of open-source support; the current line is 4.1 (4.1.2, released 2026-10-22).
- The pinned PetClinic used for the MVP is a Boot 3.5.6 application; the current PetClinic `main` is Boot 4.1.
- The owner requires that the platform runs on a supported line and that the collector works in applications on earlier Boot versions.

A starter runs inside the target application. Its auto-configuration is compiled against one Boot major version: Boot 4 moved and split the auto-configuration modules and switched to Jackson 3 (`tools.jackson`), so a Boot 4 starter does not load in a Boot 3 application and the reverse.

## Options
| Criterion | A. One Boot 3 starter, platform on Boot 3.5 | B. One Boot 3 starter, platform on Boot 4 | C. Shared core + Boot 3 and Boot 4 starters, platform on Boot 4 |
|---|---|---|---|
| Platform on a supported line | No | Yes | Yes |
| Target apps on Boot 3 (PetClinic pin) | Yes | Yes | Yes |
| Target apps on Boot 4 | No | No | Yes |
| Duplicate code | None | None | Two thin auto-configuration modules |
| BOMs in the build | One | Two | Two |

## Decision
Option C. Maven multi-module build at the repository root:

| Module | Java release | Spring Boot | Content |
|---|---|---|---|
| `qopt-protocol` | 17 | none | Event contract as Java records; no dependencies |
| `qopt-collector-core` | 17 | none | DataSource proxy listener (datasource-proxy), SQL literal normalization, value shapes, code location, `Sampler`, bounded queue, HTTP sender (`java.net.http`), hand-written JSON writer |
| `qopt-spring-boot3-starter` | 17 | 3.5.x BOM | Auto-configuration for Boot 3 applications: wraps the `DataSource`, registers the request filter, binds `qopt.*` properties |
| `qopt-spring-boot4-starter` | 17 | 4.1.x BOM | The same for Boot 4 applications |
| `qopt-verdict` | 17 | none | Pure statistics and verdict module of ADR 0006 (Apache Commons Math) |
| `qopt-platform` | 21 | 4.1.x BOM | Ingest, analysis, recommendations, verification, web UI |

Rules:
- `qopt-collector-core` has no Spring and no Jackson dependency, so the same code runs in both starters; JSON is written by hand against the `qopt-protocol` records. Its only runtime dependency is datasource-proxy (MIT).
- The parent POM does not inherit from a Spring Boot parent. Each Spring module imports its own `spring-boot-dependencies` BOM. Versions are pinned in the parent POM.
- `qopt-verdict` is a separate module instead of a package inside the platform, so that its purity (NFR3) is enforced by the build and it can be developed in parallel.
- Unit tests (`*Test`) run with Surefire and need no Docker; integration tests (`*IT`) run with Failsafe and may use Testcontainers. CI runs compile and unit tests only (owner decision 2026-11-01); `mvn verify` runs everything locally.
- Hibernate is not a compile dependency of the collector: it works on JDBC, so Hibernate 6 and 7 are both covered. The optional Hibernate metamodel export (PLAN.md cut order) would need one adapter per Hibernate major version.

## Consequences
- Both starters are in the MVP. PetClinic (pinned, Boot 3.5.6) is verified with the Boot 3 starter; the Boot 4 starter is verified with a minimal Boot 4 test application in its integration tests.
- ADR 0004 consequence "Spring Boot 4 / Hibernate 7 is out of MVP scope" no longer holds for the collector. Other frameworks and Boot 2 remain out of scope.
- Two Boot BOMs mean two sets of managed versions (e.g. Jackson 2 vs 3, Spring Framework 6 vs 7). The core must not use any of them.
- The Boot 3 starter is tested against Boot 3.5.x only; support of earlier 3.x lines is not claimed.
- Copyleft dependencies are still asked for first (ADR 0007). In particular, H2 (MPL 2.0 / EPL 1.0) is not used for tests; tests use stub `DataSource`s or Testcontainers PostgreSQL.

## Amendment 2026-11-01: module `qopt-replay`
A seventh module is added for the replay part of PLAN.md Phase 2a step 9 (snapshot container, parameter synthesis, workloads, measurement protocol of ADR 0005):

| Module | Java release | Spring Boot | Content |
|---|---|---|---|
| `qopt-replay` | 21 | none | Snapshot database (per-job PostgreSQL container via Testcontainers used as a library, ADR 0007), parameter synthesis, index and N+1 workloads, measurement protocol; produces the run times for `qopt-verdict` |

Why a separate module instead of a package in `qopt-platform`:
- **No Spring.** The protocol is plain JDBC and Testcontainers; keeping Spring out makes the measured code path small and the dependencies explicit.
- **Testable alone.** Unit tests need no Docker and no application context; the integration tests start only PostgreSQL containers.
- **Parallel work.** It was built while detection and recommendations were developed in `qopt-platform` (wave 2, tracks D and E) without both editing the same module. The platform depends on it in wave 3 (snapshot registration, verification job, UI).

Java release 21 (not 17) because the module runs only inside the platform, never inside a target application. Testcontainers PostgreSQL (MIT) and the PostgreSQL JDBC driver (BSD-2-Clause) are compile dependencies.
