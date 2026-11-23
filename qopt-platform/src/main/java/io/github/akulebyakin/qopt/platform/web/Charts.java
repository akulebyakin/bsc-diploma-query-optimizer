package io.github.akulebyakin.qopt.platform.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.akulebyakin.qopt.platform.verification.VerificationService;

/**
 * Coordinates of the two SCR-09 charts (UX specification 5.9), drawn as inline SVG by the template. Each chart has a
 * table alternative on the page (the runs table and the numbers next to the certainty chart).
 */
public final class Charts {

    private Charts() {
    }

    public record Dot(double x, double y, String variant, String label) {
    }

    public record Tick(double pos, String label) {
    }

    public record Median(double y, String variant, String label) {
    }

    /** "Duration of each run": measured runs in the order they ran, before and after, with the median of each. */
    public record RunChart(int width, int height, int left, int right, int top, int bottom, List<Dot> dots,
                    List<Median> medians, List<Tick> yTicks) {
    }

    /** "How certain the result is": ratio after / before with its 95% range over the neutral band. */
    public record CertaintyChart(int width, int height, double bandX, double bandWidth, double ciX1, double ciX2,
                          double ratioX, double axisY, List<Tick> ticks) {
    }

    public static final int W = 640;

    static String ms(double nanos) {
        double ms = nanos / 1_000_000d;
        return String.format(Locale.ENGLISH, ms >= 100 ? "%.0f ms" : ms >= 10 ? "%.1f ms" : "%.2f ms", ms);
    }

    static RunChart runs(List<VerificationService.Run> runs, VerificationService.Metrics metrics) {
        int h = 220;
        int left = 64;
        int right = 16;
        int top = 12;
        int bottom = 28;
        List<VerificationService.Run> measured = runs.stream().filter(r -> !r.warmup()).toList();
        double max = measured.stream().mapToLong(VerificationService.Run::durationNanos).max().orElse(1) * 1.1;
        double plotW = W - left - right;
        double plotH = h - top - bottom;
        List<Dot> dots = new ArrayList<>();
        for (int i = 0; i < measured.size(); i++) {
            VerificationService.Run r = measured.get(i);
            double x = left + (measured.size() == 1 ? plotW / 2 : plotW * i / (measured.size() - 1));
            double y = top + plotH * (1 - r.durationNanos() / max);
            dots.add(new Dot(round(x), round(y), r.variant(),
                    ("BEFORE".equals(r.variant()) ? "Without the change" : "With the change") + ", run "
                            + r.sequenceNo() + ": " + ms(r.durationNanos())));
        }
        List<Median> medians = new ArrayList<>();
        if (metrics != null) {
            medians.add(new Median(round(top + plotH * (1 - metrics.beforeMedianNanos() / max)), "BEFORE",
                    "median " + ms(metrics.beforeMedianNanos())));
            medians.add(new Median(round(top + plotH * (1 - metrics.afterMedianNanos() / max)), "AFTER",
                    "median " + ms(metrics.afterMedianNanos())));
        }
        List<Tick> ticks = new ArrayList<>();
        for (int i = 0; i <= 4; i++) {
            double v = max * i / 4;
            ticks.add(new Tick(round(top + plotH * (1 - v / max)), ms(v)));
        }
        return new RunChart(W, h, left, right, top, bottom, dots, medians, ticks);
    }

    static CertaintyChart certainty(VerificationService.Verdict v, double neutralLower, double neutralUpper) {
        int h = 88;
        int left = 16;
        int right = 16;
        double lo = Math.min(v.ciLower(), neutralLower);
        double hi = Math.max(v.ciUpper(), neutralUpper);
        double pad = (hi - lo) * 0.15;
        lo = Math.max(0, lo - pad);
        hi = hi + pad;
        double span = hi - lo;
        double plotW = W - left - right;
        double finalLo = lo;
        java.util.function.DoubleUnaryOperator x = value -> round(left + plotW * (value - finalLo) / span);
        List<Tick> ticks = new ArrayList<>();
        for (int i = 0; i <= 4; i++) {
            double value = lo + span * i / 4;
            ticks.add(new Tick(x.applyAsDouble(value), String.format(Locale.ENGLISH, "%.2f", value)));
        }
        double bandX = x.applyAsDouble(neutralLower);
        return new CertaintyChart(W, h, bandX, round(x.applyAsDouble(neutralUpper) - bandX),
                x.applyAsDouble(v.ciLower()), x.applyAsDouble(v.ciUpper()), x.applyAsDouble(v.ratio()), 56, ticks);
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
