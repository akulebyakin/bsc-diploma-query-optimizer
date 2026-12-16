# Defense scenario: one endpoint, five findings, one rejected "fix"

Status: plan of 2026-12-16. Every number marked *expected* comes from the spike of 2026-10-28/29
(`bench/petclinic/README.md`, `results/spike-20261029-215711.txt`) or from reading PetClinic's code; it is not a
platform result until the run in section 4 has been done and saved under `docs/experiments/`.

## 1. Story in one paragraph
A developer opens the owner search of Spring PetClinic (pinned commit `66747e34`, 100,010 owners, seeded data). The
page feels slow. The platform, without access to the source code, shows that one page view runs about 21-24 SQL
statements, of which most are repeated loads of pets and visits, that every page view counts all owners with a
sequential scan, and that the database carries a duplicate index created by the application's own start-up script.
The developer tries the obvious fix for the repeated loads, "fetch everything in one query". The platform measures
it and rejects it: one query is slower than the original because pagination moves into memory. The fix that is
accepted adds a batch fetch: more than one query, but fewer, and measured faster.

The point for the committee: counting queries is not enough, and neither is a planner estimate; a fix counts only
when a replay measures it (research question, CONTEXT.md).

## 2. The defects and which check finds them

| # | What happens in PetClinic | Where in PetClinic (pinned commit) | Check | Kind |
|---|---|---|---|---|
| D1 | 21-24 statements per owner-list page | `OwnerController` owner search, page size 5 | C04 `CHATTY_REQUEST` | ORM usage |
| D2 | one `visits` query per pet (14-17 per page) | `Pet.visits` `@OneToMany(fetch = EAGER)` | C01 `N_PLUS_ONE` (exists) | ORM mapping |
| D3 | one `pets` query per owner (5 per page), below the N+1 threshold of 10 | `Owner.pets` `@OneToMany(fetch = EAGER)` | C04 lists it (known miss of C01) | ORM mapping |
| D4 | `select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape '\'` on every page; with an empty search (`like '%'`) a sequential scan of 100,010 rows that no index can avoid | Spring Data `Page<Owner>` return type of `findByLastNameStartingWith` | C07 `PAGE_COUNT_SCAN` | API choice |
| D5 | prefix search `like 'Abc%'` does a Seq Scan although `owners.last_name` has a btree index (collation `en_US.utf8`) | `schema.sql` index without `text_pattern_ops` | C02 `FULL_SCAN` (exists) | schema |
| D6 | after the second start a second identical copy of each of the 7 indexes of `schema.sql`, `owners (last_name)` among them | `schema.sql`: `CREATE INDEX ON owners (last_name)` and six more, without a name or `IF NOT EXISTS`; `application-postgres.properties`: `spring.sql.init.mode=always` | C09 `DUPLICATE_INDEX` | configuration |

D1-D5 are in the spike's measurements. D6 is described in the spike README ("every restart adds another duplicate
index"); the scenario restarts PetClinic once on purpose to show it.

## 3. The two fixes and what the replay is expected to say

| Variant | Change | Statements per page (expected) | What the gate is expected to say |
|---|---|---|---|
| Before | none | 21-24 | baseline |
| F1 "one query" | `@EntityGraph(attributePaths = {"pets", "pets.visits"})` on the paged finder | 2 (count + one join query) | Hibernate cannot apply `LIMIT` to a collection fetch: it reads all matching owners with their pets and visits and paginates in memory (warning HHH90003004 in Hibernate 6, HHH000104 before). For an empty search that is every owner with every pet and visit (the data have 299,899 pets and 901,592 visits, so on the order of a million joined rows). Expected verdict: **worse**. C08 `UNBOUNDED_RESULT` flags the join query. |
| F2 "batch fetch" | `spring.jpa.properties.hibernate.default_batch_fetch_size=16` (or `@BatchSize` on both collections) | 4 (count, owners page, one `pets ... in (...)`, one `visits ... in (...)`) | expected **better**: the N+1 after-variant that the platform already replays (ADR 0035) |
| F3 "no count" | `Slice<Owner>` instead of `Page<Owner>` (UI shows "next" instead of the page count) | F2 minus the count | expected better for the empty search; changes the UI, so it is a product decision, which the platform reports and does not make |

F1 is the "rewrite three queries into one" idea; F2 is "rewrite one-by-one into a batch"; F3 removes a query. The
scenario thus shows both directions the owner asked about: many to few (F2) and one to many being better than one
(F1 rejected).

Only F2's SQL after-variant can be replayed today. F1 needs a `QUERY_REWRITE` replay of the join query (batch 2,
C14/C15). Until then F1 is shown with the detection (C08) and with a measurement through the scenario runner
(`qopt-scenario`, ADR 0026) on the application itself; the thesis must say which of the two was used.

## 4. Steps to prepare (each produces a saved record)
1. Start the platform and PetClinic on the scaled database (`bench/petclinic/spike.sh` settings), start PetClinic a
   second time to create D6.
2. Run the seeded workload: owner search with 3-letter prefixes, empty search pages 1-50, owner details.
3. Run the analysis. Save the problem list (export of the project report, ADR 0045) under
   `docs/experiments/defense-scenario/`.
4. Verify F2's N+1 suggestion (existing path) and C02's index; save both verification results.
5. Apply F1 in a branch of PetClinic, rerun the workload, save statement counts, times and the HHH90003004 log line;
   then the same for F2.
6. Ask the assistant the prepared question for D4 and D6 and save both dialogs (`docs/ai-assistant/09-evidence.md`).

## 5. What the talk says (3 minutes)
1. Slide "One page, 24 queries": the problem list of one endpoint, five findings, each with code location.
2. Slide "Two fixes": F1 and F2 side by side with statement counts.
3. Slide "Measured": F1 worse, F2 better, with the confidence interval; "only F2 is recommended".
4. Slide "Configuration": D6 found from the catalog, D4 found from the trace and plan; neither needed source code.

## 6. Risks and honest limits
- PetClinic uses `GenerationType.IDENTITY` (`BaseEntity`), which disables insert batching, but no PetClinic endpoint
  inserts many rows in one request, so C05/C10 find nothing there. They need a second bench app or an injected
  defect; the talk must not claim them on PetClinic. PetClinic sets `spring.jpa.open-in-view=false`, so C17 has
  nothing to find there either.
- The numbers depend on the seeded data and the collation (spike README); report them with the data fingerprint.
- D6 is created by restarting the app; in a production database it would appear after the second deployment. It is
  real PetClinic behaviour, not an injected defect.
- F1's expected result is an inference from Hibernate's documented behaviour (sources in `docs/checks/README.md`
  [13]); it must be measured before it is said in the talk.
- The duplicate index costs writes and storage; the replay measures reads only, so the platform can say "no read
  regression", not "faster".
