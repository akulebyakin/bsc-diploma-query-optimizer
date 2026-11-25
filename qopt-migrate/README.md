# qopt-migrate

Flyway migrations of the platform database and the job that applies them (ADR 0017). The job connects only as
`app_admin`, the owner of the schema objects (`docs/database/security.md`), migrates and exits: exit code 0 means
the schema is current, a failed migration ends the process with a non-zero code. No running service holds the
`app_admin` password. Java 25 (ADR 0020).

- Migrations: `src/main/resources/db/migration/` (`V<n>__*.sql` are never edited once applied; `R__reference_data.sql`
  is repeatable) and the Java step `src/main/java/db/migration/V7_1__normalize_workload_data.java` (ADR 0028).
- Synthetic test data for demonstrations: `src/main/resources/db/testdata/`, only with the profile `demo`.
- Configuration: `src/main/resources/qopt-migrate.yml` (not `application.yml`, because `qopt-platform` has this module
  on its classpath until step B11); environment variables `QOPT_DB_URL`, `QOPT_DB_ADMIN_USER`, `QOPT_DB_ADMIN_PASSWORD`.
- Artifacts: the plain jar (migrations only, used by `qopt-platform` and later by the services' integration tests) and
  the executable jar with the classifier `exec`.

```bash
./mvnw -pl qopt-migrate -am package -DskipTests
QOPT_DB_ADMIN_PASSWORD=... java -jar qopt-migrate/target/qopt-migrate-0.1.0-SNAPSHOT-exec.jar
SPRING_PROFILES_ACTIVE=demo QOPT_DB_ADMIN_PASSWORD=... java -jar qopt-migrate/target/qopt-migrate-0.1.0-SNAPSHOT-exec.jar
```

Tests (`./mvnw -pl qopt-migrate -am verify`, Docker for `*IT`): the database set up as in production
(`docs/database/sql/01_roles.sql`, then this job), `SchemaMatchesDocumentationIT` (migrations equal the reference DDL
in `docs/database/sql/`), `ConstraintsIT`, `DatabasePrivilegesIT` (an access decision for every table, AGENTS.md
checklist), `ReferenceDataIT` (Java enums of `qopt-service-commons` equal the reference tables), migrations from older
versions (`ReferenceDataIT`, `WorkloadDataMigrationIT`), the job itself (`MigrateApplicationIT`).
