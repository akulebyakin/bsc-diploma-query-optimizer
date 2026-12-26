# Compare two versions of an application

Runs the old and the new version in turn, on the same data and limits, and says whether the new one is faster and still
gives the same result ([ADR 0091](../decisions/0091-run-both-versions-under-equal-conditions.md)).

Needs Docker, an image of each version with the qopt starter, and an anonymized `pg_dump -Fc` copy of the database.

## Run
```bash
./mvnw -pl qopt-compare -am package -DskipTests
java -jar qopt-compare/target/qopt-compare-0.1.0-SNAPSHOT-exec.jar run docs/comparisons/examples/http-request.json \
  --snapshots /path/to/copies --out report.json
```

`validate` instead of `run` only checks the document.

| Verdict | Meaning | Exit code |
|---|---|---|
| Faster, No difference, Inconclusive | not worse, as far as measured | 0 |
| - | invalid document or usage | 1 |
| Slower, Different result | the change makes something worse | 2 |
| - | the run failed | 3 |
| None: the old version differs from itself | too noisy, repeat on a quiet machine | 4 |

## Document
Schema: [`comparison.schema.json`](../../qopt-compare/src/main/resources/comparison.schema.json). Unknown members are
refused.

| Member | Meaning | Default |
|---|---|---|
| `before.image`, `after.image` | images of both versions | required |
| `snapshotFile` | name of the copy in the `--snapshots` folder | required |
| `trigger` | what starts the scenario, see below | required |
| `measure` | name of the run, as on the Live page, e.g. `GET /orders` or `JOB Reports.nightly` | required |
| `warmupRuns`, `measuredRuns`, `checkedRuns` | per version; `checkedRuns` also compare the result | 10, 30, 3 |
| `minRunMs` | a scenario that only reads is started several times per run, until the run lasts this long | 200 |
| `ignoreFields` | columns and JSON fields that may differ | none |
| `application` | port, ready address, CPUs, memory, environment | 8080, `/actuator/health`, 1, 1024 MB |
| `services` | fake external services with a fixed delay | none, 20 ms |
| `kafka.outgoingTopics` | a broker for each version; messages of these topics are compared | no broker |
| `containers` | further containers, e.g. Redis, one for each version | none |

| Trigger | Starts |
|---|---|
| `{"type": "command", "command": ["./test.sh"]}` | a program on this machine; `QOPT_BASE_URL` is the address of the version |
| `{"type": "http", "method": "GET", "path": "/orders"}` | one request; its response is compared |
| `{"type": "message", "topic": "orders", "value": {}}` | one Kafka message |
| `{"type": "schedule"}` | nothing: waits for the next run of the job; its interval must be longer than about 2 s |

These places are filled in inside `application.environment`: `${database.url}`, `${database.host}`, `${database.name}`,
`${database.user}`, `${database.password}`, `${services.url}`, `${kafka.servers}`, `${container.<name>}`. The usual Spring
Boot variables for the database and Kafka are set without it.

## Good to know
- The ready address should use the database: it is called before each run until the connections are open again.
- A command comes from the document and runs with your rights. Run only documents you trust.
- Nothing is uploaded; the report stays on your machine.
