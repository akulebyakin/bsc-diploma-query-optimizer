# qopt-verdict

Pure statistics module of the verdict in ADR 0006 (`docs/decisions/0006-statistical-verdict.md`, rule 1 amended by ADR 0070), US4.2, US5.2, KPI2, KPI3 and NFR3. Java 17, no Spring, no I/O, no static mutable state. Only dependency: Apache Commons Math 3.6.1 (t and normal quantiles, Mersenne Twister generator).

## Usage
```java
double[] before = {12.1, 11.8, 12.6, 12.3, 11.9, 12.0, 12.4, 12.2, 11.7, 12.5}; // any time unit
double[] after  = {6.2, 6.0, 6.4, 6.1, 6.3, 5.9, 6.2, 6.0, 6.5, 6.1};

VerdictResult r = VerdictCalculator.evaluate(before, after);            // ADR 0006 defaults
VerdictResult s = VerdictCalculator.evaluate(before, after,
        VerdictConfig.defaults().withBootstrap(10_000, 42L));            // other bootstrap seed

r.verdict();                     // IMPROVES
r.speedup();                     // 1.969...
r.ciLower(); r.ciUpper();        // 0.4946, 0.5212 (ratio after / before)
r.before().median(); r.before().p95();
r.bootstrap().lower();           // sensitivity check only
```
`evaluate` throws `IllegalArgumentException` if a variant has fewer than `minRuns` runs, contains a value that is zero, negative, NaN or infinite, or has values so large that its mean or variance overflows. The input arrays are copied and not modified.

`VerdictCalculator.decide(cv, ciLower, ciUpper, config)` applies the rule to stored values; `isHarmful(ciLower, config)` gives the KPI3 flag. Both reject non-finite arguments, so a NaN CV cannot pass the gate.

### Configuration (`VerdictConfig.defaults()`)
| Parameter | Default | Source |
|---|---|---|
| `minRuns` | 10 | US4.2 |
| `confidence` | 0.95 | US4.2 |
| `cvLimit` | 0.10 | ADR 0006 rule 1; the clear-effect bounds 0.80 and 1.25 are constants (ADR 0070) |
| `neutralLower`, `neutralUpper` | 0.95, 1.05 | ADR 0006 rule 4 |
| `harmfulThreshold` | 1.05 | KPI3 |
| `bootstrapResamples` | 10,000 (minimum 500) | sensitivity check |
| `bootstrapSeed` | 20261028 | fixed for reproducibility |

## Formulas
Let `b_1..b_m` be the before and `a_1..a_n` the after run times, `x = ln b`, `y = ln a`, sample means `x̄`, `ȳ` and sample variances `s_x²`, `s_y²` (divisor `m - 1`, `n - 1`).

- Geometric mean of a variant: `exp(mean(ln t))`.
- Ratio of geometric means (after / before): `R = exp(ȳ - x̄)`. Speedup (KPI2) `= 1 / R`.
- Welch interval on the log scale: `v_x = s_x² / m`, `v_y = s_y² / n`, `se = sqrt(v_x + v_y)`,
  Welch-Satterthwaite `df = (v_x + v_y)² / (v_x² / (m - 1) + v_y² / (n - 1))`,
  `CI = exp(ȳ - x̄ ± t(1 - α/2, df) · se)` with `α = 1 - confidence`. `df` is not rounded. If both variants have zero spread, `se = 0` and the interval collapses to `R`.
- `speedupLower() = 1 / ciUpper`, `speedupUpper() = 1 / ciLower`.

## Rule order (ADR 0006)
```mermaid
flowchart TD
    A{"baseline CV > cvLimit (0.10)?"} -->|yes| N{"CI upper < 0.80?"}
    N -->|yes| IM
    N -->|no| M{"CI lower > 1.25?"}
    M -->|yes| DG
    M -->|no| I1[INCONCLUSIVE]
    A -->|no| B{"CI upper < 1?"}
    B -->|yes| IM[IMPROVES]
    B -->|no| C{"CI lower > 1?"}
    C -->|yes| DG[DEGRADES]
    C -->|no| D{"0.95 ≤ CI lower and CI upper ≤ 1.05?"}
    D -->|yes| NE[NEUTRAL]
    D -->|no| I2[INCONCLUSIVE]
```

`harmful` (KPI3) = `ciLower > harmfulThreshold`, from the interval alone, also when the CV gate gives `INCONCLUSIVE`
(a degradation of 1.05-1.25 on a noisy baseline still counts). This is a reading of ADR 0006.

## Definitions
- **Baseline CV**: sample standard deviation (divisor `m - 1`) of the raw before times divided by their arithmetic mean. It is computed on the raw times, not the log times. A value equal to `cvLimit` passes the gate.
- **Median and p95**: percentiles by linear interpolation between order statistics, Hyndman and Fan type 7 (the default of R `quantile` and NumPy `percentile`): on the sorted values `t_(0) ≤ … ≤ t_(k-1)`, `h = (k - 1) p`, result `t_(⌊h⌋) + (h - ⌊h⌋)(t_(⌊h⌋+1) - t_(⌊h⌋))`. With 10 runs, p95 interpolates between the 9th and 10th smallest values.
- **Bootstrap sensitivity interval**: BCa interval (Efron and Tibshirani 1993, ch. 14) of the ratio of arithmetic means `mean(a) / mean(b)`, as named in ADR 0006 option C.
  - Resampling: each resample draws `m` before runs and `n` after runs independently with replacement (stratified by variant), with `org.apache.commons.math3.random.MersenneTwister(seed)`, so the same input and seed give the same interval on every JVM.
  - Bias correction `z0 = Φ⁻¹(p)`, `p = (#{θ* < θ̂} + #{θ* ≤ θ̂}) / (2B)`, with `p` clamped to `[0.5/B, 1 - 0.5/B]` so that `z0` stays finite.
  - Acceleration from the multi-sample jackknife: leave out one run of one variant at a time, `U_ji = (n_j - 1)(θ̄_j - θ_(ji))`, `a = Σ_j Σ_i U_ji³ / n_j³ / (6 (Σ_j Σ_i U_ji² / n_j²)^{3/2})`; `a = 0` if all jackknife values are equal. This is the formula used by SciPy `stats.bootstrap(method="BCa")`.
  - Bounds: type 7 percentiles of the sorted replicates at `Φ(z0 + (z0 + z_q) / (1 - a (z0 + z_q)))` for `q = α/2` and `1 - α/2`. If `1 - a (z0 + z_q) ≤ 0` the transformation is not monotone and the bound is NaN instead of a clamped value; this needs `|a (z0 + z_q)| ≥ 1`, far outside the accelerations seen for run times (0.003-0.14 in the tests).
  - The bootstrap interval never changes the verdict.

## Tests and observed results
All tests are unit tests without Docker (`*Test`, Surefire). Every random generator is seeded, so all numbers below are identical on every run.

```bash
./mvnw -pl qopt-verdict test
```

| Test | Covers |
|---|---|
| `WorkedExamplesTest` | improvement, neutral, unequal sizes (degrades, harmful), confidence 0.90, skewed example (BCa 0.716 vs percentile 0.635). Reference: SciPy 1.13.1 / NumPy 1.26.4 (commands in the class comment). Welch, df, means, CV, median, p95, acceleration within 1e-9; BCa bounds within 0.004; `z0` within 0.04 of a 1M-resample reference |
| `BcaBootstrapTest` | adjusted levels vs hand values, bounds from known replicates, ties in `z0`, NaN when `1 - a z ≤ 0` |
| `VerdictRuleTest` | every rule boundary (`nextUp`/`nextDown` around 0.10, 1, 0.95, 1.05), precedence, harmful threshold, constant runs |
| `InputValidationTest`, `StatsTest`, `DeterminismTest` | input checks; percentile and CV by hand; same seed → equal result, other seed changes only the bootstrap |
| `SimulationTest` | log-normal runs, known ratio, n = 10, 2,000 repetitions (Welch coverage 10,000, band [0.94, 0.96]: a z quantile instead of t would fail), `σ = sqrt(ln(1 + CV²))` |

Observed on 2026-11-01 (output lines of `SimulationTest`):

| Check | Setting | Observed |
|---|---|---|
| Welch CI coverage (10,000 reps) | ratio 0.7, CV 5% / 5% | 0.9545 |
| Welch CI coverage (10,000 reps) | ratio 1.0, CV 3% / 12% (unequal variances) | 0.9529 |
| BCa coverage (1,000 reps, 2,000 resamples) | ratio of means 0.7, CV 5% / 5% | 0.9140 |
| Known improvement | ratio 0.5, CV 3% | IMPROVES 2000 / 2000 |
| Known degradation | ratio 1.5, CV 3% | DEGRADES 2000 / 2000 |
| Null effect | ratio 1.0, CV 2% | NEUTRAL 1921, IMPROVES 39, DEGRADES 40 |
| Noisy baseline, clear effect | ratio 0.5, baseline CV 15%, after CV 3% | IMPROVES 2000 / 2000; the CV gate alone would leave 1,788 undecided |
| Noisy baseline, no effect (22 Dec 2026) | ratio 1.0, CV 30% / 30% | 1 of 2,000 decided on a noisy baseline |

| Result | Reading |
|---|---|
| Noisy baseline | the observed CV of ten runs is above 10 % in 1,788 of 2,000; the interval lies below 0.80, so ADR 0070 decides |
| Null effect | 79 false `IMPROVES`/`DEGRADES` (3.95 %) match the 5 % error of a 95 % interval; rules 2 and 3 come before `NEUTRAL` |
| BCa undercoverage | 0.914 instead of 0.95: the known small-sample behaviour that made BCa a sensitivity check only |

### NEUTRAL and the baseline CV at n = 10
ADR 0006 derives that `NEUTRAL` needs a baseline CV of at most about 5.2% at `n = 10`, assuming a point estimate of exactly 1 and a sample standard deviation equal to the CV. `neutralBoundOfAdr0006AtTenRuns` reproduces this deterministically: identical before and after samples whose log values have sample standard deviation `sqrt(ln(1 + CV²))` give `NEUTRAL` at CV 5.1% and `INCONCLUSIVE` at 5.3%.

With sampling noise (true ratio 1, both variants with the same CV) the share of `NEUTRAL` is lower, because the observed ratio and standard deviation vary:

| CV | 2% | 3% | 4% | 4.5% | 5% | 5.5% | 6% | 7% |
|---|---|---|---|---|---|---|---|---|
| NEUTRAL share | 0.948 | 0.853 | 0.508 | 0.302 | 0.165 | 0.087 | 0.031 | 0.008 |

The ADR bound is necessary, not typical: at `n = 10` a no-effect change is `NEUTRAL` in at least half of the
repetitions only up to a CV of about 4 %.

## Limitations
| Assumption | If violated |
|---|---|
| Approximately log-normal run times | outliers (a GC pause) widen the interval and raise the CV; the replay protocol keeps runs clean, this module does not trim |
| Independent runs | autocorrelation (warm-up drift) makes the interval too narrow |
| Coverage | checked only for n = 10, CV 3-12 % |
