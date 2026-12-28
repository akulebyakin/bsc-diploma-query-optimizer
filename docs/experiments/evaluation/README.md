# Experiments 1-3: detection, speedup and harmful share on three applications

Protocol (fixed before the runs: first run in commit `62a34d6`, second in `e6704e9`, third and fourth as a commit of their own): [PROTOCOL.md](PROTOCOL.md).
Experiment 1 shows the **sixth run** (2026-12-28), Experiments 2 and 3 the **second run** (2026-12-22); the section
"Runs compared" has all of them. Generated tables:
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
- **Platform.** Experiment 1: commit `b0150f6` (detection rules of ADR 0085, C21 of ADR 0098). Experiments 2-3:
  commit `e6704e9` (verdict rule of ADR 0070, replay of ADR 0071). Services as jars on the host against the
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
| PetClinic | 13 (11 + 2) | 13 | 9 | 21 | 3 | 9/10 |
| RealWorld | 19 (10 + 9) | 19 | 10 | 36 | 2 | 10/10 |
| JHipster | 12 (10 + 2) | 12 | 8 | 21 | 5 | 8/10 |
| **All** | **44 (31 + 13)** | **44** | **27** | **78** | **10** | **27/30** |

| Approach | Recall | Precision | F1 |
|---|---|---|---|
| Platform | 1.000 (44/44) | 0.872 (68/78) | 0.932 |
| Platform without the foreign key check C21 (ADR 0098) | 1.000 (44/44) | 0.867 (65/75) | 0.929 |
| Platform without the mapping checks (ADR 0064) | 1.000 (44/44) | 0.890 (65/73) | 0.942 |
| B1, manual top 10 by total time | 0.614 (27/44) | 0.900 (27/30) | 0.730 |

![Recall per application](results/figures/exp1-recall.png)
![Recall per defect class](results/figures/exp1-recall-by-check.png)

- B1 finds the expensive reads (C08 unbounded results 4/4, C07 page counts 5/6) and none of the
  repeated queries (C03, 0/3), sequences per row (C06, 0/3) and duplicate indexes (C09, 0/3, no statement at all).
- Of the 68 true findings, 14 are real inefficiencies that were not in the ground truth: the same root cause in a
  second endpoint (slug lookup, user name lookup), the count query of the tag listing, a full scan of
  `article_favorites` by user in the feed (also its foreign key without an index), inserts without JDBC batching next to the sequence defects,
  and 3 EAGER associations that load data nobody reads or cause a known N+1.
- The 10 false positives: 2 of the 5 findings of the mapping checks (EAGER associations whose data the pages show); the 3
  controls (a sequential scan that is the right plan is still reported as a full scan); 5 full scans of the paged list
  queries of RealWorld and JHipster, where the generic plan scans the table but the page is read up to its limit (4 of
  them in JHipster's generated `GET /api/operations`).
- Per application, precision is 0.857 (PetClinic), 0.944 (RealWorld) and 0.762 (JHipster): the well-written
  generated application produces most false positives, mainly from plan-based checks on paged queries.
- C12 and C13 have no own check; the full-scan check reported all 6 such defects and correctly proposed no index for
  them ("no equality, range or prefix LIKE predicate in the filter").
- C21 reported 3 foreign keys, all in RealWorld and all true. The full-scan check already names the same three indexes, so
  C21 raises precision here without finding anything new.
- C04 (chatty request) fired 11 times, always on an endpoint of an N+1, sequence or write defect; as a triage
  finding it is not counted.

### Interpretation
KPI1 is met on this set: recall 1.0 >= 0.90, precision 0.872 >= 0.80, F1 0.932 above B1's 0.730. Precision
is below B1's 0.900, and the mapping checks lower it: they are right in 3 of 5 findings. The advantage over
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
- **Six runs, same applications.** The rules were changed between the runs, so a later run is not a test on unseen
  applications. The higher precision shows that three known false reports are gone and three known indexes are reported
  twice, not how the Platform does on a new application. All differences are listed in "Runs compared".
- **Hand labels.** Each reported problem was labelled by one person (the author's agent); the reasons are in
  `results/exp1/<app>/<run>/labels.tsv`.

## Experiments 2 and 3: speedup and harmful share (KPI2, KPI3)
- **Research question.** Do the suggestions the verification gate accepts make the replayed workload faster, and
  does the gate keep harmful suggestions out?
- **Hypothesis.** KPI2: median speedup of accepted suggestions >= 2x. KPI3: harmful share <= 5% (harmful = lower
  95% bound of after/before above 1.05 in the independent replay).
- **Setup.** All 21 suggestions of Experiment 1 (13 indexes, 7 N+1 fixes, 1 batch write). Exp. 2: replay on the
  snapshot copy, 20 runs per variant (40 more after INCONCLUSIVE). Exp. 3: a second, independent replay with 20 runs.
  P = accepted by the gate (IMPROVES); B2 = every suggestion without the gate. Full table: `results/summary.md`.

### Results
| Group | Suggestions | Measured | Median speedup | Range | Exp. 3: faster | no clear effect | harmful | no measurement |
|---|---|---|---|---|---|---|---|---|
| P: accepted by the gate | 15 | 15 | **12.56x** | 1.64x-192.96x | 15 | 0 | **0** | 0 |
| B2: every suggestion | 21 | 20 | 8.46x | 0.79x-192.96x | 15 | 2 | **3** | 1 |

Exp. 2 verdicts: IMPROVES 15, DEGRADES 3, NEUTRAL 1, INCONCLUSIVE 1, REFUSED 1.

| Repeatability: first verdict of Exp. 2 = verdict of Exp. 3 | Same verdict | IMPROVES stays IMPROVES |
|---|---|---|
| Rule of ADR 0070 | **19/20** | 15/15 |
| Rule of ADR 0006, same runs | 13/20 | 8/9 |

![Ratio after/before per suggestion](results/figures/exp2-3-ratios.png)
![Independent replay outcome](results/figures/exp3-outcomes.png)

| Case | Suggestion | Result |
|---|---|---|
| Harmful, blocked | PetClinic #4 index `visits(visit_date)` | ratio 1.271, again 1.316 in Exp. 3 |
| Harmful, blocked | JHipster #26 index `operation(date)` | ratio 1.231, again 1.340 in Exp. 3 |
| Harmful in the replay, blocked | JHipster #23 `@BatchSize` on `bank_account` | ratio 1.181 and 1.145; replay artefact, see Limitations |
| Slower in the replay, blocked | PetClinic #1 `@BatchSize` on `pets` | ratio 1.120 twice; the same artefact |
| No effect | RealWorld #15 index `comments(created_at)` | ratio 1.003, NEUTRAL |
| Refused | JHipster #24 `BATCH_WRITE` | the replayed rows repeat existing primary keys (risk named in ADR 0066) |

### Interpretation
- KPI2 met: median 12.56x >= 2x; every accepted suggestion was faster again in the independent replay (15/15).
- KPI3 met for P: 0/15 harmful. Without the gate (B2) 3/21 = 14% would be harmful, above the 5% limit; without the
  replay artefact 2/21 = 10%. The two real cases are indexes for wide date-range queries, where an index scan reads
  more pages than the sequential scan.
- The gate now decides 5 of 7 N+1 fixes as IMPROVES (first run: 1 of 6, and that one was invalid).

### Limitations
- **The replay sends each child id once**, as Hibernate does for entities. Two endpoints read a column with their own
  query per row and so repeat equal ids. In both, the import of the load gives the 20 newest rows one parent, so the
  replay has one lookup before and one after and cannot show the benefit. The gate errs on the safe side here.
- **The bound 0.80 of ADR 0070 was chosen after the first run.** The second run is new data on the same three
  applications; other applications could give other repeatability.
- **One machine.** Exp. 3 repeats the replay on the same machine and snapshot.
- Replay measures database time on a copy, not end-to-end latency under concurrent load. B3 (LLM suggestions) was
  not part of this run.

## Verdicts under the rule of ADR 0074
The verdict rule changed on 2026-12-25, after these runs. The saved verdicts stay; the table applies both rules to the
same intervals.

| | Rule of ADR 0070 (saved) | Rule of ADR 0074 |
|---|---|---|
| Exp. 2 | IMPROVES 15, DEGRADES 3, NEUTRAL 1, INCONCLUSIVE 1 | the same counts |
| Exp. 3 | IMPROVES 15, DEGRADES 1, INCONCLUSIVE 4 | IMPROVES 15, DEGRADES 3, INCONCLUSIVE 2 |
| First verdict of Exp. 2 = Exp. 3 | 19/20 | 20/20 |
| PetClinic #1 | DEGRADES, then INCONCLUSIVE | INCONCLUSIVE twice |
| JHipster #23 | INCONCLUSIVE twice | DEGRADES twice |
| JHipster #26 | DEGRADES, then INCONCLUSIVE | DEGRADES twice |

Accepted suggestions, the median speedup and the harmful share do not change. The third and fourth runs of Experiment 1
proposed the same 21 changes. The sixth proposes 25: the same 21 and 4 `BATCH_WRITE` (2 in PetClinic, 2 in RealWorld),
which now stay next to a cause named by the mapping. These 4 are not measured, so Experiments 2 and 3 cover 21 of the 25.

## Runs compared
| | First run, 2026-12-21 | Second, 2026-12-22 | Third, 2026-12-25 | Fourth, 2026-12-26 | Fifth, 2026-12-28 (faulty build) | Sixth, 2026-12-28 |
|---|---|---|---|---|---|---|
| Precision | 0.873 (62/71) | 0.825 (66/80) | 0.833 (65/78) | 0.867 (65/75) | 0.886 (62/70) | 0.872 (68/78) |
| Recall / F1 | 1.000 / 0.932 | 1.000 / 0.904 | 1.000 / 0.909 | 1.000 / 0.929 | 1.000 / 0.939 | 1.000 / 0.932 |
| Mapping checks: right / reported | - | 4/9 | 3/7 | 3/5 | 0/0 | 3/5 |
| Suggestions measured | 12/20 | 20/21 | not repeated | not repeated | not repeated | not repeated |
| Accepted (IMPROVES) | 9 | 15 | | | | |
| Median speedup of accepted | 56.15x | 12.56x | | | | |
| Harmful: P / B2 | 0/9 / 2/20 | 0/15 / 3/21 | | | | |

- **Sixth run** (`b0150f6`): the findings of the fourth run and 3 of C21. No false positive is new or gone.
- **Fifth run** (`5342b79`): its higher precision is an artefact of two faults, both found by this run and fixed before the
  sixth. C21 did not work on a copy restored from a snapshot (DEF-65), and an application without a name lost its 5
  mapping findings, 3 of them true (DEF-66).
- **Fourth run:** three false positives are gone, nothing new is reported, no true finding is lost.

  | Gone | Rule |
  |---|---|
  | PetClinic `Pet.type`, RealWorld `Comment.author` (EAGER) | a join no longer counts, only a separate read (ADR 0085) |
  | JHipster unbounded result of `lower(description) = ?` | counted rows (1) replace the estimate of the plan (ADR 0086) |

  Indexes from join conditions and the constant-condition rule (ADR 0085) changed nothing here.
- **Third run:** two false positives are gone (RealWorld `Comment.article`; JHipster "in-memory pagination"). Nothing new
  is reported.
- **Correction to the second run:** RealWorld `Comment.author` was labelled a true finding because it "loads each author
  with a statement of its own". The third run shows the statement: a join, and the page displays the author. It is a
  false positive. With this label the second run has precision 0.813 (65/80) and F1 0.897.

- **The median is lower** because N+1 fixes (4x-9x) are now measured; the first run accepted almost only indexes.
- **Causes of the 8 missing results:** 5 masked `LIMIT`/`FETCH` literals, 2 wrong parent statements, 1 `@BatchSize`
  on a `count(*)` child. All 8 are fixed by ADR 0071.
- **Correction to the first run:** its accepted PetClinic `@BatchSize` fix (8x) used visit ids as pet ids and is not
  valid. Without it the first run accepted 8 suggestions.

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
