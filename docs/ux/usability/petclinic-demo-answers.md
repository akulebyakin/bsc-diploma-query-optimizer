# PetClinic demo: answers

**Do not show this page to testers.** It lists every defect in
[petclinic-qopt-demo](https://github.com/akulebyakin/petclinic-qopt-demo), the application of the usability test.

Packages below are under `org.springframework.samples.petclinic`.

| Problem type | Page | Place in code | Cause |
|---|---|---|---|
| `N_PLUS_ONE` | `GET /owners` | `owner/OwnerController.processFindForm` (UI frame: `findPaginatedForOwnersLastName`), `owner/Pet.visits` | `EAGER`, one query per pet |
| `N_PLUS_ONE` | `GET /reports/pets-per-owner` | `reports/ReportController.petsPerOwner` | a count per owner in a loop |
| `CHATTY_REQUEST` | `GET /reports/pets-per-owner`, both imports | `reports/ReportController` | 20 or more queries per request |
| `FULL_SCAN` | `GET /reports/owners-by-phone` | `reports/ReportRepository.ownersByTelephone` | no index on `owners.telephone` |
| `FULL_SCAN` | `GET /reports/owners-by-name` | `reports/ReportRepository` | `lower(last_name)` cannot use the index |
| `FULL_SCAN` | `GET /owners` | `owner/OwnerRepository.findByLastNameStartingWith` | the index does not support `LIKE 'x%'` |
| `FULL_SCAN`, `UNBOUNDED_RESULT` | `GET /reports/visits-after` | `reports/ReportController.visitsAfter` | no index on `visit_date`, no limit |
| `PAGE_COUNT_SCAN` | `GET /reports/visits`, `GET /owners` | `reports/ReportController.visits` | `Page` counts all rows for every page |
| `REPEATED_QUERY` | `GET /reports/pet-types` | `reports/ReportController.petTypes` | the same query twice |
| `WRITE_ONE_BY_ONE` | `POST /reports/visits/import`, `POST /reports/notes/import` | `reports/ReportController` | no JDBC batches |
| `SEQUENCE_PER_ROW` | `POST /reports/notes/import` | `reports/VisitNote` | `allocationSize = 1` |
| `IN_MEMORY_PAGINATION` | `GET /vets.html` | `vet/VetRepository.findAll(Pageable)` | `join fetch` with a page, sorted by the collection |
| `EAGER_FETCH` | several | `Owner.pets`, `Pet.visits`, `Pet.type`, `Vet.specialties` | `FetchType.EAGER` |
| `OPEN_SESSION_IN_VIEW` | all | `application.properties` | `spring.jpa.open-in-view=false` is missing |
| `DUPLICATE_INDEX` | - | `demo/migrations/V5__report_indexes.sql` | `idx_visits_pet` repeats `idx_visits_pet_id` |
| `HELD_CONNECTION` | `GET /insurance?petId=1` | `insurance/InsuranceService.offer` | waits for the insurer inside a transaction |
| `FK_WITHOUT_INDEX`, `FULL_SCAN` | `GET /reports/invoices?visitId=3` | `reports/ReportController.invoices` | no index on `invoices.visit_id` |
| `ROWS_READ_AGAIN` | job `VisitReminderJob.sendReminders` | `reminders/VisitReminderJob` | the same 240 rows on every run |

Demo branch `usability-test` at `b4e8af8`, platform `ab78a90bf8d8` (problems by endpoint, ADR 0111): 28 open problems of all 15 types after the start; the menu counts 25, because a group ("Too many queries per request") holds its problems. Its `main` already has a fix of tasks 2-3 (demo PR 3): testers never use `main`.

## Expected answers per task

Tasks: the participant's report (Google Form) and [`tester-guide.md`](tester-guide.md).

| Task | Success when |
|---|---|
| 1 Connection | Opens Project settings, Connection; names the dependency and the settings of SCR-04 |
| 2 Slow code | Names the N+1 on `GET /owners`: the UI shows `OwnerController.findPaginatedForOwnersLastName():146` (called from `processFindForm`) and `pets -> visits.pet_id` (`Pet.visits`). Sorted by share of time, Page count and Full scan (36 %) rank above the N+1 (28 %): naming either of those is a partial answer |
| 3 Test | "Test now" pressed at "Load visits in batches" on the problem (20 runs by default since the one-path design, ADR 0107) |
| 4 Result | Own verification: Improves and how certain; `visits.visit_date`: Inconclusive or "No meaningful effect", no gain (the verdict differs per computer: read the screen) |
| 5 Decision | "Add to plan" for the `owners.telephone` index; "Reject" for `visits.visit_date` with a reason (a fix without gain cannot be added) |
| 7 Fix | Fix plan: the `owners.telephone` fix ticked, "Copy prompt for AI agent" or "Show the change", the `CREATE INDEX` line in `demo/migrations/V8__owners_telephone_index.sql`, `docker compose up -d petclinic-migrate`, then "Check live" → "Yes, check live", "Open page" 5 times; the fix leaves the plan and is under Fixed. No restart of PetClinic is needed for an index, although the dialog asks for one |
| 6 Free look | Finds the problems of Find Owners, Veterinarians and Reports in the list; any choice with a reason |

## State after the start

| Suggestion | State |
|---|---|
| Index on `owners.telephone` | tested, Improves ("Details" instead of "Test now"), no decision |
| Index on `visits.visit_date` | tested, Inconclusive or No meaningful effect |
| Load visits in batches | not tested, the tester does it (about 4x Improves) |
| One query for the number of pets, index on `owners.last_name` | not tested |

A yellow note "AFTER median measured run ... below the minimum run time" next to "faster" is expected on this demo
(the queries are very fast); it is a fair point for task 4 ("how much to trust it"), not a defect.

## Update the platform version

The demo uses the published images of one commit. Change the tag in `docker-compose.yml`. If the starter changed too, build it
into `lib/maven` and change `qopt.version` in `pom.xml`.

Since Hibernate 7.4 a page with `join fetch` is limited in SQL. It is still cut in memory when the query sorts by the
collection first.
