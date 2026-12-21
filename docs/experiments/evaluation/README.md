# Experiments 1-3: detection, speedup and harmful share on three applications

Protocol (fixed before the runs, commit `62a34d6`): [PROTOCOL.md](PROTOCOL.md). Generated tables:
[results/summary.md](results/summary.md). Figures: `results/figures/`. Level: **Thesis** (research question,
CONTEXT.md).

## Setup
- **Applications.** Spring PetClinic `500158f`, RealWorld (raeperd/realworld-springboot-java `bd89625`, MIT) and the
  JHipster sample application (jhipster/jhipster-sample-app `cd6f935`, Apache-2.0), all on Spring Boot 4 with
  Hibernate 7 and PostgreSQL 18.0. RealWorld and JHipster were chosen from 13 checked candidates (section "Candidate
  applications") as the only ones that run on Boot 3/4 + Hibernate + PostgreSQL without private dependencies and
  have a different domain from PetClinic. JHipster is generated code that already uses fetch joins, entity graphs
  and JDBC batching; it serves as the "well-written application" for false positives.
- **Data.** Seeded generators: PetClinic 100,010 owners / 299,899 pets / 901,592 visits; RealWorld 20,000 users /
  100,000 articles / ~300,000 comments, tags and favorites; JHipster 20,000 accounts / 500,000 operations.
- **Defects.** 31 injected (a "reports" feature per app, `apps/<app>/inject/`, one defect per endpoint) and 13
  natural defects found by reading the unchanged code before the run; 3 control endpoints where a sequential scan
  is correct. Ground truth: `ground-truth/<app>.csv`.
- **Platform.** `main` at `5f6f267` (all checks of batch 1, ADR 0050), services as jars on the host against the
  `docker-compose.yml` infrastructure, default thresholds, analysis window 60 minutes (each project is new).
- **Machine.** Cloud container, 4 CPUs, 15 GiB, Docker 29.9.3, JDK 25.0.5.1; replay container 2 CPUs / 1 GB.
- **Run.** `scripts/app.sh <app> prepare|db`, `scripts/exp1.sh <app>`, `scripts/verify.sh <results dir>`,
  `python3 -I scripts/analyse.py` (section "Reproduce").

## Experiment 1: detection (KPI1)
- **Research question.** Does runtime detection with code attribution find inefficient database access more
  completely than a developer who looks at the 10 slowest statements (B1)?
- **Hypothesis (KPI1).** Recall >= 0.90, precision >= 0.80, F1 above B1.

### Results
| App | Defects (injected + natural) | Platform found | B1 found | Reported problems (without C04) | FP | B1 top 10 that are defects |
|---|---|---|---|---|---|---|
| PetClinic | 13 (11 + 2) | 13 | 9 | 18 | 1 | 9/10 |
| RealWorld | 19 (10 + 9) | 19 | 10 | 31 | 2 | 10/10 |
| JHipster | 12 (10 + 2) | 12 | 8 | 22 | 6 | 8/10 |
| **All** | **44 (31 + 13)** | **44** | **27** | **71** | **9** | **27/30** |

| Approach | Recall | Precision | F1 |
|---|---|---|---|
| Platform | 1.000 (44/44) | 0.873 (62/71) | 0.932 |
| B1, manual top 10 by total time | 0.614 (27/44) | 0.900 (27/30) | 0.730 |

![Recall per application](results/figures/exp1-recall.png)
![Recall per defect class](results/figures/exp1-recall-by-check.png)

- B1 finds the expensive reads (C08 unbounded results, C12 leading-wildcard search: 4/4 and 3/3) and none of the
  defects whose single statements are cheap: repeated queries (C03, 0/3), sequence per row (C06, 0/3), duplicate
  indexes (C09, 0/3, no statement at all) and most one-by-one writes (C05, 1/3).
- Of the 62 true findings, 10 are real inefficiencies that were not in the ground truth: the same root cause in a
  second endpoint (slug lookup, user name lookup), the count query of the tag listing, a full scan of
  `article_favorites` by user in the feed, and inserts without JDBC batching next to the sequence defects.
- The 9 false positives: the 3 controls (a sequential scan that is the right plan is still reported as a full
  scan); 5 full scans of the paged list queries of RealWorld and JHipster, where the generic plan scans the table
  but the page is read up to its limit (4 of them in JHipster's generated `GET /api/operations`); 1 unbounded
  result where the generic plan of `lower(description) = ?` estimates 2,500 rows and the real filter returns one.
- Per application, precision is 0.944 (PetClinic), 0.935 (RealWorld) and 0.727 (JHipster): the well-written
  generated application produces most false positives, all from plan-based checks on paged queries.
- C12 and C13 have no own check; the full-scan check reported all 6 such defects and correctly proposed no index for
  them ("no equality, range or prefix LIKE predicate in the filter").
- C04 (chatty request) fired 11 times, always on an endpoint of an N+1, sequence or write defect; as a triage
  finding it is not counted.

### Interpretation
KPI1 is met on this set: recall 1.0 >= 0.90, precision 0.873 >= 0.80, F1 0.932 above B1's 0.730. The advantage over
B1 comes from defects whose cost is spread over many cheap statements or lies in the schema. The result must be
read with the limitations below; the strongest is that the defects were written by the author of the checks.

### Limitations
- **Construct validity.** All 31 injected defects belong to classes the platform has a rule for (or, for C12/C13,
  a rule that fires on them). Recall 1.0 therefore says that each rule works on a realistic instance in an
  unfamiliar code base, not that the platform finds inefficiencies in general. Classes without a rule (C14 cartesian
  fetch, C15 in-memory pagination, C16-C18) were not injected. The natural defects were also found by a person who
  knows the checks. A defect set written by someone else would be a stronger test.
- **Known misses outside this set.** An N+1 with fewer than 10 repeats per request is not reported by C01 (the
  PetClinic `pets` N+1 of 5 repeats, `bench/petclinic/README.md`); with PetClinic's shipped batch size of 16 it does
  not occur in this run.
- **B1 is generous.** A defect counts as found when one of its statements is in the top 10; a developer still has
  to recognise the defect. The load hits every defect endpoint, which also helps B1.
- **One run per application.** Detection is deterministic for the trace checks; the plan checks depend on the
  analysis copy and its statistics. A repeated run was not made.
- **Hand labels.** Each reported problem was labelled by one person (the author's agent); the reasons are in
  `results/exp1/<app>/<run>/labels.tsv`.

## Experiments 2 and 3: speedup and harmful share (KPI2, KPI3)
- **Research question.** Do the suggestions the verification gate accepts make the replayed workload faster, and
  does the gate keep harmful suggestions out?
- **Hypothesis.** KPI2: median speedup of accepted suggestions >= 2x. KPI3: harmful share <= 5% (harmful = lower
  95% bound of after/before above 1.05 in the independent replay).
- **Setup.** All 20 suggestions of Experiment 1 (14 indexes, 6 `@BatchSize`). Exp. 2: replay on the snapshot copy,
  20 runs per variant (40 more after INCONCLUSIVE). Exp. 3: a second, independent replay with 20 runs. P = accepted
  by the gate (IMPROVES); B2 = every suggestion without the gate. Full table: `results/summary.md`.

### Results
| Group | Suggestions | Measured | Median speedup | Range | Exp. 3: faster | no clear effect | harmful | no measurement |
|---|---|---|---|---|---|---|---|---|
| P: accepted by the gate | 9 | 9 | **56.15x** | 7.99x-204.46x | 9 | 0 | **0** | 0 |
| B2: every suggestion | 20 | 12 | 24.50x | 0.70x-204.46x | 9 | 1 | **2** | 8 |

Exp. 2 verdicts: IMPROVES 9, DEGRADES 2, INCONCLUSIVE 1, FAILED 1, REFUSED 7.

![Ratio after/before per suggestion](results/figures/exp2-3-ratios.png)
![Independent replay outcome](results/figures/exp3-outcomes.png)

| Case | Suggestion | Result |
|---|---|---|
| Harmful, blocked | PetClinic #9 index `visits(visit_date)` | ratio 1.435, again 1.405 in Exp. 3 |
| Harmful, blocked | JHipster #29 index `operation(date)` | ratio 1.400, again 1.368 in Exp. 3 |
| No clear effect | RealWorld #19 index `comments(created_at)` | ratio 1.097, CV 11.3% |
| Failed | PetClinic #7 `@BatchSize` on a `count(*)` child | batched variant reads other rows |
| Refused (7) | 5 `@BatchSize`, 2 indexes in RealWorld/JHipster | a `LIMIT`/`FETCH` literal masked by the collector cannot be restored |

### Interpretation
- KPI2 met: median 56.15x >= 2x; every accepted suggestion was faster again in the independent replay (9/9).
- KPI3 met for P: 0/9 harmful. Without the gate (B2) 2/20 = 10% would be harmful, above the 5% limit: both are
  indexes for wide date-range queries, where an index scan reads more pages than the sequential scan.

### Limitations
- 8 of 20 suggestions could not be measured (7 refused, 1 failed); the gate is silent on them, so the platform
  cannot claim a benefit there. The refusal comes from literal masking in the collector, the failure shows that
  the `@BatchSize` advice is wrong for aggregate child queries (`count(*)` per parent).
- Many Exp. 3 verdicts are INCONCLUSIVE only because the baseline CV is just above 10% (ADR 0006) while their
  intervals lie far below 1; the class "faster" uses the interval.
- Replay measures database time on a copy, not end-to-end latency under concurrent load. B3 (LLM suggestions) was
  not part of this run.

## Candidate applications
Checked on 2026-12-21 through the GitHub API and the build files of each default branch.

| Repository | Decision | Reason |
|---|---|---|
| raeperd/realworld-springboot-java | **used** | Boot 4.1.2, JPA, EAGER associations, different domain; needs the PostgreSQL driver |
| jhipster/jhipster-sample-app | **used** | Boot 4.2.0, generated code with fetch joins and batching, Liquibase, JWT |
| spring-petclinic/spring-petclinic-rest | fallback | Boot 4.2.0, PostgreSQL profile, but the same domain as PetClinic |
| 1chz/realworld-java21-springboot3 | not used | Boot 3.3.0, last commit 2025-09; ships p6spy, which also wraps the DataSource |
| sivaprasadreddy/spring-modular-monolith | not used | needs RabbitMQ; 4 entities |
| apache/fineract | not used | EclipseLink instead of Hibernate, 262 entities |
| alexey-lapin/realworld-backend-spring | not used | Spring Data JDBC, no Hibernate |
| shopizer-ecommerce/shopizer | not used | Boot 2.5, Java 11 |
| gothinkster/spring-boot-realworld-example-app | not used | MyBatis, Boot 2.6 |
| elunez/eladmin | not used | Boot 2.7, Java 8, MySQL |
| Sunagatov/Iced-Latte | not used | licence forbids educational use and public presentation |
| thingsboard/thingsboard | not used | licence not stated by the API, far too large |
| spring-petclinic/spring-petclinic-microservices | not used | distributed; cross-service traces are out of scope |

## Reproduce
From the repository root with Docker and JDK 25, after `docs/experiments/loop-closing/scripts/platform.sh up` and
`loop.sh setup` (the worker started with `QOPT_ANALYSIS_WINDOW=60m`). Sources and logs go to `private/evaluation/`.

```bash
for a in petclinic realworld jhipster; do docs/experiments/evaluation/scripts/app.sh $a prepare; done
```

```bash
for a in petclinic realworld jhipster; do docs/experiments/evaluation/scripts/app.sh $a db; done
```

```bash
for a in petclinic realworld jhipster; do EVAL_WINDOW='60 minutes' docs/experiments/evaluation/scripts/exp1.sh $a; done
```

```bash
for d in docs/experiments/evaluation/results/exp1/*/*/; do docs/experiments/evaluation/scripts/verify.sh "$d"; done
```

```bash
python3 -I docs/experiments/evaluation/scripts/analyse.py
```

The labels (`labels.tsv`, `b1-labels.tsv`) are written by hand after `exp1.sh`; `analyse.py` needs them.
