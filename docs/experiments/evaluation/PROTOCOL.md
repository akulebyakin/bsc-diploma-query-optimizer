# Evaluation protocol for Experiments 1-3 (written before the runs)

Status: fixed on 2026-12-21 before any run of Experiments 1-3. Results go to `README.md` of this folder; changes to
this protocol after the first run are listed at the end with their reason.

## Applications
| App | Repository, pinned commit | Stack | Data (seeded) |
|---|---|---|---|
| PetClinic | spring-projects/spring-petclinic `500158f` | Boot 4.1.0, Hibernate 7.4, IDENTITY ids, `default_batch_fetch_size=16` | `bench/petclinic/scale-data.sql`: 100,010 owners, 299,899 pets, 901,592 visits |
| RealWorld | raeperd/realworld-springboot-java `bd89625` (MIT) | Boot 4.1.2, Gradle, Java 25, EAGER associations | `apps/realworld/scale-data.sql`: 20,000 users, 100,000 articles, comments, tags, favorites |
| JHipster | jhipster/jhipster-sample-app `cd6f935` (Apache-2.0) | Boot 4.2.0, generated code, Liquibase, sequence ids, JDBC batching on, L2 cache | `apps/jhipster/scale-data.sql`: 20,000 accounts, 500,000 operations |

The only changes to each application: the dependency `qopt-spring-boot4-starter`, the PostgreSQL driver and
datasource settings where the app has none, and the injected defects in `apps/<app>/inject/` (Java files of a
"reports" feature plus `inject-schema.sql`).

## Ground truth
`ground-truth/<app>.csv`, one row per defect, written before the runs:
- `injected`: 31 defects added on purpose (11 PetClinic, 10 RealWorld, 10 JHipster), one per row, each in its own
  endpoint (or in the schema for duplicate indexes).
- `natural`: defects of the unchanged application that were found by reading its code and schema before the run.
- `control`: 3 endpoints whose sequential scan is the right plan (the filter keeps almost every row). They are not
  defects; a problem reported there is a false positive, and an index suggested there should not be accepted.

The check ids (C01-C13) refer to `docs/checks/README.md`. C12 (leading-wildcard LIKE) and C13 (function on a column)
are not implemented as own checks; they are in the set on purpose, to measure what the existing full-scan check does
with them. `expected_types` lists the problem types that count as a hit.

## Experiment 1 (KPI1): detection
- Load: `scripts/load-<app>.sh`, the same seeded request mix for every run, all endpoints of the ground truth plus the
  app's ordinary pages.
- Platform: one project per app, analysis window 2 minutes, default thresholds (N+1 10, full scan 10,000 rows,
  chatty 20, large result 1,000). The analysis copy is a dump of the app database after the load.
- Matching: a defect is **detected** when an open problem has one of its `expected_types` and the same endpoint
  (duplicate index: the same table). Every reported problem is labelled by hand as `TP-defect` (matches a ground-truth
  row), `TP-other` (a real inefficiency of the same catalog definition that is not in the ground truth; the reason is
  written next to it) or `FP` (not an inefficiency, e.g. a control). Labels and reasons are in `results/`.
- Metrics: recall = detected defects / all defects (injected and natural), reported separately for the implemented
  checks (C01-C03, C05-C09) and for C12/C13; precision = (TP-defect + TP-other) / reported problems. C04
  `CHATTY_REQUEST` is a triage finding without a defect of its own; it is listed but left out of precision.
- B1 (manual top 10): the 10 statement fingerprints with the largest total time in the same window, read from the
  platform database. A defect counts as found by B1 when one of its statements is in the top 10 (a developer then
  still has to recognise the defect). Precision of B1 = top-10 fingerprints that belong to a defect / 10. B1 cannot
  find a duplicate index (no statement).

## Experiment 2 (KPI2): speedup of accepted recommendations
- Population: every suggestion (CREATE_INDEX, N_PLUS_ONE_FIX) of Experiment 1.
- Each is verified once with 20 measured runs per variant (ADR 0006), and once more with 40 runs after INCONCLUSIVE.
- P = suggestions with verdict IMPROVES. B2 = every suggestion as generated (static recommendation without the gate).
- Metric: speedup = 1 / ratio of geometric means; median and range per group.

## Experiment 3 (KPI3): harmful share
- Every suggestion is verified a second time, independently: a new verification (new container, new run order
  seed), 20 runs per variant.
- Harmful = 95% interval lower bound of after/before > 1.05 in the independent run; no effect = interval inside or
  across [0.95, 1.05].
- Harmful share and no-effect share for P (accepted in Experiment 2) and for B2 (all suggestions).

## Not covered
- B3 (LLM recommendations without verification): the worker has no LLM recommender and no provider key is available
  on the test machine. Not run; stated as a limitation.
- Usability (KPI4) is a separate study (`docs/ux/usability/`).

## Machine
Cloud container, 4 CPUs, 15 GiB RAM, Docker 29.9.3, JDK 25.0.5.1; the replay container is limited to 2 CPUs and
1 GB as on the production VM. Measurements run one at a time; no build runs during a verification.

## Changes after the first run
- 2026-12-21 05:27: the first attempt of Experiment 1 was discarded before any labelling: application processes of
  a smoke test were still listening on the ports, so RealWorld sent its statements with an invalid key (0 recorded)
  and the JHipster database had no data (its Liquibase start had been stopped too early). The scripts now refuse to
  start an app on a busy port and wait for the schema. No result of that attempt is used.
- The JHipster report repositories were moved to the package `repository` (the app enables JPA repositories only
  there); the code of the defects did not change.
- RealWorld's comment list is called with a token: the anonymous call fails with LazyInitializationException in the
  unchanged application.
- Analysis window 60 minutes instead of 2 (each project is new, so the window only has to cover the load).

## Second run, written before it started (2026-12-22)
Reason: the verdicts of the first run were hard to repeat, and 8 of 20 suggestions had no measurement.

| Changed | Decision |
|---|---|
| Verdict on a noisy baseline | ADR 0070; the bound 0.80 was chosen after seeing the first run |
| Collector, parent statement, parent key, aggregate child | ADR 0071 |

- Applications, data, load, ground truth, label rules, run counts and machine limits stay as above.
- Experiment 1 runs again only because the replay needs new traces. A problem with the same type, endpoint, table and
  statement keeps its label; a new one is labelled by the rules above.
- Experiments 2 and 3 run for **every** suggestion, also those measured before. No result of the first run is reused.
- New metric, **repeatability**: share of measured suggestions whose first verdict of Experiment 2 (20 runs) and
  verdict of Experiment 3 (20 runs) are equal. Reported for the rule of ADR 0070 and, on the same runs, for the rule of
  ADR 0006.
- All results are reported, also if they are worse than those of the first run. The first run stays in
  `results/exp1/<app>/2026-12-21*` and in the comparison table of the report.

## Third run, Experiment 1 only, written before it started (2026-12-25)
Reason: ADR 0074 made the mapping checks (C15, A01) and the index rule stricter, so precision and recall of the second
run describe an older platform.

- Platform: commit `0bf2607` (main). Applications, data, load, ground truth, thresholds, analysis window (60 minutes) and
  machine limits stay as in the second run.
- Labels: a problem with the same type, endpoint, table and statement as in the second run keeps its label; a new one is
  labelled by the rules above. Problems that are no longer reported are listed in the report with their old label.
- Hypothesis KPI1 is unchanged: recall >= 0.90, precision >= 0.80, F1 above B1. B1 is computed again from the new load.
- Experiments 2 and 3 are not repeated. The suggestions of this run are compared with the 21 of the second run; a
  suggestion that appears or disappears is reported, because their population depends on Experiment 1.
- One run per application. The result is reported as it comes out, also if it is worse. A run is discarded only if the
  setup failed (application not started, no statements recorded, analysis not finished), before any labelling, and the
  reason is written here.

## Fourth run, Experiment 1 only, written before it started (2026-12-26)
Reason: ADR 0085 changed the rules again (indexes from join conditions, only separate reads count for eager
associations, no plan estimate for a constant condition).

- Platform: commit `71a3067` (main, migration V39). Everything else as in the third run: applications, data, load, ground
  truth, thresholds, window, hypothesis, one run per application, and the rule for discarding a run.
- Labels are carried over from the third run by the same rule (same type, endpoint, table and statement; for a mapping
  finding the same association). A new problem is labelled by the rules above.
- For every difference to the third run the report names the rule that caused it.
- Experiments 2 and 3 are not repeated. New or missing suggestions are listed; a new one has no measurement.

## Fifth run, Experiment 1 only, written before it started (2026-12-28)
Reason: ADR 0098 added the check C21 (foreign key without an index); C19 and C20 (ADR 0087) are also new since the fourth
run.

- Platform: commit `5342b79` (main). Everything else as in the fourth run, including the rules for carrying over labels,
  for discarding a run and for naming the cause of every difference.
- Ground truth and `expected_types` do not change: a finding of C21 cannot make a defect count as detected.
- Labels of C21: true if a statement of the load really looks up rows by the key, or deletes parent rows, and the table
  has at least 10,000 rows (the full-scan threshold); `TP-defect` if the missing index is the one of a ground-truth
  defect, else `TP-other`. Otherwise `FP`.
- A C21 finding and a full scan with the same missing index are two reported problems and count as two, like one root
  cause in two endpoints before. Because this can raise precision without finding more, precision is also reported
  without C21.
- Experiments 2 and 3 are not repeated. New or missing suggestions are listed; a new one has no measurement.

**Outcome of the fifth run.** It is valid (the setup did not fail) and is reported, but two faults of the platform at this
commit distort it: C21 was not connected to a copy restored from a snapshot, and an application without a name lost all
mapping checks because its mapping report and its statements carried different default names.

## Sixth run, Experiment 1 only, written before it started (2026-12-28)
Reason: the two faults above. The run was decided after the figures of the fifth run were known (precision 0.886, F1
0.939, 44 of 44 defects).

- Platform: the commit in main that fixes both faults; it is named in the report. Everything else as in the fifth run,
  including the labels of C21. A returning mapping finding gets its label of the fourth run.
- The report shows both runs. The sixth one describes the platform, also if its figures are lower.
- Expected from calling the check directly on the RealWorld dump: three findings of C21 (`article_favorites.user_id`,
  `articles_tags.tag_id`, `comments.article_id`), and the five mapping findings return.
