# ADR 0006: Statistical verdict - Welch interval on log times

- Status: accepted; rule 1 amended by ADR 0070
- Date: 2026-10-28
- Deciders: owner
- Resolves the open question "statistical verdict" of ADR 0002.
- Refines the BA-block wording of US4.2 and of KPI2 (and aligns KPI3); BA text unchanged.

## Context
US4.2 requires a verdict from at least 10 runs per variant with a 95% confidence interval. Run times are positive and usually right-skewed. With n = 10 the method must behave well on small samples and be deterministic so that verdicts are reproducible.

## Options
| Criterion | A. Ratio of arithmetic means, Fieller / delta-method CI | B. Welch t-interval on log times (ratio of geometric means) | C. Bootstrap (BCa) of the ratio of arithmetic means |
|---|---|---|---|
| Assumptions | Approximately normal means | Approximately log-normal times (common for latency) | None on the distribution |
| Behaviour at n = 10 | Fair | Good | Known undercoverage at small n |
| Deterministic | Yes | Yes | Yes with a fixed seed |
| Matches original US4.2 wording ("mean time ratio") | Exactly | Ratio of geometric means (wording change) | Exactly |

## Decision
Option B as the primary method; option C is computed and reported as a sensitivity check (it does not change the verdict).

Let `b_i`, `a_i` be the before and after run times. The estimate is `R = exp(mean(log a) - mean(log b))` (ratio of geometric means, after / before). The 95% CI is `exp` of the Welch t-interval for the difference of log means.

Verdict rule, applied in this order:
1. Coefficient of variation of the baseline runs > 10% -> `inconclusive`.
2. CI upper bound < 1 -> `improves`.
3. CI lower bound > 1 -> `degrades`. A recommendation is **harmful** (KPI3) if the CI lower bound > 1.05.
4. CI entirely within [0.95, 1.05] -> `neutral`.
5. Otherwise -> `inconclusive`.

Speedup reported to the user and used for KPI2 = `1 / R` (geometric mean before / geometric mean after). Median and p95 of both variants are also shown (US5.2).

The verdict logic is a pure module (no Spring, no database) unit-tested with synthetic run data of known effect: coverage of the interval close to 95% and correct verdicts for known improvements, degradations and null effects (NFR3).

## Consequences
- **The CV gate precedes the interval rules.** A baseline CV above 10% gives `inconclusive` even when the interval lies far from 1, so a very large effect measured on a noisy baseline is reported as `inconclusive`. This is kept because it comes from the BA wording of US4.2 and is listed as a known conservative choice (it can only hide effects, never create false `improves`). The point estimate and the interval are still stored and shown for such cases.
- **Statistical vs practical significance.** `improves` and `degrades` mean that the ratio is statistically distinguishable from 1, not that the effect is practically relevant: a CI of [0.97, 0.99] is `improves`. The UI and all reports must show the point estimate (speedup) and the 95% CI next to the verdict, so that the reader judges the size of the effect. The rule order is not changed.
- `neutral` is hard to reach. On the log scale the standard deviation is approximately the CV, so the CI half-width is about `t(0.975, df) * sqrt(2 * CV^2 / n)` with df close to `2n - 2`. For `neutral` the half-width must be at most `ln(1.05) = 0.049` (upper side; the lower side `ln(1/0.95) = 0.051` is slightly looser), assuming the point estimate is exactly 1:
  - n = 10 (t = 2.10): CV must be at most about 5.2%.
  - n = 30 (t = 2.00): CV must be at most about 9.4%.
  With any point estimate other than 1 the required CV is lower. (Using 0.05 instead of `ln 1.05` gives about 5.3% and 9.7%.)
- `inconclusive` is therefore the expected outcome for noisy baselines and for small effects. It is a valid outcome and is reported, not hidden. Increasing n is the remedy, at the cost of verification time (NFR2).
- US4.2 and KPI2 now refer to the ratio of geometric means; KPI3 "harmful" uses the same interval (lower bound > 1.05). Updated in `docs/requirements/`.
- Independent replay for Exp.3 uses new runs with a different seed, so the verdict and its evaluation do not share data.
