package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.fail;

import java.time.Duration;
import java.util.function.BooleanSupplier;

/** Polls a condition until a deadline and fails the test if it does not hold by then. */
final class Await {

    static final Duration DEFAULT = Duration.ofSeconds(10);

    private Await() {
    }

    static void until(String description, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + DEFAULT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                fail("timed out after " + DEFAULT + " waiting until " + description);
            }
            Thread.sleep(20);
        }
    }
}
