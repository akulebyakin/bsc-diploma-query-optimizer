# ADR 0036: The analysis reads a window of recent statements

- Status: accepted (coding role, found while preparing task T4 of PLAN.md, 2026-11-30; the owner reviews it with the
  pull request)
- Date: 2026-11-30
- Amends: ADR 0018 (what an analysis run reads)

## Context
T4 asks for one recorded case per problem type that ends with "the next analysis reports NOT_DETECTED" after the fix is
applied in PetClinic. A problem becomes NOT_DETECTED when a complete analysis run does not find it
(`complete_analysis_run`, design section 3). Every query of the analysis (`AnalysisRepository`: counts, endpoint totals,
the requests fed to the N+1 detector, the fingerprint groups planned for full scans, the parameter shapes) read **all**
statements the project ever recorded; there is no retention.

For a full scan this was enough: the plan comes from the latest registered copy, so an index added to the copy changes
the verdict even for old statements. For an N+1 it was not: the repeated statements of the requests recorded before the
fix stay in `statement_event`, so the detector finds the same occurrences in every later run. A fixed N+1 could never
become NOT_DETECTED on its project, and the problem list kept showing it as open. No test covered this, because every
analysis test analyses one set of statements once, or adds an index (`afterApplyingTheRecommendedIndexTheFullScanIsNoLongerReported`).

## Options
| Criterion | A. All statements (before) | B. Window before the newest statement of the project | C. Window before now | D. Statements since the last analysis | E. Retention: delete old statements |
|---|---|---|---|---|---|
| Fixed N+1 can become NOT_DETECTED | No | Yes, once its statements are older than the window | Yes | Yes, but a run after a quiet period sees almost nothing | Yes |
| Analysis of a project that stopped sending | Everything | The last window of its data | Nothing; all problems NOT_DETECTED | Nothing | What is left |
| Evidence kept (verification needs the recorded executions) | Yes | Yes, nothing is deleted | Yes | Yes | No |
| Schema change | No | No | No | No | Deletion job, rights for a service to delete evidence (security checklist item 1 forbids it) |
| Runs comparable | - | Yes, same length of history | Depends on traffic | No | Yes |

## Decision
Option B. `qopt.analysis.window` (environment variable `QOPT_ANALYSIS_WINDOW`, default 24 h) limits every query of an
analysis run to the statements started at most that long before the newest recorded statement of the project; 0 reads
all statements as before. The start of the window is computed once per run, so all queries of a run see the same
statements, and it is logged with the run. The default of 24 h is a proposal, the same period as the "queries in the
last 24 hours" of the project list, not a measured value. Statements are not deleted: verification, the workload
counts and the evidence of earlier runs still use them.

## Consequences
- A problem whose statements the application no longer sends becomes NOT_DETECTED in the first run after they leave the
  window. With the default that is up to 24 hours after the fix was deployed; an experiment that needs the effect
  sooner sets a shorter window (the T4 script does, and says so).
- A rare request (a monthly report) is analysed only while it is inside the window; its problem turns NOT_DETECTED
  afterwards and OPEN again when it reappears. The problem keeps its id and history, so nothing is lost, but the status
  flips with traffic.
- `analysis_run.statements` and `requests` now count the statements of the window, not of the whole history.
- Full scans: unchanged in principle; a full-scan problem of a statement that left the window becomes NOT_DETECTED
  even without an index.
- Tests: `PetClinicAnalysisIT.aFixedNPlusOneIsNotDetectedOnceItsStatementsLeaveTheAnalysisWindow`.
