# CI/CD pipeline

Entry point for the university criterion "CI/CD pipeline". State checked on **2026-12-07**. Repository: **public**,
https://github.com/akulebyakin/bsc-diploma-query-optimizer (no access needed). Details that live elsewhere: test types
in [`docs/testing/README.md`](../testing/README.md#continuous-integration), deployment runbook in
[`docs/backend/deployment.md` section 11](../backend/deployment.md#11-continuous-deployment-and-runbook-step-b16),
decisions in ADR [0013](../decisions/0013-ci-runs-every-test-type.md),
[0024](../decisions/0024-quality-gates-and-dependency-scanning.md),
[0025](../decisions/0025-deployment-on-hetzner-with-coolify.md).

## 1. Status at a glance

| Part | State on 2026-12-07 | Evidence |
|---|---|---|
| CI on pull requests | works; fast checks of the touched parts | [ci 417](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47726036761) (PR #263) |
| CI on `main` (full set) | **green** on the latest commit, with the blocking SonarQube gate (gate OK, reliability and security rating A). One run in between was red on timed-out component tests (ci 427, section 9) | [ci 418](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47728993333), [ci 420](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47734741738), [ci 425](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47774787520), [ci 430](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47821418393), [ci 437](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47835056817) |
| Images to GHCR | works; five images per commit, tags SHA-12 and `main` | [deploy 75](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47731917224), tag `4690cdc5acda` |
| Deployment to production | **live** at https://qopt.kulebiakin.com (Coolify on a Hetzner VM). The first deployment was started by hand through the Coolify API ([deployment.md 11.8](../backend/deployment.md#118-first-deployment-2026-12-07)); since [deploy 77](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47778424212) the pipeline deploys on its own: images, Coolify deployment and smoke check green. The next pipeline deployment, [deploy 80](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47827432319), **failed** in Coolify and production answered 503 for about 9 minutes; it was restored by pinning the previous commit. After the fix (PR #272) the pipeline deploys again: [deploy 83](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47843776418), image tag `0afce29823d5` (section 9) | section 9 |
| Rollback workflow | **never run** (0 runs) | `rollback.yml` |
| Nightly scans | Trivy and PIT green. **Dependency-Check red**: with `NVD_API_KEY` set it now completes and reports dependencies with CVSS 7.0 or higher (among them `jackson-databind`, `netty`, `spring-core`, `kafka-clients`); not yet triaged. In the same nightly run the SonarQube server did not come up within 10 minutes | [ci 429](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47814542451), 2026-12-07 |

![Green ci run on main](img/ci-main-green.png)

*Fig. 1. Full `ci` run 420 on `main`, all jobs green (nightly-only jobs skipped).*

![Sign-in page of the deployed platform](img/app-sign-in.png)

*Fig. 2. The deployed platform at https://qopt.kulebiakin.com.*

The demo at https://qopt-demo.pages.dev was uploaded by hand to Cloudflare Pages. It is not produced by this pipeline.

## 2. Tool and runners

- **GitHub Actions**, six workflows in [`.github/workflows/`](../../.github/workflows/).
- The jobs that build and test run on the self-hosted runners labelled `hetzner-ci` (Hetzner VMs `qopt-ci-1` and
  `qopt-ci-2`, each 4 vCPU, 8 GB, 80 GB disk); `ci-ok`, `auto-merge`, `fix-pr` and `review-pr` run on GitHub's. The own runners keep Maven, npm, SonarQube scanner, NVD, Trivy and Docker caches
  between jobs ([`docs/testing/README.md`](../testing/README.md#continuous-integration)). The jobs `java` and `system`
  start with [`scripts/ci/prune-runner-docker.sh`](../../scripts/ci/prune-runner-docker.sh): when the disk is at
  least 70 % full it removes Docker volumes and images that no container uses.
- `qopt-ci-2` also runs a second runner, only for the test repository `qopt-fix-plan-demo`
  ([ADR 0092](../decisions/0092-pull-requests-from-the-fix-plan.md)); both share its memory.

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
        pj --> req{"required checks green?"}
        pw --> req
        pa --> req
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
    cfg -->|no| skip["notice: deployment skipped"]
    cfg -->|yes| cool["Coolify deploy and smoke check (deployment.md 11.0)"]
```

The boxes "lint", "build", "tests", "gates" are stages of the logic, not separate jobs: the jobs run in parallel
after `changes`, and each job runs its own lint, build and test steps in that order (table in section 4). A red job
fails the whole `ci` run, and `deploy.yml` starts only after a `ci` run with conclusion `success`.

## 4. Workflows and jobs

| Workflow / job | Trigger | What it does | Why |
|---|---|---|---|
| `ci.yml` / `changes` | every run | decides the set: PR = parts touched, fast checks only; push to `main` = fast checks of what the push changed (~7 min); schedule, manual or label `full-ci` = full set | a merge deploys in minutes; slow suites nightly (owner, 2026-12-21) |
| `ci` / `java` | PR and `main` (fast), nightly (full) | Maven: compile, unit tests, Checkstyle, SpotBugs; nightly also integration tests, JaCoCo gate (80 % lines per module), test and coverage summary, SonarQube gate, class-file level check | the Java code is the bulk of the system (ADR 0013, 0024) |
| `ci` / `libraries-jdk17` | nightly | the Java 17 libraries built and tested on JDK 17 | target applications run Java 17 (ADR 0020) |
| `ci` / `web` | PR and `main` (fast), nightly (full) | Prettier check, ESLint (0 warnings), TypeScript, contract types; nightly Vitest with V8 coverage gate (70 % lines), demo build, Playwright e2e; nightly adaptive UI on 11 devices | the SPA has its own toolchain |
| `ci` / `api-docs` | PR when `docs/api/` changed; `main`; nightly | Redocly and Spectral lint of the OpenAPI documents, rule self-test, Mermaid rendering, documentation site build | the API contract is a deliverable |
| `ci` / `system` | nightly, after `java` (one 8 GB host) | builds the five production images with `scripts/docker/build-images.sh`, starts `docker-compose.yml`, runs the Playwright system test (Keycloak sign-in, ingest, verification) | proves the images work together |
| `ci` / `database-scripts` | nightly | builds `docs/database/` on a throwaway PostgreSQL 18.0 and runs its checks | the documented schema must stay buildable |
| `ci` / `observability` | nightly | `scripts/ci/check-observability.sh`: promtool, amtool, Loki, Alloy, dashboards | config errors found before deployment (ADR 0023) |
| `ci` / `secret-scan` | `main`, nightly | gitleaks over the full history with `.gitleaks.toml` | no secret in Git |
| `ci` / `mutation` | nightly, manual | PIT on verdict, replay and worker analysis | test strength of the core logic |
| `ci` / `dependency-scan` | nightly, manual | OWASP Dependency-Check (fails at CVSS ≥ 7), licence allow list, `npm audit` of production dependencies | known-vulnerable dependencies (ADR 0024) |
| `ci` / `image-scan` | nightly, manual | Trivy on every built image; fails on HIGH or CRITICAL with a fix (`.trivyignore.yaml` with reason and expiry) | vulnerable OS or library packages in images |
| `deploy.yml` / `images` | after a green `ci` on a push to `main` | builds and pushes `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate`, `qopt-web` to `ghcr.io/akulebyakin/` | one immutable image set per commit (ADR 0025) |
| `deploy.yml` / `deploy` | after `images` | sets `IMAGE_TAG` in Coolify, starts the deployment, smoke check; skipped with a notice when not configured | continuous deployment to the VM |
| `rollback.yml` | manual, input `sha` | checks the commit is on `main` and its images exist, deploys them, smoke check | return to an earlier image set; database not rolled back (deployment.md 11.7) |
| `ci` / `ci-ok` | every run | fails when any job of `ci` failed or was cancelled; a skipped job passes | one check for branch protection instead of a list of jobs (ADR 0048) |
| `auto-merge.yml` | PR opened, reopened, ready for review | turns on auto-merge (squash) for the owner's pull request with `AUTO_MERGE_TOKEN`; skips drafts, forks, the labels `no auto-merge` and `blocked`, and changes of `.github/workflows/` | no waiting for a person after green checks (ADR 0048) |
| `fix-pr.yml` | `ci` of a pull request failed | Claude Code reads the logs and corrects the code; the correction is checked, pushed to the same branch and described in a comment; at most two in a row. Skips drafts, forks, the labels `no claude fix` and `blocked`, and branches `claude/project-thread-*` (without the label `claude fix`) | a red pull request does not wait for a person (ADR 0097) |
| `review-pr.yml` | PR of another developer opened, reopened, ready for review | Claude Code comments on the lines; blocks nothing. Label `no claude review` skips it | a second reader for other developers (ADR 0097) |

Dependabot (`.github/dependabot.yml`) opens weekly update pull requests, which run the same PR checks.

| Concurrency group of `ci` | Runs | A newer run |
|---|---|---|
| `ci-<PR ref>` | pull request | cancels the older run |
| `ci-refs/heads/main` | push to `main` (fast set, gates the deployment) | waits; replaces a run that has not started yet |
| `ci-<ref>-nightly` | schedule, manual (full set) | waits; never holds back a merge or its deployment |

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
| prod | Coolify on the Hetzner VM `diploma-prod-1` running `deploy/compose.prod.yml` with the GHCR images (ADR 0025) | **live** since 2026-12-07: https://qopt.kulebiakin.com |
| github-pages | static demo and API documentation site | **not live** (Pages not enabled) |

## 7. Secrets and settings

No secret is in the repository; `secret-scan` (gitleaks) checks the whole history on every `main` run. CI generates the
passwords it needs per run, and `sonar-gate.sh` replaces SonarQube's default admin password by a random one. The
secrets of the running stack (16 generated values) are stored only in Coolify.

| Name | Kind | Used by | Set on 2026-12-07 |
|---|---|---|---|
| `GITHUB_TOKEN` | automatic | GHCR login and push | yes |
| `COOLIFY_URL`, `COOLIFY_TOKEN`, `COOLIFY_RESOURCE_UUID` | secrets | `deploy.yml`, `rollback.yml` | yes |
| `CF_ACCESS_CLIENT_ID`, `CF_ACCESS_CLIENT_SECRET` | secrets | `deploy.yml`, `rollback.yml` (Coolify is behind Cloudflare Access) | yes |
| `PUBLIC_HOST` | variable | smoke check | yes (`qopt.kulebiakin.com`) |
| `NVD_API_KEY` | secret | `dependency-scan` | yes |
| `AUTO_MERGE_TOKEN` | secret | `auto-merge.yml`, `fix-pr.yml` (personal access token of the owner, this repository only) | yes (2026-12-17); without it `auto-merge.yml` and `fix-pr.yml` change nothing |
| `CLAUDE_CODE_OAUTH_TOKEN` | secret | `fix-pr.yml`, `review-pr.yml` (`claude setup-token`, uses the owner's Claude subscription) | not yet on 2026-12-27; without it both write a notice |

## 8. Security scans

| Scan | Tool | Runs on | Blocks |
|---|---|---|---|
| Static analysis | SpotBugs, Checkstyle | PR (changed modules) and `main` | yes |
| Code quality and security rating | SonarQube Community, gate `qopt-overall` (coverage ≥ 80 %, duplication ≤ 3 %, reliability and security rating A) | `main` and manual runs, inside job `java` | yes |
| Secrets in history | gitleaks 8.30.1 (checksum verified) | `main` | yes |
| Dependencies | OWASP Dependency-Check, licence allow list, `npm audit --omit=dev` | nightly | the nightly run, not a deployment |
| Images | Trivy | nightly | the nightly run, not a deployment |

## 9. Evidence: runs

Each run page shows the logs per stage; test and linter reports are in the job summaries and the artifacts of
section 5.

### Successful

| What it shows | Run |
|---|---|
| Full `ci` on `main`: lint, build, unit and integration tests (0 failed; counts per module in the `java` summary), coverage gates, SonarQube gate OK, system test on the compose stack, secret scan; artifacts `java-test-reports`, `java-coverage-html`, `web-coverage-html`, `playwright-report`, `api-docs-site` | [ci 420](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47734741738), 2026-12-07; also [ci 418](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47728993333) |
| Pull request: fast checks pass before the merge | [ci 417](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47726036761) (PR #263) |
| CD: five images built and pushed after the green `ci` | [deploy 75](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47731917224) (the Coolify step was still skipped: its secrets were set later that night) |
| CD end to end after a green `ci` on `main`: images pushed, deployment through the Coolify API, smoke check of the public URL passed | [deploy 77](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47778424212), 2026-12-07, commit `26f8d3b` |
| The same after the fix of the failed deployment: `ci` 437 green, then images, Coolify deployment `finished`, smoke check passed | [deploy 83](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47843776418), 2026-12-07, commit `0afce29` |
| Nightly: Trivy on the five images and PIT green | [ci 416](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47639759288), jobs `image-scan` and `mutation` |

### Failed (the pipeline stops what it should stop)

| What it shows | Run | What was done |
|---|---|---|
| A pull request stopped by a failing unit test (`ErrorCodeTest`) and by Spectral | [ci 381](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46465592118), 2026-11-30 | fixed in the pull request |
| `main` red although every test passed: SonarQube gate ERROR (4 bugs, 1 vulnerability; reliability and security rating C) | [ci 416](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47639759288), 2026-12-06 | PR #263; green in ci 418 |
| Dependency-Check cannot load the NVD data without a key | [ci 416](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47639759288), job `dependency-scan` | secret `NVD_API_KEY` set; the scan runs since ci 429 |
| Dependency-Check finds dependencies with known vulnerabilities at CVSS 7.0 or higher and fails the nightly run | [ci 429](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47814542451), job `dependency-scan`, 2026-12-07 | open: update or justify each finding |
| Nightly run red although the tests passed: the SonarQube server was not UP after 10 minutes | [ci 429](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47814542451), job `java` | the gate was OK in ci 430 on the next push; cause not recorded for this run |
| `main` red twice although the tests passed: the SonarQube container stopped about 2 minutes after its start (`no_shard_available_action_exception` from its Elasticsearch) and did not come up again | [ci 463](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/48028587439), [ci 466](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/48089043087), 2026-12-08, job `java` (the nightly ci 464 in between passed `java`) | cause: the disk of `qopt-ci-1` was 94 % full (unused Docker images 29 GB, volumes of old test databases 16.5 GB); Elasticsearch does not allocate shards above 90 %. Unused volumes and images were removed by hand on both runners (94 % → 34 %, 87 % → 37 %); the re-run of ci 466 was green and deployed `main`. Prevention: `scripts/ci/prune-runner-docker.sh` at the start of `java` and `system` |
| Component tests timed out (5 s limit) while the runner was busy; no test changed | [ci 427](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47792877546), job `web` | the next run, ci 430, is green; the cause (runner load) is open |
| Pipeline deployment ended with status `failed` in Coolify, so the run is red and the smoke check did not start | [deploy 80](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47827432319), 2026-12-07, commit `ab2415e` | cause: Coolify creates a directory for a newly added single-file bind mount and then cannot copy the file over it. Production was restored through the Coolify API (previous commit and image tag). Fix: the files are mounted as directories (PR #272); green in deploy 83 |
| Deployment blocked by red CI: `deploy` after a failed `ci` is skipped | [deploy 74](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47642454798) | by design |
| Pipeline deployment `finished`, but the smoke check of the public URL failed: `/api/v1/projects` answered 404 instead of 401 (Traefik had chosen a network it could not reach) | [deploy 76](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47737442251), 2026-12-07 | PR #265 (label `traefik.docker.network`); green in deploy 77 |
| GitHub Pages: build green, deploy 404 (Pages was never enabled) | [pages 43](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47526621294) | `pages.yml` removed on 2026-12-17; the demo is on Cloudflare Pages |

![Failed smoke check in deploy run 76](img/deploy-smoke-failed.png)

*Fig. 3. Deploy run 76: images pushed, deployment finished, smoke check failed, so the run is red.*

![Green deploy run 77](img/deploy-green.png)

*Fig. 4. Deploy run 77 after the fix: images, deployment and smoke check green.*

## 10. Criterion map

Row labels paraphrase the items of the criterion. "Run" names refer to section 9.

### Minimum

| Item | Where implemented | How to verify |
|---|---|---|
| Pipeline in a CI tool, started automatically | `.github/workflows/ci.yml` (PR, push to `main`, nightly, manual) | Actions tab; ci 420 |
| Pipeline diagram | section 3 | this page |
| Lint and format | `java`: Checkstyle, SpotBugs; `web`: Prettier, ESLint, TypeScript; `api-docs`: Redocly, Spectral | job logs of ci 420; ci 381 (Spectral error) |
| Build | Maven reactor in `java`; demo build in `web`; images in `system` and `deploy.yml` | ci 420, deploy 75 |
| Automated tests | unit and integration (`java`), component and e2e (`web`), system test (`system`), database checks | `java` summary of ci 420; failing test in ci 381 |
| Test and linter reports | job summaries; artifacts of section 5 | artifacts of ci 420 |
| Pipeline fails on a failed step | no `continue-on-error` on any gate (only the non-blocking `npm audit` of development tools keeps it, by design); required checks on `main` | ci 381, ci 416, deploy 76 are red |
| Artifacts kept | section 5 | artifacts list of ci 420; packages in `ghcr.io/akulebyakin/` |
| Deployment stage | `deploy.yml` after a green `ci`: GHCR push, Coolify deployment, smoke check | deploy 75, deploy 76, deploy 77 |
| Environments described | section 6 | this page |
| Secrets outside the code | section 7; gitleaks job | `deploy.yml` reads `secrets.*` and `vars.*`; `secret-scan` in ci 420 |

### Restrictions

| Restriction | How it is met | How to verify |
|---|---|---|
| No secrets in the repository | GitHub secrets and Coolify only; generated per-run passwords; gitleaks on the full history | `secret-scan` in ci 420; every `.gitleaks.toml` allowlist entry carries a reason |
| No deployment that bypasses the pipeline | `deploy.yml` runs only on `workflow_run` of `ci` with conclusion `success` on a push to `main`; `rollback.yml` deploys only images that `deploy.yml` pushed. **Exception, stated:** the first deployment of 2026-12-07 was started by hand through the Coolify API while the pipeline settings were being set up (deployment.md 11.8) | deploy 74 skipped after red ci 416 |
| Gates are not switched off to get green | the Sonar findings were fixed in code (PR #258, #263), no gate condition or threshold changed | `ci.yml`, `scripts/ci/sonar-gate.sh` |
| Reproducible images | pinned base images; immutable SHA tag; no `latest` | deploy 75 summary (digests) |

### Maximum, direction 2: containers

| Item | Where implemented | How to verify |
|---|---|---|
| Multi-stage images | `docker/java-service.Dockerfile`, `qopt-web/Dockerfile` | files; [`docs/containerization/`](../containerization/README.md) |
| Compose stacks | `docker-compose.yml` (dev, CI), `deploy/compose.prod.yml` (prod), `deploy/compose.observability*.yml` | job `system` of ci 420 starts the stack |
| System test on the built images | job `system`, `scripts/system/system-test.sh` | ci 420, job `system` |
| Registry publish | `deploy.yml` / `images` to GHCR | deploy 75 summary |

### Maximum, direction 4: quality gates

| Item | Where implemented | How to verify |
|---|---|---|
| SonarQube gate | `scripts/ci/sonar-gate.sh`, step in `java` on `main` | gate table in the `java` summary: OK in ci 420, ERROR in ci 416 |
| Coverage gates | JaCoCo per module (`pom.xml`), Vitest lines (`qopt-web/vite.config.ts`), Sonar overall coverage ≥ 80 % | coverage tables in the summaries of ci 420 |
| Required checks on `main` | branch protection: `attribution`, `changes`, `java`, `web`, `api-docs`; admins included. Planned by ADR 0048: `ci-ok` only, **not switched yet**; `attribution` is to be removed (ADR 0039 withdrawn) | API `branches/main/protection` |
| Required review | **not configured** (one owner; a review rule would block the owner's own pull requests) | section 11 |

Not claimed: blue-green or canary deployment, automatic rollback, infrastructure as code (the VM and Coolify are set
up by hand).

## 11. Known gaps

1. **Rollback never run.** `rollback.yml` exists and uses the same settings as `deploy.yml`, but has 0 runs.
2. **No review rule** on `main` (see the table above).
3. **Dependency-Check is red** on real findings (ci 429); they are not triaged yet.
4. **A deployment recreates every container** (about 3 minutes without service; every user is signed out, ADR 0022). Since 2026-12-08 a push that changes documentation alone is not deployed (ADR 0049). Its first run (48032087054) skipped a deployment of code by mistake; fixed the same day, and a skipped deployment of documentation is not yet seen in a pipeline run.
5. **A failed Coolify deployment is not rolled back automatically**: deploy 80 took the platform down for about 9 minutes until the previous commit was pinned by hand.
6. **Runner load**: component tests timed out once (ci 427) and the SonarQube server did not start once (ci 429).
   A full runner disk stopped SonarQube in ci 463 and ci 466; pruning now runs at 70 %, but no run has yet shown it
   (the disks were cleaned by hand first).
