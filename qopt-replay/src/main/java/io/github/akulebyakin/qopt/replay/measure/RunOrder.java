package io.github.akulebyakin.qopt.replay.measure;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Interleaved run order. The runs form {@code n} consecutive pairs; within each pair a seeded coin decides whether
 * before or after goes first. Compared with a full shuffle this keeps both variants spread evenly over the measurement
 * period, so slow drift (thermal, caches) affects them alike, while the order inside a pair is still random.
 * {@link java.util.Random} is used because its algorithm is specified, so a seed gives the same order on every JVM.
 */
public final class RunOrder {

    private RunOrder() {
    }

    public static List<Variant> interleaved(int runsPerVariant, long seed) {
        if (runsPerVariant < 1) {
            throw new IllegalArgumentException("runsPerVariant must be positive");
        }
        Random random = new Random(seed);
        List<Variant> order = new ArrayList<>(2 * runsPerVariant);
        for (int i = 0; i < runsPerVariant; i++) {
            if (random.nextBoolean()) {
                order.add(Variant.BEFORE);
                order.add(Variant.AFTER);
            } else {
                order.add(Variant.AFTER);
                order.add(Variant.BEFORE);
            }
        }
        return List.copyOf(order);
    }
}
