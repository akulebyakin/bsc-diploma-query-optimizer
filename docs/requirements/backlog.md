# Backlog: 7 epics, 24 user stories

M = Must, S = Should, C = Could, W = Won't (this release). Source: Appendix A of the BA document. Changes against the BA text are in [Changes](#changes).

| Epic | Name | Problems / goals / KPIs | Stories |
|---|---|---|---|
| E1 | Connect and collect | PR1, PR2; BG1; KPI1, KPI4 | US1.1 M, US1.2 M, US1.3 S, US1.4 M |
| E2 | Detect inefficient queries | PR2; BG2; KPI1 | US2.1 M, US2.2 M, US2.3 S, US2.4 S |
| E3 | Recommend optimizations | PR3; BG3; KPI2, KPI3 | US3.1 M, US3.2 M, US3.3 S, US3.4 S |
| E4 | Verify by replay | PR3, PR4; BG3, BG4; KPI2, KPI3 | US4.1 M, US4.2 M, US4.3 S, US4.4 S |
| E5 | Explore and report | PR1, PR4; BG1, BG4; KPI4 | US5.1 M, US5.2 M, US5.3 S, US5.4 C, US5.5 C |
| E6 | Live metrics | PR1; BG1; KPI4 | US6.1 S |
| E7 | Administration | NFR4, NFR5 | US7.1 M, US7.2 S |

## E1 Connect and collect
**US1.1 (Must, KPI4).** As a backend developer, I want to connect a Spring Boot application to the platform by adding a dependency and configuration properties without changing its source code, so that executed SQL starts to be collected.
- Given a Spring Boot 3 application with Hibernate and PostgreSQL, when I add the `qopt-starter` dependency and set `qopt.enabled`, `qopt.token`, `qopt.collector-url` and `qopt.app-packages`, then within 60 seconds of start-up the platform shows the first collected statements for this project, the application source code is unchanged and its behavior is unchanged.

**US1.2 (Must, KPI4, KPI1).** As a backend developer, I want every collected SQL statement linked to the Java class, method and HTTP endpoint that triggered it, so that I can find the code to change without searching manually.
- Given statements collected from the endpoint GET /orders, when I open a statement in the list, then I see the endpoint, the class and method name and the line of the first application frame in the call stack, and for 95% of statements in the test application this location is correct.

**US1.3 (Should).** As a DevOps engineer, I want to configure the sampling rate and a duration threshold of the agent, so that its overhead in production stays within the agreed limit.
- With sampling enabled, the overhead measured as in NFR1 stays within the limit of NFR1.

**US1.4 (Must, NFR4).** As a tech lead, I want bind parameter values to be masked in the agent before data leave the application, so that personal data do not enter the platform.
- Given the default configuration, when a statement with a bind parameter such as an e-mail address is executed, then the stored statement contains a placeholder instead of the value, and a scan of the metadata database finds no raw parameter values.

## E2 Detect inefficient queries
**US2.1 (Must, KPI1).** As a backend developer, I want the platform to detect N+1 patterns within a single request, so that I see which lazy association or loop causes repeated statements.
- Given a request in which one statement is followed by at least 10 statements of the same normalized form that differ only in parameter values, when the request is analyzed, then an N+1 problem is created with the repeated statement, the repeat count and the code location. The threshold of 10 is configurable.

**US2.2 (Must, KPI1).** As a backend developer, I want statements that read a large table by sequential scan to be detected using execution plans, so that I can see which queries do not use an index.
- Given a registered database snapshot of the project and a statement whose execution plan on an isolated copy restored from that snapshot contains a sequential scan on a table larger than a configured row threshold, when it is analyzed, then it is flagged as a full table scan with the table name and the estimated number of rows. The platform never connects to the target database; without a registered snapshot this analysis is not run.

**US2.3 (Should, KPI1).** As a DBA, I want missing index candidates for flagged statements, ranked by frequency and total time, so that I focus on the candidates with the highest impact.
- The candidate list is sorted by the share of total time in descending order and shows the columns proposed.

**US2.4 (Should, KPI1).** As a tech lead, I want problems ranked by their measured share of total database time per endpoint, so that the team fixes the most expensive ones first.
- Problems of an endpoint are sorted by share of total time in descending order, and the shares of one endpoint do not exceed 100%.

## E3 Recommend optimizations
**US3.1 (Must, KPI2, KPI3).** As a backend developer, I want an index recommendation (a CREATE INDEX statement) for a flagged query, so that I have a concrete candidate to verify.
- Given a statement flagged as full table scan with an equality or range predicate on a column of an unindexed table, when I request recommendations, then the platform proposes a CREATE INDEX statement on that column set and marks its status as "unverified".

**US3.2 (Must, KPI2, KPI3).** As a backend developer, I want a recommendation for fixing an N+1 problem (fetch join, entity graph or batch fetching) with the code location, so that I know which mapping or query to change.
- Given an N+1 problem, when I request recommendations, then the platform proposes at least one ORM-level change, names the entity association or repository method concerned and marks its status as "unverified".

**US3.3 (Should, KPI2, KPI3).** As a backend developer, I want a query rewrite suggestion for an inefficient statement, so that I can compare it with the original.
- The suggested statement is valid for PostgreSQL and is marked "unverified".

**US3.4 (Should, KPI3).** As a backend developer, I want an LLM assistant to explain why a statement is inefficient and propose a rewritten statement based on the SQL, its plan, the schema and the code location, so that I understand the cause.
- The explanation and the proposal are labeled "generated, unverified"; a proposal can become a recommendation only through verification (US4.1, US4.3); the module is off by default and sends no data values.

## E4 Verify by replay
**US4.1 (Must, KPI2, KPI3).** As a backend developer, I want a recommendation to be tested by replaying the captured workload on an isolated copy of the database, so that I see its real effect.
- Given a recommendation with status "unverified" and an available database snapshot, when I start verification, then the platform starts a new isolated database container from the snapshot, replays the workload before and after applying the change, and stores the measured durations. The target database is not modified.

**US4.2 (Must, KPI2, KPI3).** As a tech lead, I want a verdict based on repeated runs and a confidence interval, so that I can trust the result.
- Given at least 10 replay runs per variant, when verification finishes, then the verdict is "improves", "neutral", "degrades" or "inconclusive", computed from the 95% confidence interval of the ratio of geometric mean run times (after divided by before; Welch interval on log times), by ADR 0074: "improves" if the interval lies entirely below 0.95; "degrades" if it lies entirely above 1.05; "neutral" if it lies entirely within [0.95, 1.05]; otherwise "inconclusive". With n = 10, "neutral" needs a baseline CV of about 5% or less; "inconclusive" is the expected outcome for noisier baselines (ADR 0006).

**US4.3 (Should, KPI3).** As a backend developer, I want a rewritten query to be checked for the same result as the original, so that a faster query does not change behavior.
- A rewrite whose result set differs from the original for any replayed parameter set is rejected with the reason.

**US4.4 (Should, KPI3).** As a DBA, I want the effect of a new index on INSERT, UPDATE and DELETE statements of the workload reported, so that I can judge the write overhead.
- The result shows the median duration of write statements before and after and the change in index size.

## E5 Explore and report
**US5.1 (Must, KPI4).** As a backend developer, I want a list of detected problems per endpoint with the code location, filterable by type and status, so that I can start the investigation.
- Given collected data for a project, when I open the problem list and filter by the endpoint GET /orders, then only the problems of this endpoint are shown, each with type, number of calls, share of total time and code location.
- Given an open problem, when a tech lead marks it as "Won't fix" with a reason, then it is no longer counted as open and later analyses keep the mark, until it is taken back (added 2026-12-28, ADR 0099).

**US5.2 (Must, KPI2, KPI3).** As a tech lead, I want a before and after comparison for each verified recommendation, so that I can decide with evidence whether to apply it.
- Given a completed verification, when I open the recommendation, then I see the median and p95 durations before and after, the speedup, the 95% confidence interval, the number of runs and the verdict.

**US5.3 (Should).** As a DBA, I want to see the execution plan before and after a change as a tree with costs and times, so that I can understand why the effect occurred.
- Both plans are shown side by side; nodes show estimated cost and measured time.

**US5.4 (Could).** As a tech lead, I want to export a report of problems, recommendations and evidence, so that I can share it with the team.
- The report contains the problems, the recommendations and the verification evidence of the selected project and period.

**US5.5 (Could, changed 2026-12-26: ADR 0091, ADR 0092).** As a developer, I want accepted fixes prepared as a change of the code, so that the team saves manual work.
- Given accepted fixes, when I open the fix plan, then I get them as one text for a coding agent or as a pull request.
- Given new requests after the change, then the plan shows the queries per request before and after.
- Nothing is merged or applied to a database without a person.

## E6 Live metrics
**US6.1 (Should, KPI4).** As a DevOps engineer, I want live metrics per endpoint (statement count, execution time, p95), so that I notice regressions soon after a release.
- Given running traffic, when I open the live view, then metrics refresh at least every 5 seconds and lag behind execution by less than 10 seconds.

## E7 Administration
**US7.1 (Must, NFR5).** As a DevOps engineer, I want to register a project and obtain an agent token, so that the agent sends data to the right project.
- Given an authenticated user, when I register a project, then the platform issues a token; data sent with an invalid token are rejected with HTTP 401 and are not stored.

**US7.2 (Should, NFR5).** As an administrator, I want roles (developer, tech lead, DBA, administrator), so that only permitted users can start verification or change settings.
- A user without the required role receives HTTP 403 and the action is not executed.

## Traceability
| Problem | Goal | KPI | Epic | Stories |
|---|---|---|---|---|
| PR1 | BG1 | KPI4 | E1, E5, E6 | US1.1, US1.2, US5.1, US6.1 |
| PR2 | BG2 | KPI1 | E1, E2 | US1.2, US2.1-US2.4 |
| PR3 | BG3 | KPI2, KPI3 | E3, E4 | US3.1-US3.4, US4.1-US4.3 |
| PR4 | BG4 | KPI2, KPI3 | E4, E5 | US4.1, US4.2, US4.4, US5.2, US5.3 |

## Changes
Changed 2026-10-28; the BA text is unchanged.

| Story | ADR | Was |
|---|---|---|
| US1.1 | 0004 | attach the agent by a start-up parameter |
| US2.2 | 0005 | execution plan on the target database |
| US4.2 | 0006 | mean time ratio; "neutral" had no margin |
