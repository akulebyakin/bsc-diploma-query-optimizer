package io.github.akulebyakin.qopt.verdict;

import org.apache.commons.math3.random.MersenneTwister;

/** Seeded generator of synthetic log-normal run times with a given median and coefficient of variation. */
final class LogNormalRuns {

    private final MersenneTwister random;

    LogNormalRuns(long seed) {
        this.random = new MersenneTwister(seed);
    }

    /** Log-scale standard deviation of a log-normal distribution with the given CV: {@code sqrt(ln(1 + cv^2))}. */
    static double sigmaForCv(double cv) {
        return Math.sqrt(Math.log(1 + cv * cv));
    }

    /** {@code n} draws of {@code exp(ln(median) + sigma Z)}; the geometric mean of the distribution is {@code median}. */
    double[] draw(int n, double median, double cv) {
        double mu = Math.log(median);
        double sigma = sigmaForCv(cv);
        double[] x = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = Math.exp(mu + sigma * random.nextGaussian());
        }
        return x;
    }
}
