# PLAN

Mirror of the GitHub Project (https://github.com/users/akulebyakin/projects/5). Update both. Finished work is
recorded in `LOG.md` and the ADRs; this file keeps the state and what is open.

## Timeline
```mermaid
gantt
  dateFormat YYYY-MM-DD
  axisFormat %d %b
  section Done
  BA block and its defense      :done, 2026-10-01, 2026-11-17
  MVP and criterion materials   :done, 2026-10-28, 2026-12-17
  section Thesis
  Experiments, usability study  :active, 2026-12-21, 2027-01-05
  Pre-defense                   :2027-01-06, 2027-01-09
  Department, reviewer, talpykla:milestone, 2027-01-18, 0d
  Defense                       :2027-02-01, 2027-02-06
```
Dates of the thesis phase come from the 2026/27 thesis formatting rules; the final text goes to the supervisor at
least 5 working days before the pre-defense.

## State by area
| Area | State | Open |
|---|---|---|
| MVP (PetClinic slice: detect → suggest → replay → verdict) | done; loop closed for full scan and N+1 (`docs/experiments/loop-closing/`) | one-script defense demo, pilot record `E0` |
| Back-end (`docs/backend/`) | services, Keycloak, Kafka, observability, deployed by CI to `diploma-prod-1` | rollback workflow never run; load test not repeated on the VM |
| Database (`docs/database/`) | 3NF schema, roles per service, masking, migrations to V26 | - |
| Front-end, adaptive UI (`docs/frontend/`, `docs/adaptive-ui/`) | SPA on the real API, 11 device projects in CI | phone check on a real iPhone and Android |
| UX (`docs/ux/`) | specification, Figma, session kit | usability sessions (5 participants) → spec 9.7 |
| Testing (`docs/testing/`) | two cycles, system tests by the owner, 82 defects, report | chartered exploratory session; load rerun; NFR1 measured, not shown to be met |
| CI/CD, containerization | green `ci`, deploy pipeline, image scans | - |
| AI assistant (`docs/ai-assistant/`) | real model in production, fallback vendor, models set in the UI (ADR 0054) | k6 with 10 users; forced provider failure; screenshots |
| Real-time (`docs/realtime/`) | live ingest over SSE, measured locally and to the browser in production; a real PetClinic on the stand; connection state with collector heartbeat (ADR 0060); Live page with response times per endpoint (ADR 0076), background work by kind (ADR 0086), p95 over time; two `qopt-api` replicas and load measured | - |
| Compare versions (`docs/comparisons/`) | recorded runs per version (ADR 0090); both versions under equal conditions, result compared, page Versions, CI examples (ADR 0093) | first run on a real application |
| Checks (`docs/checks/`) | C03-C09 built (PR 295); mapping checks C10, C15, C17 and A01 (ADR 0064); trace before/after (ADR 0065); write replay for C05 INSERTs (ADR 0066); held connections and repeated rows C19, C20 (ADR 0087); foreign keys C21 (ADR 0098); advice by transaction, mapping side and server (ADR 0105) | rest of batch 2; defense scenario run |

## Open tasks
### Research (thesis)
- [x] Experiments 1-3 (KPI1-KPI3) on PetClinic, RealWorld, JHipster: `docs/experiments/evaluation/` (2026-12-21, second run 2026-12-22, third and fourth run of Exp. 1 2026-12-25 and 2026-12-26, fifth and sixth 2026-12-28: precision 0.872)
- [x] Overhead of the collector (NFR1): `docs/experiments/collector-overhead/` (2026-12-26): p95 +15%, CPU +18%, limits not met; after ADR 0095 and PR 423 p95 +3.5% (limit 15% and goal 5% met), CPU +4.2% (goal 3% not met)
- [ ] Usability study with participants (UX spec section 9)
- [ ] Verify every source in `docs/literature.md`
- [ ] Interviews and survey for the business analysis, if the supervisor still requires them
- [ ] Ask the supervisor which criteria count and whether to group them

### Engineering
- [ ] Repeat the system test with the fixes of ADR 0074 and 0085
- [ ] Rerun Experiment 1 with ADR 0085 (joins, eager associations, constant conditions)
- [x] Rerun Experiment 1 with the stricter mapping checks and index rule (ADR 0074): precision 0.833, recall 44/44 (2026-12-25)
- [ ] T2 stage 3 (Could): parameter rules per column, scenario generated from the captured workload
- [ ] T3: result-equivalence check for rewrites in `qopt-replay`
- [ ] Assistant: decide `ASSISTANT_INPUT_REFUSED` vs `VALIDATION_FAILED` for empty and too long messages
- [ ] Assistant (Could): summarize long conversations, SSE streaming
- [x] Sampling of HTTP requests as a property (US1.3, ADR 0094), NFR1 measured again (2026-12-26)
- [x] Each starter is one library instead of four (ADR 0095, 2026-12-27)
- [x] One path from a problem to its fix (ADR 0107): problem, fix plan, live check, Fixed and Rejected (2026-12-28)
- [x] New design of the settings, account, projects, Live, versions and problem types (ADR 0109) (2026-12-28)
- [x] Groups of problems, page Fixed, fixes without a test, banner during an update (ADR 0110) (2026-12-28)
- [x] Changes after usability sessions P3 and P4: problems by endpoint, two ways to change the code, explained live check (ADR 0111) (2026-12-29)
- [x] Figures per query and per origin for Live: hourly totals, API (ADR 0112) (2026-12-29)
- [x] Live page with moving dots, a filter by type and the list of queries (ADR 0112) (2026-12-29)
- [ ] Cheap new signals of the collector (errors of HTTP, Kafka and jobs, waiting and attempts of Temporal, Kafka lag) behind a switch (ADR 0113): the collector part is built and off by default; overhead still to be measured
- [ ] Overhead: CPU to 3% (connections, sending, stack walks); measure sampling again

### Owner
- [ ] Accept or change ADR 0047 (real-time) and ADR 0050 (checks) and ADR 0064 (mapping report)
- [ ] Decide on UX-06 and DEF-24 (`docs/testing/qa/06-defect-log.md`)
- [ ] Rotate the Coolify API token; Keycloak `master` administrator; Telegram bot token
- [ ] Decide whether the repository stays public

## Scope tiers
| Tier | Stories |
|---|---|
| MVP | 12 Must: collection with code link, N+1 and full-scan detection, index and ORM suggestions, replay verification with verdict, problem list, comparison view, project token |
| Extended | 10 Should: sampling, missing-index ranking, rewrite, LLM assistant, write-overhead report, plans view, live metrics, roles |
| Could | US5.4 report export |
| Added 2026-12-26 | US5.5 changed: fix plan and pull requests (ADR 0091, 0092); nothing is merged or applied without a person |

Never cut: isolated replay, ≥ 10 runs, confidence interval, verdict rule, NFR3 test, masking, fail-open.
