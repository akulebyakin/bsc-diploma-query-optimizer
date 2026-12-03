# CI/CD pipeline

This page is the entry point for the university criterion "CI/CD pipeline" (diploma application: "automated tests
and deployment"). It describes the pipeline that exists in this repository, links the runs that show it working and
failing, and lists what is not done. It does not repeat the details that live elsewhere: the test-type split is in
[`docs/testing/README.md`](../testing/README.md#continuous-integration), the deployment design and runbook in
[`docs/backend/deployment.md` section 11](../backend/deployment.md#11-continuous-deployment-and-runbook-step-b16),
the decisions in ADR [0013](../decisions/0013-ci-runs-every-test-type.md),
[0024](../decisions/0024-quality-gates-and-dependency-scanning.md),
[0025](../decisions/0025-deployment-on-hetzner-with-coolify.md) and
[0039](../decisions/0039-attribution-check-on-pull-requests.md).

State checked on 2026-12-03 (times in Europe/Belgrade). Repository: public,
https://github.com/akulebyakin/bsc-diploma-query-optimizer.

## 1. Status at a glance

| Part | State on 2026-12-03 | Evidence |
|---|---|---|
| CI on pull requests | works; fast checks of the touched parts | any recent pull request, e.g. [run 396](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47046610548) |
| CI on `main` (full set) | **red since 2026-12-01**: tests green, the SonarQube step fails | [run 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46687486514), [run 394](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47006614567), [run 397](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47129410452) (run 398 for the merge of PR #257 was still queued when this page was written) |
| Last green `ci` run on `main` | [run 385](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46486622580), 2026-11-30 19:39. **Caveat:** the SonarQube step still had `continue-on-error` then; its gate result was ERROR (14 bugs, security rating 4) and did not block. `continue-on-error` was removed in PR #252 the same evening | job `java` of run 385, step "Sonar gate summary" |
| Images to GHCR | works; last push [deploy run 59](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46490811499), five images tagged `816aa0835061` and `main` | job summary "Images" with digests |
| Deployment to production (Coolify) | **not done**: secrets and `PUBLIC_HOST` are not set, so the step is skipped with a notice | same run, job "deploy to Coolify and smoke check": `not configured: COOLIFY_URL COOLIFY_TOKEN COOLIFY_RESOURCE_UUID PUBLIC_HOST` |
| Rollback workflow | **never run** (0 runs); it would fail on the same missing settings | `rollback.yml` |
| GitHub Pages | **not live**: build succeeds, deploy fails with 404 because Pages is not enabled | [pages run 39](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47129413750) |

The manual demo at https://qopt-demo.pages.dev was uploaded by hand to Cloudflare Pages. It is not produced by
this pipeline and is not evidence of continuous deployment.

## 2. Tool and runners

- **GitHub Actions**, five workflows in [`.github/workflows/`](../../.github/workflows/).
- Every job except one runs on the self-hosted runners labelled `hetzner-ci` (`hetzner-ci`, `hetzner-ci-2`; one
  Hetzner VM, 4 vCPU, 8 GB). They keep Maven, npm, SonarQube scanner, NVD, Trivy and Docker caches between jobs
  ([`docs/testing/README.md`](../testing/README.md#continuous-integration)).
- `attribution.yml` runs on GitHub's `ubuntu-latest`, so that its status does not wait behind the CI jobs (ADR 0039).

## 3. Pipeline

The CD part (images, Coolify, smoke check, rollback) is drawn in
[`deployment.md` section 11.0](../backend/deployment.md#110-pipeline); the diagram below shows how it hangs off CI.

```mermaid
flowchart TD
    subgraph PR["Pull request: fast path (only the parts the change touches)"]
        pr["push to a PR branch"] --> chg1["changes: which parts changed"]
        chg1 --> pj["java: compile, unit tests, Checkstyle, SpotBugs"]
        chg1 --> pw["web: Prettier, ESLint, types, contract types, component tests"]
        chg1 --> pa["api-docs: Redocly, Spectral, diagrams, site build"]
        pr --> att["attribution (ubuntu-latest)"]
        pj --> req{"required checks green?"}
        pw --> req
        pa --> req
        att --> req
        req -->|yes| merge["merge to main"]
    end
    subgraph MAIN["Push to main (every merge) and nightly 02:30 UTC"]
        merge --> chg2["changes: full set"]
        chg2 --> lint["lint and format: Checkstyle, SpotBugs, Prettier, ESLint, Spectral"]
        lint --> build["build: Maven reactor, demo build, five Docker images"]
        build --> tests["tests: unit, integration (Testcontainers), Playwright e2e, system test on the compose stack, database scripts"]
        tests --> gates["gates: JaCoCo and Vitest coverage, SonarQube, gitleaks, observability config"]
        gates --> arts["artifacts: coverage, test reports, Playwright report, Sonar result"]
        chg2 -.->|nightly only| nightly["mutation (PIT), adaptive UI on 11 devices, Dependency-Check, licences, npm audit, Trivy"]
    end
    arts --> ok{"ci conclusion success?"}
    ok -->|no| stop["no deployment"]
    ok -->|yes| imgs["deploy.yml / images: push to ghcr.io, tags SHA-12 and main"]
    imgs --> cfg{"Coolify secrets and PUBLIC_HOST set?"}
    cfg -->|"no (today)"| skip["notice: deployment skipped"]
    cfg -->|yes| cool["Coolify deploy and smoke check (deployment.md 11.0)"]
```

The boxes "lint", "build", "tests", "gates" are stages of the logic, not separate jobs: the jobs run in parallel
after `changes`, and each job runs its own lint, build and test steps in that order (table in section 4). A red job
fails the whole `ci` run, and `deploy.yml` starts only after a `ci` run with conclusion `success`.

## 4. Workflows and jobs

| Workflow / job | Trigger | What it does | Why |
|---|---|---|---|
| `ci.yml` / `changes` | every run | decides the set: PR = parts touched, fast checks only; `main`, manual or label `full-ci` = full set; schedule = full plus nightly | short feedback on PRs, full check on every merge (testing README) |
| `ci` / `java` | PR (fast), `main` (full) | Maven: compile, unit tests, Checkstyle, SpotBugs; on `main` also integration tests, JaCoCo gate (70 % lines per module), test and coverage summary, SonarQube gate, class-file level check | the Java code is the bulk of the system (ADR 0013, 0024) |
| `ci` / `libraries-jdk17` | `main` when a library or build file changed; nightly | the Java 17 libraries built and tested on JDK 17 | target applications run Java 17 (ADR 0020) |
| `ci` / `web` | PR (fast), `main` (full) | Prettier check, ESLint (0 warnings), TypeScript, contract types; on `main` Vitest with V8 coverage gate (70 % lines), demo build, Playwright e2e; nightly adaptive UI on 11 devices | the SPA has its own toolchain |
| `ci` / `api-docs` | PR when `docs/api/` changed; `main` | Redocly and Spectral lint of the OpenAPI documents, rule self-test, Mermaid rendering, documentation site build | the API contract is a deliverable |
| `ci` / `system` | `main` | builds the five production images with `scripts/docker/build-images.sh`, starts `docker-compose.yml`, runs the Playwright system test (Keycloak sign-in, ingest, verification) | proves the images work together |
| `ci` / `database-scripts` | `main` | builds `docs/database/` on a throwaway PostgreSQL 18.0 and runs its checks | the documented schema must stay buildable |
| `ci` / `observability` | `main` | `scripts/ci/check-observability.sh`: promtool, amtool, Loki, Alloy, dashboards | config errors found before deployment (ADR 0023) |
| `ci` / `secret-scan` | `main` | gitleaks over the full history with `.gitleaks.toml` | no secret in Git |
| `ci` / `mutation` | nightly, manual | PIT on verdict, replay and worker analysis | test strength of the core logic |
| `ci` / `dependency-scan` | nightly, manual | OWASP Dependency-Check (fails at CVSS ≥ 7), licence allow list, `npm audit` of production dependencies | known-vulnerable dependencies (ADR 0024) |
| `ci` / `image-scan` | nightly, manual | Trivy on every built image; fails on HIGH or CRITICAL with a fix (`.trivyignore.yaml` with reason and expiry) | vulnerable OS or library packages in images |
| `deploy.yml` / `images` | after a green `ci` on a push to `main` | builds and pushes `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate`, `qopt-web` to `ghcr.io/akulebyakin/` | one immutable image set per commit (ADR 0025) |
| `deploy.yml` / `deploy` | after `images` | sets `IMAGE_TAG` in Coolify, starts the deployment, smoke check; skipped with a notice when not configured | continuous deployment to the VM |
| `rollback.yml` | manual, input `sha` | checks the commit is on `main` and its images exist, deploys them, smoke check | return to an earlier image set; database not rolled back (deployment.md 11.7) |
| `pages.yml` | push to `main` touching `qopt-web/` or `docs/api/` | static demo (mock API) and API documentation site to GitHub Pages | public demo without a server |
| `attribution.yml` | PR events, comments, reviews | `scripts/ci/check_attribution.py`; commit status `attribution` | AGENTS.md rule, ADR 0039 |

Dependabot (`.github/dependabot.yml`) opens weekly update pull requests, which run the same PR checks.

## 5. Artifacts

| Artifact | Job | When |
|---|---|---|
| `java-coverage-html`: JaCoCo per module and aggregate, badges, `target/sonar-gate/` (gate status, measures, open bugs and vulnerabilities) | `java` | full runs |
| `java-test-reports`: Surefire and Failsafe XML, Checkstyle and SpotBugs XML, contract output | `java` | full runs; on PRs only on failure |
| `java17-test-reports` | `libraries-jdk17` | when it runs |
| `web-coverage-html`, `playwright-report` | `web` | full runs |
| `api-docs-site` (14 days) | `api-docs` | when it runs |
| `system-test`: Playwright report, traces, service logs | `system` | on failure |
| `pit-reports`, `dependency-reports`, `image-scan` | nightly jobs | nightly and manual runs |
| Job summaries: test counts per module, coverage per module, peak memory, Sonar gate table, image digests | all | every run |
| **Container images** `ghcr.io/akulebyakin/qopt-{api,ingest,worker,migrate,web}` | `deploy.yml` / `images` | after a green `ci` on `main` |

Image tags are the 12-character commit SHA (immutable, used by Coolify and rollback) and `main` (moving). `latest` is
never pushed.

## 6. Environments

| Environment | Where | State |
|---|---|---|
| dev | developer machine: `docker-compose.yml` with locally built images ([`docs/run-locally.md`](../run-locally.md)) | in use |
| test | CI on the self-hosted runners: Testcontainers PostgreSQL in the integration tests, the full compose stack in job `system`, throwaway PostgreSQL in `database-scripts` | in use on every `main` run |
| prod | intended: Coolify on a Hetzner VM running `deploy/compose.prod.yml` with the GHCR images (ADR 0025) | **not deployed**; no production URL exists |
| github-pages | intended: static demo and API documentation at `https://akulebyakin.github.io/bsc-diploma-query-optimizer/` | **not live** until a `pages` run is green (section 9) |

## 7. Secrets and settings

Secrets are kept only in GitHub Actions secrets and variables (and, for the running stack, in Coolify). None is in
the repository; `secret-scan` checks the whole history on every `main` run. CI generates the passwords it needs per
run (`openssl rand` in `database-scripts`, fresh secrets in `system`), and `sonar-gate.sh` replaces SonarQube's default
admin password by a random one and masks its token.

| Name | Kind | Used by | Set? |
|---|---|---|---|
| `GITHUB_TOKEN` | automatic | GHCR login and push (`packages: write`), attribution status | yes (automatic) |
| `COOLIFY_URL` | secret | `deploy.yml`, `rollback.yml` | **no** |
| `COOLIFY_TOKEN` | secret | `deploy.yml`, `rollback.yml` | **no** |
| `COOLIFY_RESOURCE_UUID` | secret | `deploy.yml`, `rollback.yml` | **no** |
| `PUBLIC_HOST` | variable | `deploy.yml`, `rollback.yml` (smoke check) | **no** |
| `COOLIFY_RESOURCE_KIND` | variable, optional | `deploy.yml`, `rollback.yml` | no (default `applications`) |
| `NVD_API_KEY` | secret, optional | `dependency-scan` | not known; without it Dependency-Check downloads without a key |

"Not set" for the four Coolify names is taken from the notice of [deploy run
59](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46490811499); the secrets list itself is
visible only to the owner. The secrets the production stack needs inside Coolify are listed in
[`deployment.md` section 11.1](../backend/deployment.md#111-owners-one-time-tasks).

## 8. Security scans

| Scan | Tool | Runs on | Blocks |
|---|---|---|---|
| Static analysis | SpotBugs, Checkstyle | PR (changed modules) and `main` | yes |
| Code quality and security rating | SonarQube Community, gate `qopt-overall` (coverage ≥ 80 %, duplication ≤ 3 %, reliability and security rating A) | `main` and manual runs, inside job `java` | yes |
| Secrets in history | gitleaks 8.30.1 (checksum verified) | `main` | yes |
| Dependencies | OWASP Dependency-Check, licence allow list, `npm audit --omit=dev` | nightly | the nightly run, not a deployment |
| Images | Trivy | nightly | the nightly run, not a deployment |
| AI attribution | `check_attribution.py` | every PR | yes (required status) |

Nightly [run 394](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47006614567) shows the
nightly jobs failing, for three separate reasons: `image-scan` (Trivy found HIGH findings that have a fix, 1 to 9 per
image), `dependency-scan` (Dependency-Check stopped with `NoDataException: No documents exist`, i.e. no NVD data on
the runner; this is not a vulnerability finding), and the adaptive UI step of `web` (14 of 210 device tests failed,
visual snapshot differences). Fixing them belongs to the containerization and testing work; this page only reports
them.

## 9. Evidence: runs

| What it shows | Run | Result |
|---|---|---|
| Full `ci` on `main`: all jobs, test counts in the `java` summary (978 unit and 649 integration tests, 0 failed), coverage per module, Prettier and ESLint steps in `web` | [ci 385](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46486622580), 2026-11-30 19:39 | success (Sonar non-blocking then, see section 1) |
| CD: five images built and pushed with SHA and `main` tags, Coolify step skipped with a notice | [deploy 59](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46490811499), 2026-11-30 20:02 | success |
| A pull request stopped by a failing unit test (`ErrorCodeTest`) and by Spectral (`qopt-response-example`) | [ci 381](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46465592118), 2026-11-30 | failure |
| `main` red although every test passed: SonarQube container gone after the tests (`no SonarQube server at http://127.0.0.1:9001 and SONAR_START=never`) | [ci 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46687486514) (also [ci 388](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46678024443)), 2026-12-01 | failure |
| Sonar gate ERROR: reliability rating C from 3 bugs; plus the nightly scans of section 8 | [ci 394](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47006614567), 2026-12-03 01:50 | failure |
| Latest push to `main` (merge of PR #256): tests green, Sonar server UP, gate ERROR on the same 3 bugs | [ci 397](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47129410452), 2026-12-03 15:40 | failure |
| Deployment blocked by red CI: `deploy` runs after failed `ci` runs are skipped | e.g. [deploy 64](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47010738241) | skipped |
| GitHub Pages: build green, deploy 404 (`Ensure GitHub Pages has been enabled`) | [pages 39](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47129413750), 2026-12-03 15:40 | failure |

Each run page shows the stage logs per job; the test report and linter output are in the job logs and in the
artifacts of section 5.

## 10. Criterion map

Row labels paraphrase the items of the criterion; the official wording is not stored in this repository
(`docs/university/` holds only the diploma application line "CI/CD pipeline: automated tests and deployment").
"Run" links point to section 9.

### Minimum

| Item | Where implemented | How to verify |
|---|---|---|
| Pipeline in a CI tool, started automatically | `.github/workflows/ci.yml` (PR, push to `main`, nightly, manual) | Actions tab; any run of section 9 |
| Lint and format | `java`: Checkstyle, SpotBugs (`config/`); `web`: Prettier, ESLint, TypeScript; `api-docs`: Redocly, Spectral | job logs of ci 385 (`web` steps "Format", "ESLint"); ci 381 (Spectral error) |
| Build | Maven reactor in `java`; demo build in `web`; images in `system` and `deploy.yml` | ci 385, deploy 59 |
| Automated tests | unit and integration (`java`, `libraries-jdk17`), component and e2e (`web`), system test (`system`), database checks | `java` summary of ci 385; failing test in ci 381 |
| Test and linter reports | job summaries; artifacts `java-test-reports`, `web-coverage-html`, `playwright-report`, `java-coverage-html` | artifacts of ci 385 |
| Pipeline fails on a failed step | no `continue-on-error` on any gate since PR #252 (only the non-blocking full `npm audit` of development tools keeps it, by design); required checks on `main` | ci 381, 390, 394 are red |
| Artifacts kept | section 5 | artifacts list of ci 385 |
| Deployment stage | `deploy.yml` after a green `ci`: GHCR push, then Coolify | deploy 59 (images pushed; Coolify **not done**: not configured) |
| Environments described | section 6 | this page |
| Secrets outside the code | section 7; gitleaks job | `.github/workflows/deploy.yml` reads `secrets.*` and `vars.*`; `secret-scan` in ci 385 |
| Description of the pipeline | this page, `docs/testing/README.md`, `deployment.md` section 11 | - |

### Restrictions

| Restriction | How it is met | How to verify |
|---|---|---|
| No secrets in the repository | GitHub secrets only; generated per-run passwords; gitleaks on the full history | `secret-scan` in ci 385; `.gitleaks.toml` allowlist entries each carry a reason |
| No deployment that bypasses the pipeline | `deploy.yml` runs only on `workflow_run` of `ci` with conclusion `success` on a push to `main`; `rollback.yml` deploys only images that `deploy.yml` pushed for a commit on `main` | deploy 64 skipped after red ci 394 |
| Gates are not switched off to get green | `continue-on-error` removed from the gates (PR #252); this PR fixes the Sonar step instead of making it optional | `ci.yml` |
| Reproducible images | pinned base images in `docker/java-service.Dockerfile` and `qopt-web/Dockerfile`; immutable SHA tag; no `latest` | deploy 59 summary (digests) |
| Expert access | public repository; no access needed | link above |

### Maximum, direction 2: containers

| Item | Where implemented | How to verify |
|---|---|---|
| Multi-stage images | `docker/java-service.Dockerfile` (build → runtime → job/service), `qopt-web/Dockerfile` (build → nginx) | files; [`deployment.md` sections 2-4](../backend/deployment.md#2-java-image-dockerjava-servicedockerfile) |
| Compose stacks | `docker-compose.yml` (dev, CI), `deploy/compose.prod.yml` (prod, intended), `deploy/compose.observability*.yml` | `system` job of ci 385 starts the stack |
| System test on the built images | job `system`, `scripts/system/system-test.sh` | ci 385, job `system` |
| Registry publish | `deploy.yml` / `images` to GHCR, SHA and `main` tags | deploy 59 summary |

### Maximum, direction 4: quality gates

| Item | Where implemented | How to verify |
|---|---|---|
| SonarQube gate | `scripts/ci/sonar-gate.sh`, step in `java` on `main` | gate table in the `java` summary; ci 394 (ERROR, 3 bugs listed); green only after this PR is merged and a `main` run passes |
| Coverage gates | JaCoCo 70 % lines per module (`pom.xml`), Vitest 70 % lines (`qopt-web/vite.config.ts`), Sonar overall coverage ≥ 80 % | coverage tables in the summaries of ci 385 |
| Required checks on `main` | branch protection: `attribution`, `changes`, `java`, `web`, `api-docs`; admins included; no force pushes | Settings → Branches (owner); API `branches/main/protection` |
| Required review | **not configured**: branch protection has no "required approving reviews" (`required_pull_request_reviews` is empty) and no ruleset exists; merged PRs #257, #256, #252 and #249 have no reviews | section 11 |

### Supporting, not claimed

- Observability of the pipeline and the stack: job `observability` checks the Prometheus, Alertmanager, Loki, Alloy and
  Grafana configuration; images carry the commit SHA, so a running container maps to one commit.
- Not claimed: advanced CD (blue-green, canary, automatic rollback) and infrastructure as code. The VM and Coolify are
  set up by hand ([`deployment.md` section 11.1](../backend/deployment.md#111-owners-one-time-tasks)).

## 11. Known gaps

1. **`main` is red.** Two causes, both in the SonarQube step of `java`; this pull request addresses both (section 12).
   No green `main` run with the blocking Sonar gate exists yet: run 385 was green only because the gate did not block.
2. **No production deployment.** The Coolify settings are not set (section 7); `deploy.yml` skips with a notice.
   `rollback.yml` has never run and would stop at its settings check.
3. **GitHub Pages not live.** Needs the owner setting in section 13.
4. **No review rule.** Every merged pull request so far was merged without a review in the GitHub API. With one owner
   and `enforce_admins` on, a rule "1 approving review" would block the owner's own pull requests unless a second
   account reviews them.
5. **Nightly scans red** for the reasons in section 8.

## 12. Change in this pull request: SonarQube step on `main`

Diagnosis from the logs:

- Runs 388 and 390: `BUILD SUCCESS` (peak used memory 6.8 and 5.9 GB of 8 GB), then
  `sonar-gate.sh` exited 2 with `no SonarQube server at http://127.0.0.1:9001 and SONAR_START=never`. The container
  started at the beginning of the job was no longer answering after about 20 minutes of tests. Why it stopped is not
  in the logs (the job did not record the container state).
- Runs 394 and 397: the server was up; the gate failed on `reliability_rating` 3 (C) from three bugs, all in
  `qopt-worker/.../assistant/`: `java:S5998` in `AssistantAnswer.java:131` (a regular expression that recurses once
  per character of a string literal) and `java:S2259` twice in `AssistantRepository.java` (the id returned by
  `INSERT ... RETURNING id` unboxed without a null check). Vulnerabilities: 0.

Changes:

| File | Change |
|---|---|
| `.github/workflows/ci.yml`, step "SonarQube analysis and quality gate" | before the analysis, prints the container state (status, exit code, OOM-killed); if it is not running, emits a warning, prints its last log lines and starts it again. The step still fails if the server does not come up |
| `scripts/ci/sonar-gate.sh` | with `SONAR_START=never` it waits up to 10 minutes for the given server instead of exiting at once; it sets the default quality profiles (`SONAR_PROFILES`, default "Sonar way core" for Java and XML) before the analysis |
| `AssistantAnswer.java` | possessive repetition `'(?:[^']|'')*+'`, the form already used in `FilterPredicates.java` |
| `AssistantRepository.java` | `Objects.requireNonNull` on the returned id, as in `AnalysisRepository` |
| `AssistantAnswerTest` | new test with a 9,600-character literal (below `MAX_SQL`): with the old expression it ends in `StackOverflowError`, with the new one it passes |

Why the profile is pinned: in a local check a SonarQube server that had been restarted made "Sonar way comprehensive"
the default Java profile, while a fresh server (every CI run so far) uses "Sonar way core". Without pinning, the
restart would silently change the rule set (locally 309 code smells and 3 different minor bugs instead of 14 smells
and 0 bugs). Pinning keeps the rules the gate has always used; no gate condition or threshold changes.

Verified locally (2026-12-03, Docker, JDK 25, the SonarQube image of `ci.yml`): `qopt-worker` unit tests (208),
Checkstyle and SpotBugs clean, `AssistantIT`. The two Sonar steps of `ci.yml` were extracted from the workflow file
and run as a script, with `docker kill` on the container between them: the step reported `status=exited exit=137
oom-killed=false`, started the container again, `sonar-gate.sh` waited until it was UP, pinned "Sonar way core" and
analysed: 0 bugs, 0 vulnerabilities, reliability and security rating A. The local gate was still ERROR on coverage
only, because the classes were built without tests and JaCoCo (CI measured 92.4 % in run 394). **Not yet verified on
GitHub:** the Sonar step runs only on `main`, so the first proof is the first `ci` run on `main` after the merge.

## 13. Owner settings

1. **GitHub Pages:** Settings → Pages → Build and deployment → Source: **GitHub Actions**. The repository is public,
   so the free plan is enough. Then re-run `pages` (or push a change under `qopt-web/`). The site is not live until a
   `pages` run is green.
2. **Coolify (optional):** the one-time tasks in
   [`deployment.md` section 11.1](../backend/deployment.md#111-owners-one-time-tasks), then the secrets and variables
   of section 7. Until then the deploy job keeps skipping with a notice, and this page must keep saying "not deployed".
3. **Review rule (optional):** Settings → Branches → `main` → "Require a pull request before merging" → 1 approval.
   See gap 4 before switching it on.
