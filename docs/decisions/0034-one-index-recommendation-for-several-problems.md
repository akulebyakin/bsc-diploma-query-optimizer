# ADR 0034: One index recommendation addresses several problems

- Status: accepted (coding role, task E2E-6; the owner chose option B on 2026-11-30 and reviews it with the pull request)
- Amended by ADR 0041: the primary problem is chosen among the problems whose statement a verification can replay
- Date: 2026-11-30

## Context
The analysis creates one full-scan problem per statement fingerprint and endpoint. Each problem gets its own
`CREATE_INDEX` recommendation, keyed by problem key, kind and DDL.

When the same table is scanned by several statement forms or endpoints, the same index is therefore proposed several
times. The manual end-to-end test on Spring PetClinic (2026-11-27, defect E2E-6) found:

- four identical `visits (pet_id)` suggestions in run D2;
- two identical `owners (last_name text_pattern_ops)` suggestions in every run.

Every copy had to be verified and decided on its own, and the copies drifted apart. In project 2, suggestion 6 was
ACCEPTED while suggestion 5, the same index, stayed UNVERIFIED. An index is one object in the database, and a DBA
approves it once (stakeholder table, BA section 2.2).

## Options
| Criterion | A. Group identical DDL in the read model (API, UI) | B. One recommendation per index, linked to every problem it addresses |
|---|---|---|
| Rows | Unchanged: one recommendation per problem | One recommendation per project and DDL; a link table to the problems |
| Verification and decision | Still per copy. One verdict would have to be copied, or each copy verified, and a decision written to every copy. The status triggers require a finished verification per row | Once, visible from every problem |
| Drift between copies | Still possible: a failed transition splits the group | Not possible for new runs |
| Schema change | None | New table, new column, data migration of existing copies |
| Effort | API and UI | Migration, worker, API, UI |

## Decision
Option B.

- **Key.** The key of a `CREATE_INDEX` recommendation no longer contains the problem key:
  `sha256("CREATE_INDEX\n" + index DDL)`. It is unique per project (`recommendation_key_uq`), so the worker's
  upsert finds the same row from every problem and in every later run. Other kinds keep their key.
- **Primary problem.** `recommendation.problem_id` stays and means the primary problem: the one with the largest
  total time in the latest run. Its statement is `before_sql`, the statement a verification replays, as before.
  Reads that already join on `problem_id` (verification, suggestion detail, breadcrumbs) keep working.
- **New table `recommendation_problem`.** It holds every further problem the recommendation addresses
  (`recommendation_id`, `problem_id`, `project_id`). The worker adds the links of each run; links are never
  updated or deleted (append-only, like a detection). The suggestions of a problem are those whose primary problem
  it is, plus those linked to it.
- **Existing copies (migration V20).**
  - In each project, the `CREATE_INDEX` recommendations with the same DDL form a group.
  - One survivor per group: a decided recommendation (ACCEPTED or REJECTED, the latest decision first), else a
    VERIFIED one, else the oldest.
  - The survivor gets the new key and links to the problems of the other copies.
  - The other copies get `merged_into_id` = survivor. They are not deleted: their verifications, measurements and
    status history are evidence (append-only), and a deletion would cascade over them.
  - A merged recommendation is left out of the suggestion lists and of the problem's suggestions. Its detail and
    its verification results still open, with `mergedIntoId` pointing to the survivor.
  - Starting a verification of it or deciding on it answers 409 `SUGGESTION_MERGED`.
- **API.** `Suggestion` gets `problems` (id, title and endpoint of every problem the suggestion addresses, primary
  first) and `mergedIntoId`. `SuggestionSummary` gets `problemCount`. The contract goes to 0.5.0.
- **UI.**
  - A suggestion card shows "Also addresses N other problems" with links.
  - The suggestion list has a "Problems" column.
  - A result page of a merged suggestion says where the suggestion went and offers no decision.

## Consequences
- One verification and one decision per index. This removes the inconsistency found in the test.
- A verification still replays only the statement of the primary problem. The other statements that the index
  should speed up are not measured, and the evidence does not claim they are. Replaying all linked statements as
  one workload is possible later, but not part of this change. It is stated as a limitation in the thesis.
- The primary problem can change between runs when another statement becomes the most expensive. `before_sql`
  and `problem_id` then change together, as `before_sql` already did on each upsert.
- Merged recommendations stay in the database. Only the migration sets `merged_into_id`; no service may change it.
- `N_PLUS_ONE_FIX` and `QUERY_REWRITE` recommendations stay one per problem: their change depends on the
  problem's statement and association.
