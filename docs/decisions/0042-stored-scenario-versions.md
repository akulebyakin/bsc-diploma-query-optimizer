# ADR 0042: Stored scenario versions and verification from an edited scenario

- Status: accepted (coding role, task T2 stage 2 of PLAN.md "Next engineering phase", 2026-11-30; the owner reviews it
  with the pull request)
- Date: 2026-11-30
- Amends: ADR 0026 (stage 2), ADR 0012 (what the verification job replays)

## Context
Stage 1 of ADR 0026 gave a schema, a headless runner and the scenario of every verification in its evidence. A user
still cannot change how a suggestion is verified (runs, seeds, latency, parameter values, container limits, verdict
margin) without the command line. ADR 0026 asks for immutable scenario versions per project, referenced by
`verification_run`, API operations and a form.

Three questions are open:

1. **What may an edited scenario change?** A scenario document holds the change itself (index DDL, statements, N+1
   parent and child). If a verification of suggestion 7 could replay any DDL or SQL, its verdict would not be evidence
   for suggestion 7, and the recommendation could become VERIFIED on another change (US4.1). It would also let any
   user with the right to verify run arbitrary DDL in the replay container.
2. **Where does the first version come from?** ADR 0026 says "a default scenario is generated from the captured
   workload". The worker builds that scenario (`ReplaySpecs`, `ScenarioExport`); the API does not have the logic,
   and copying it would give two places that must agree.
3. **Form.** A form generated from the JSON Schema needs a form library in the SPA, or a hand-written form for every
   member.

## Options
What an edited scenario may change:

| Criterion | A. Everything | B. Settings and parameter values; the change must equal the suggestion's | C. Settings only (no `fixedValues`, no shapes) |
|---|---|---|---|
| Verdict is evidence for this suggestion | No | Yes | Yes |
| Arbitrary DDL in the replay container | Yes | No: DDL and SQL texts are compared with the suggestion's | No |
| Fix a page size or a known value (ADR 0026 parameter rules) | Yes | Yes, by parameter index | No |
| Shapes may differ from the most frequent recorded ones | Yes | Yes (shapes are not values, NFR4) | No |

Source of the first version:

| Criterion | A. Generate in the API | B. Ask the worker (new message and reply) | C. The scenario stored with a finished verification |
|---|---|---|---|
| One implementation of the mapping | No | Yes | Yes |
| Needs a verification first | No | No | Yes |
| New moving parts | Copied logic | A request and reply over the broker, timeouts | None |

Form:

| Criterion | A. Form generated from the schema (library) | B. JSON editor with server-side validation and the schema's errors | C. Hand-written form per member |
|---|---|---|---|
| New dependency in the SPA | Yes | No | No |
| Covers every member | Yes | Yes | Only those written |
| Errors match the headless runner | Library rules may differ | Yes: the same `ScenarioReader` | Yes |

## Decision
- **Option B for the content.** A stored version must name the suggestion's kind, and its change must equal the
  suggestion's: for an index, the same DDL text and every statement the suggestion's statement; for an N+1 fix, the
  same child statement, parent statement, parent key, batch form and batch size that the worker derives (ADR 0035).
  Editable are `name`, `measurement`, `synthesis`, `container`, `verdict`, the parameter `shapes` and `fixedValues`.
  The API checks the kind, the DDL and the child or replayed statement when it stores a version; the worker checks
  the whole change again when it runs one, because the parent statement and the parent key are derived from the
  recorded workload at run time. A mismatch ends the verification REFUSED with the difference as the reason.
- **Option C for the first version**, without a new path: `GET /suggestions/{id}/scenario-draft` returns the scenario
  of the newest finished verification of the suggestion (its `evidence.scenario`), which is what the worker replayed.
  A suggestion that was never verified has no draft (404); its first verification uses the defaults, as before.
  Generating a scenario from the captured workload without a verification stays open.
- **Storage.** Table `scenario_version` (migration V23): project, suggestion, version number per suggestion (1, 2, ...),
  optional name, the document as `jsonb`, the SHA-256 of the stored text, who stored it and when. Append-only: a
  change is a new version. `verification_run.scenario_version_id` references the version a verification ran; null
  for a verification with the defaults.
- **Start.** `startVerification` takes an optional `scenarioVersionId`, which must belong to the suggestion. The API
  copies measured runs, warm-up runs, seeds, latency and container limits from the version into the columns of
  `verification_run`, so the "Conditions of the run" show what was run; the request's `repetitions` is ignored for a
  scenario start. The worker replays the version's document with the registered copy of the request (the document's
  `snapshot.file` is replaced by it) and stores the scenario it ran in the evidence, with `scenarioVersionId`.
- **Option B for the form**: a JSON editor in the Verify dialog, prefilled from the draft, validated by the API with
  the same `ScenarioReader` as the command line (422 `INVALID_SCENARIO` with the schema's messages). A form generated
  from the schema can replace the editor later without changing the API.
- **Not in this stage**: parameter rules per column (list, distribution, prefix pattern; ADR 0026), scenarios not tied
  to one suggestion, deletion of versions.

## Consequences
- A verdict of a scenario start is still evidence for its suggestion, and is reproducible from the stored version,
  the seeds and the copy's hash.
- A user can bias a verification (fewer parameter sets, a fixed value that hits an index well, a wider neutral
  zone). The version is stored and referenced, so the bias is visible in the evidence and in the result.
- The verdict margin and the coefficient-of-variation limit of a scenario start may differ from the platform's
  defaults; the result shows the values that were used.
- New table, grants, API operations (contract 0.7.0), worker changes, SPA editor and tests.
