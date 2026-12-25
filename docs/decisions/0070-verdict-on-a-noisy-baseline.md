# ADR 0070: Verdict on a noisy baseline when the effect is clear

- Status: accepted (owner's choice "reliability of the verification", 2026-12-22)
- Date: 2026-12-22
- Amended by: ADR 0074 (no CV gate; the interval is compared with the neutral zone)
- Amends: ADR 0006, rule 1 (CV gate); US4.2 and NFR3 reworded

## Context
ADR 0006 puts the CV gate before the interval: a baseline variation above 10% is `inconclusive` whatever the effect. In
the evaluation of 2026-12-21 this made the verdict hard to repeat: of 9 accepted suggestions only 3 were `improves`
again in the independent replay. The other 6 had the same effect (ratios 0.005-0.13) with a baseline CV just above 10%.

## Options
| Criterion | A. Keep the gate | B. Raise the limit (e.g. 20%) | C. Gate, except for a clear effect | D. No gate |
|---|---|---|---|---|
| Large effect, CV 12% | `inconclusive` | decided | decided | decided |
| Large effect, CV 25% | `inconclusive` | `inconclusive` | decided | decided |
| Small effect, CV 12% (ratio 1.10) | `inconclusive` | `degrades`, on noise | `inconclusive` | `degrades`, on noise |
| Extra parameter | none | none | one (0.80) | none |

## Decision
Option C. With a baseline CV above the limit the verdict is

- `improves` if the whole 95% interval lies below **0.80**,
- `degrades` if it lies above **1.25** (1 / 0.80),
- `inconclusive` otherwise.

The other rules do not change. The interval already contains the noise; the gate only protects small effects, which
drift between runs can imitate. Both bounds are constants (`VerdictCalculator`), not settings of a scenario.

## Consequences
- **The bound was chosen after seeing the results of 2026-12-21.** Those runs are no evidence for the rule:
  Experiments 2 and 3 are run again, and the report gives the verdicts of both rules on the new runs.
- False verdicts stay rare: without an effect and with a CV of 30% in both variants, 1 of 2,000 simulated comparisons
  of 10 runs is decided on a noisy baseline (`SimulationTest`).
- Stored results keep the verdict they were given.
- KPI3 "harmful" is unchanged: it never used the gate.
