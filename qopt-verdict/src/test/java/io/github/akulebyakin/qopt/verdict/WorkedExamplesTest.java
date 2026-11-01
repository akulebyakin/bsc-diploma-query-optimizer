package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/**
 * Worked examples with reference values from an independent tool (SciPy), not from this module.
 *
 * <p>Command (Python 3.9.6, scipy 1.13.1, numpy 1.26.4), one block per case:
 * <pre>
 * b = np.array(before); a = np.array(after); lb = np.log(b); la = np.log(a)
 * r = stats.ttest_ind(la, lb, equal_var=False); ci = r.confidence_interval(0.95)
 * print(np.exp(la.mean() - lb.mean()), np.exp(ci.low), np.exp(ci.high), r.df)
 * print(stats.gmean(b), stats.gmean(a), b.std(ddof=1) / b.mean())
 * print(np.percentile(b, 50), np.percentile(b, 95), np.percentile(a, 50), np.percentile(a, 95))
 * stat = lambda x, y, axis=-1: np.mean(y, axis=axis) / np.mean(x, axis=axis)
 * bs = stats.bootstrap((b, a), stat, method='BCa', n_resamples=400000, confidence_level=0.95,
 *                      random_state=np.random.default_rng(1), vectorized=True)
 * _, _, ahat = scipy.stats._resampling._bca_interval((b, a), stat, -1, 0.05, np.array([1.0]), None)
 * print(a.mean() / b.mean(), ahat, bs.confidence_interval)
 * </pre>
 * Output:
 * <pre>
 * improvement: R=0.5077480695854801 ci=(0.49460244497704065, 0.5212430807529651) df=17.31954807055629
 *   gmB=12.14660372710456 gmA=6.167414594457139 cv=0.02491893295553491
 *   medB=12.149999999999999 p95B=12.555 medA=6.15 p95A=6.455
 *   ratioOfMeans=0.5078189300411522 accel=0.008535270537236513 bcaCI=(0.4967159277504105, 0.5201314708299097)
 * neutral: R=1.0010106199311672 ci=(0.9876030042341052, 1.0146002562963616) df=17.829195104987065
 *   gmB=20.147952588194876 gmA=20.16831451065272 cv=0.015025560069962755
 *   medB=20.15 p95B=20.555 medA=20.15 p95A=20.555
 *   ratioOfMeans=1.0009925558312656 accel=0.003032646541150098 bcaCI=(0.9891732283464567, 1.0130260521042083)
 * unequal: R=1.133409906359868 ci=(1.083774072895637, 1.185319014324112) df=15.13944807957507
 *   gmB=8.137276429773612 gmA=9.22286971629407 cv=0.027286373872166557
 *   medB=8.149999999999999 p95B=8.455 medA=9.1 p95A=10.19
 *   ratioOfMeans=1.135339885339885 accel=0.014169919199792578 bcaCI=(1.0934312525499796, 1.1838296112489661)
 * </pre>
 * Confidence 0.90 for the improvement case: {@code r.confidence_interval(0.90)} and {@code stats.t.ppf(0.95, r.df)}:
 * <pre>
 * conf90 0.49688053737424664 0.5188532912360834 17.31954807055629 1.7377620559194733
 * </pre>
 * Bias correction {@code z0} with one million resamples (NumPy generator, seed 1), so that its Monte Carlo error
 * (about 0.0013) is small against the error at 10,000 resamples (about 0.0125):
 * <pre>
 * t = mean(resampled a) / mean(resampled b); p = ((t &lt; est).sum() + (t &lt;= est).sum()) / (2 B); ndtri(p)
 * improvement z0 0.0077167317286914415
 * neutral z0 0.003381447986486345
 * unequal z0 0.01467432855434898
 * skewed z0 0.10304280281771415
 * </pre>
 * Skewed case (one slow after run), {@code method='BCa'} and {@code method='percentile'}, 400,000 resamples:
 * <pre>
 * skewed BCa 0.4940476190476189 0.7161132789551501
 * skewed percentile 0.4906403940886699 0.6345580933465741
 * skewed accel 0.1381495256998086 ratio 0.5417495029821073 cv 0.014965659099584092
 * </pre>
 * The Welch values, summaries and the acceleration are deterministic and compared tightly. The BCa interval
 * depends on the random resamples (different generators here and in SciPy), so it is compared with a tolerance of
 * 0.004 in ratio units, larger than the Monte Carlo error at 10,000 resamples; {@code z0} is compared within 0.04
 * (about 3 standard errors). For the three symmetric examples the true {@code z0} is close to 0, so its sign is not
 * stable at 10,000 resamples and is not asserted; the skewed example asserts a positive {@code z0} and a BCa upper bound
 * far from the percentile one, which a plain percentile interval or a wrong {@code z0} would not pass.
 */
class WorkedExamplesTest {

    private static final double TIGHT = 1e-9;
    private static final double BOOTSTRAP = 0.004;
    private static final double Z0 = 0.04;

    @Test
    void improvement() {
        double[] before = {12.1, 11.8, 12.6, 12.3, 11.9, 12.0, 12.4, 12.2, 11.7, 12.5};
        double[] after = {6.2, 6.0, 6.4, 6.1, 6.3, 5.9, 6.2, 6.0, 6.5, 6.1};
        VerdictResult r = VerdictCalculator.evaluate(before, after);

        assertThat(r.ratio()).isCloseTo(0.5077480695854801, within(TIGHT));
        assertThat(r.ciLower()).isCloseTo(0.49460244497704065, within(TIGHT));
        assertThat(r.ciUpper()).isCloseTo(0.5212430807529651, within(TIGHT));
        assertThat(r.welchDf()).isCloseTo(17.31954807055629, within(TIGHT));
        assertThat(r.speedup()).isCloseTo(1 / 0.5077480695854801, within(TIGHT));
        assertThat(r.before().geometricMean()).isCloseTo(12.14660372710456, within(TIGHT));
        assertThat(r.after().geometricMean()).isCloseTo(6.167414594457139, within(TIGHT));
        assertThat(r.baselineCv()).isCloseTo(0.02491893295553491, within(TIGHT));
        assertThat(r.before().median()).isCloseTo(12.15, within(TIGHT));
        assertThat(r.before().p95()).isCloseTo(12.555, within(TIGHT));
        assertThat(r.after().median()).isCloseTo(6.15, within(TIGHT));
        assertThat(r.after().p95()).isCloseTo(6.455, within(TIGHT));
        assertThat(r.bootstrap().estimate()).isCloseTo(0.5078189300411522, within(TIGHT));
        assertThat(r.bootstrap().acceleration()).isCloseTo(0.008535270537236513, within(TIGHT));
        assertThat(r.bootstrap().biasCorrection()).isCloseTo(0.0077167317286914415, within(Z0));
        assertThat(r.bootstrap().lower()).isCloseTo(0.4967159277504105, within(BOOTSTRAP));
        assertThat(r.bootstrap().upper()).isCloseTo(0.5201314708299097, within(BOOTSTRAP));
        assertThat(r.verdict()).isEqualTo(Verdict.IMPROVES);
        assertThat(r.harmful()).isFalse();
    }

    @Test
    void neutral() {
        double[] before = {20.4, 20.1, 19.8, 20.6, 20.0, 19.9, 20.3, 20.2, 19.7, 20.5};
        double[] after = {20.2, 20.5, 19.9, 20.1, 20.4, 19.8, 20.0, 20.3, 20.6, 19.9};
        VerdictResult r = VerdictCalculator.evaluate(before, after);

        assertThat(r.ratio()).isCloseTo(1.0010106199311672, within(TIGHT));
        assertThat(r.ciLower()).isCloseTo(0.9876030042341052, within(TIGHT));
        assertThat(r.ciUpper()).isCloseTo(1.0146002562963616, within(TIGHT));
        assertThat(r.welchDf()).isCloseTo(17.829195104987065, within(TIGHT));
        assertThat(r.before().geometricMean()).isCloseTo(20.147952588194876, within(TIGHT));
        assertThat(r.after().geometricMean()).isCloseTo(20.16831451065272, within(TIGHT));
        assertThat(r.baselineCv()).isCloseTo(0.015025560069962755, within(TIGHT));
        assertThat(r.before().median()).isCloseTo(20.15, within(TIGHT));
        assertThat(r.before().p95()).isCloseTo(20.555, within(TIGHT));
        assertThat(r.after().median()).isCloseTo(20.15, within(TIGHT));
        assertThat(r.after().p95()).isCloseTo(20.555, within(TIGHT));
        assertThat(r.bootstrap().estimate()).isCloseTo(1.0009925558312656, within(TIGHT));
        assertThat(r.bootstrap().acceleration()).isCloseTo(0.003032646541150098, within(TIGHT));
        assertThat(r.bootstrap().biasCorrection()).isCloseTo(0.003381447986486345, within(Z0));
        assertThat(r.bootstrap().lower()).isCloseTo(0.9891732283464567, within(BOOTSTRAP));
        assertThat(r.bootstrap().upper()).isCloseTo(1.0130260521042083, within(BOOTSTRAP));
        assertThat(r.verdict()).isEqualTo(Verdict.NEUTRAL);
        assertThat(r.harmful()).isFalse();
    }

    @Test
    void unequalSizesAndVariances() {
        double[] before = {8.0, 8.4, 7.9, 8.2, 8.1, 8.3, 7.8, 8.0, 8.5, 8.2};
        double[] after = {8.9, 9.6, 8.4, 10.1, 9.0, 8.7, 9.9, 9.2, 8.6, 9.4, 10.3, 8.8};
        VerdictResult r = VerdictCalculator.evaluate(before, after);

        assertThat(r.before().n()).isEqualTo(10);
        assertThat(r.after().n()).isEqualTo(12);
        assertThat(r.ratio()).isCloseTo(1.133409906359868, within(TIGHT));
        assertThat(r.ciLower()).isCloseTo(1.083774072895637, within(TIGHT));
        assertThat(r.ciUpper()).isCloseTo(1.185319014324112, within(TIGHT));
        assertThat(r.welchDf()).isCloseTo(15.13944807957507, within(TIGHT));
        assertThat(r.before().geometricMean()).isCloseTo(8.137276429773612, within(TIGHT));
        assertThat(r.after().geometricMean()).isCloseTo(9.22286971629407, within(TIGHT));
        assertThat(r.baselineCv()).isCloseTo(0.027286373872166557, within(TIGHT));
        assertThat(r.before().median()).isCloseTo(8.15, within(TIGHT));
        assertThat(r.before().p95()).isCloseTo(8.455, within(TIGHT));
        assertThat(r.after().median()).isCloseTo(9.1, within(TIGHT));
        assertThat(r.after().p95()).isCloseTo(10.19, within(TIGHT));
        assertThat(r.bootstrap().estimate()).isCloseTo(1.135339885339885, within(TIGHT));
        assertThat(r.bootstrap().acceleration()).isCloseTo(0.014169919199792578, within(TIGHT));
        assertThat(r.bootstrap().biasCorrection()).isCloseTo(0.01467432855434898, within(Z0));
        assertThat(r.bootstrap().lower()).isCloseTo(1.0934312525499796, within(BOOTSTRAP));
        assertThat(r.bootstrap().upper()).isCloseTo(1.1838296112489661, within(BOOTSTRAP));
        // lower bound 1.084 > 1.05: degrades and harmful
        assertThat(r.verdict()).isEqualTo(Verdict.DEGRADES);
        assertThat(r.harmful()).isTrue();
    }

    @Test
    void improvementAtConfidence90() {
        double[] before = {12.1, 11.8, 12.6, 12.3, 11.9, 12.0, 12.4, 12.2, 11.7, 12.5};
        double[] after = {6.2, 6.0, 6.4, 6.1, 6.3, 5.9, 6.2, 6.0, 6.5, 6.1};
        VerdictConfig config = new VerdictConfig(10, 0.90, 0.10, 0.95, 1.05, 1.05, 10_000, VerdictConfig.DEFAULT_SEED);
        VerdictResult r = VerdictCalculator.evaluate(before, after, config);

        assertThat(r.welchDf()).isCloseTo(17.31954807055629, within(TIGHT));
        assertThat(r.ciLower()).isCloseTo(0.49688053737424664, within(TIGHT));
        assertThat(r.ciUpper()).isCloseTo(0.5188532912360834, within(TIGHT));
        // a z quantile (1.645) or the 95% quantile instead of t(0.95, 17.3195) = 1.73776 would miss by more than 1e-3
        assertThat(r.verdict()).isEqualTo(Verdict.IMPROVES);
    }

    @Test
    void skewedAfterRunsSeparateBcaFromPercentile() {
        double[] before = {10.0, 10.2, 10.1, 9.9, 10.3, 10.0, 10.1, 9.8, 10.2, 10.0};
        double[] after = {5.0, 5.1, 4.9, 5.0, 5.2, 4.8, 5.1, 5.0, 4.9, 9.5};
        VerdictResult r = VerdictCalculator.evaluate(before, after);
        BootstrapInterval bi = r.bootstrap();

        assertThat(bi.estimate()).isCloseTo(0.5417495029821073, within(TIGHT));
        assertThat(bi.acceleration()).isCloseTo(0.1381495256998086, within(TIGHT));
        assertThat(bi.biasCorrection()).isPositive().isCloseTo(0.10304280281771415, within(Z0));
        assertThat(bi.lower()).isCloseTo(0.4940476190476189, within(BOOTSTRAP));
        assertThat(bi.upper()).isCloseTo(0.7161132789551501, within(BOOTSTRAP));
        // the SciPy percentile upper bound is 0.6346, 0.08 away: a percentile interval cannot pass the line above
        assertThat(bi.upper() - 0.6345580933465741).isGreaterThan(0.05);

        double[] sameReplicates = BcaBootstrap.sortedReplicates(before, after, 10_000, VerdictConfig.DEFAULT_SEED);
        double[] percentile = BcaBootstrap.bounds(sameReplicates, 0.0, 0.0, 0.95);
        assertThat(percentile[1]).isCloseTo(0.6345580933465741, within(BOOTSTRAP));
    }
}
