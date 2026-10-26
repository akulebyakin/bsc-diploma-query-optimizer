# ADR 0002: Java agent in the application plus replay verification

- Status: accepted
- Date: 2026-10-26

## Context
Two alternatives were compared (BA doc, Table 2.6).

| Criterion | A. Agent in application + replay | B. Database side only + replay |
|---|---|---|
| Code link, request context, N+1 (PR1, PR2) | Full: call stack and request visible | Poor: statements normalized, no code context (pg_stat_statements groups statements and drops literal values) |
| ORM recommendations | Possible | Not possible without code location |
| Risk for target system | Overhead and failure risk; mitigated by NFR1, NFR6 | Low |
| Effort | Higher | Lower |

## Decision
Alternative A. PR1 and PR2 need code location and request context that the database side lacks. Higher effort and process risk are accepted and handled by scope limits, NFR1 (overhead), NFR6 (fail-open) and risk R4.

## Open design questions (separate ADRs)
- Agent technique: bytecode instrumentation vs data source proxy.
- Replay design: how the workload is captured (trace vs scripted), snapshot size, warm-up, container resource limits.
- Statistical verdict: ratio of means with 95% CI vs bootstrap; handling noisy baselines (CV > 10% = inconclusive).
