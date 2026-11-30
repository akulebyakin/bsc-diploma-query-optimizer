# ADR 0040: The reason for no index suggestion is evidence of a detection

- Status: accepted (coding role, item 4 of PLAN.md "Next engineering phase", 2026-11-30; the owner reviews it with
  the pull request)
- Date: 2026-11-30

## Context
For a full scan, `IndexAdvisor` either proposes an index or returns a reason why it does not (no usable predicate, a
type without a pattern operator class, an existing index that already covers the columns). Nothing stored the reason,
and the API documented `ProblemDetail.noSuggestionReason` as "reserved; always null", so the web interface showed its
fallback "no rule matches this query" (I-05). In project D3 of the PetClinic test, a contains search
(`findByLastNameContaining`, pattern `'%value%'`) got that text, although the cause is clear: a pattern with a leading
wildcard cannot use a B-tree index. The advisor did not even name that case: the collector records whether each
`LIKE` value starts with `%` (`ParamShape.leadingWildcard`), but the advisor only counted prefix patterns.

## Options
| Criterion | A. Column on `full_scan_evidence` (per detection) | B. Column on `problem` (latest reason) | C. Compute it in the API on request |
|---|---|---|---|
| Matches when the reason is decided | Yes: each analysis run decides it with that run's plan and copy | Overwritten by each run; history lost | No: the API has neither the plan nor the analysis copy |
| Rights | Evidence stays append-only (`svc_worker` INSERT) | `svc_worker` needs UPDATE of a new column | - |
| Change | Migration V21, one nullable column | Migration and column-level grant | Duplicates the advisor in `qopt-api` |

## Decision
Option A. Migration V21 adds `full_scan_evidence.no_suggestion_reason`. The worker stores the advisor's reason for
every full scan of a run that gets no index, and names a leading wildcard when one of the recorded executions bound a
pattern starting with `%` and none bound a prefix pattern ("a pattern with a leading wildcard (LIKE '%...') on
<column> cannot use a B-tree index"). `GET /problems/{id}` serves the reason of the latest detection as
`noSuggestionReason` while the problem has no suggestion. Contract 0.6.1 (text only).

## Consequences
- The UI explains a full scan without a suggestion in the analysis's own words (I-05 already shows the reason).
- Detections stored before V21 keep a null reason until the next analysis run.
- No new suggestion kind: a trigram index or full-text search for contains searches is not proposed; that would need
  its own generator and verification and is not part of the MVP.
- N+1 problems are not covered: their fix comes from the ORM advisor, which states its own note on the
  recommendation (`after_sql_note`).
