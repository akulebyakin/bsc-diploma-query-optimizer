# ADR 0064: Mapping report of the application and mapping checks

- Status: accepted (owner's go in the project thread, 2026-12-21: "давай" to the proposed order)
- Date: 2026-12-21
- Amended by: ADR 0098
- Amends ADR 0004 (what the collector sends), ADR 0050 (a fourth kind of check)

## Context
The owner asked whether the collector inside the application can also check the application itself, like
Hypersistence Optimizer ([user guide](https://vladmihalcea.com/hypersistence-optimizer/docs/user-guide): mapping and
configuration scanners at bootstrap, a runtime scanner). The trace shows *that* writes go one by one or ids are fetched
per row (C05, C06), but not *why*; three catalog checks (C15, C17, C10) were waiting for data the trace lacks.

## Options
| Criterion | A. Static report of every setting (as Hypersistence Optimizer) | B. Mapping report, reported only where the trace shows an effect | C. No mapping (trace only) |
|---|---|---|---|
| Finds C10, C15, C17 | yes | yes | C17 needs a protocol change |
| Names the cause (entity, setting) | yes | yes | no |
| Noise on unused mappings | every mapping is a finding | none: no statement, no finding | none |
| Fits V8 (a problem needs a fingerprint) | no | yes | yes |
| Novelty for the thesis | none (existing product) | static finding linked to runtime evidence and to a re-measure | - |

## Decision
Option B.

```mermaid
flowchart LR
  A[App start] -->|MappingScanner: JPA metamodel + Hibernate runtime model| R[MappingReport]
  R -->|POST /api/v1/ingest/mappings| I[ingest]
  I --> T[(mapping_report V27)]
  T -->|newest per project| W[worker analysis]
  S[(statement_event)] --> W
  W --> P[problems + facts]
```

| Part | What |
|---|---|
| Collector | `MappingScanner` (collector-core, optional `jakarta.persistence-api`, Hibernate 6 and 7 read by reflection); starters send it once on `ApplicationReadyEvent`; `qopt.mapping-report=false` turns it off |
| Contract | `MappingReport` in `qopt-protocol`: names, tables, id generator, sequence, `allocationSize`, fetch, batch sizes, `openInView`, and only the six keys of `MappingReport.SETTINGS` (ingest rejects any other key) |
| Storage | `mapping_report` (V27), append-only; `svc_ingest` writes, `svc_worker` reads |
| Worker | `MappingCheck` (fourth kind beside ADR 0050's three): `EAGER_FETCH` (A01), `IN_MEMORY_PAGINATION` (C15), `OPEN_SESSION_IN_VIEW` (C17); `MappingCauses` adds a fact `cause` to C05 (IDENTITY = C10, `batch_size`) and C06 (`allocationSize`) |
| Verification | method S: after a fix the application restarts, sends a new report, and the next analysis no longer finds the problem (status `NOT_DETECTED`, ADR 0036) |

## Consequences
- Three problem types; facts only, no suggestion rows (as batch 1).
- A mapping defect the workload never touches is not reported. This is deliberate and is stated in the thesis as a
  difference from Hypersistence Optimizer, together with the cost: such a defect stays hidden until traffic reaches it.
- The scanner depends on Hibernate method names (`getMappingMetamodel`, `findAttributeMapping`, `getGenerator`); a
  missing method falls back to JPA annotations and defaults. Tested on Hibernate 6.6 (core, Boot 3 starter) and 7
  (Boot 4 starter).
- PetClinic (open-in-view false, IDENTITY ids, EAGER collections) is the first target for the defense scenario.
