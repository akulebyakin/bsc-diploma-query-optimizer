package io.github.akulebyakin.qopt.temporal;

import java.util.BitSet;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Takes the frames of qopt out of the error of an activity (ADR 0105). Temporal stores an error with its stack trace
 * and cuts it at a fixed length, so frames of qopt would push out frames of the application.
 */
final class StackTraces {

    private static final String ROOT = "io.github.akulebyakin.qopt.";
    private static final List<String> OWN = List.of(ROOT + "collector.", ROOT + "boot3.", ROOT + "boot4.",
            QoptTemporalInterceptor.class.getName() + "$");
    /** datasource-proxy inside the starter; it calls JDBC through a proxy, whose frames belong to it. */
    private static final String JDBC_PROXY = ROOT + "shaded.";
    private static final List<String> REFLECTION = List.of("java.lang.reflect.", "jdk.internal.reflect.",
            "sun.reflect.", "jdk.proxy", "com.sun.proxy.");

    private StackTraces() {
    }

    /** Changes the error, its causes and its suppressed errors. Never fails: the error itself matters more. */
    static void withoutOwnFrames(Throwable error) {
        try {
            clean(error, Collections.newSetFromMap(new IdentityHashMap<>()));
        } catch (RuntimeException | StackOverflowError e) {
            // the error keeps the frames it has
        }
    }

    private static void clean(Throwable error, Set<Throwable> seen) {
        for (Throwable t = error; t != null && seen.add(t); t = t.getCause()) {
            StackTraceElement[] all = t.getStackTrace();
            StackTraceElement[] kept = kept(all);
            if (kept.length < all.length) {
                t.setStackTrace(kept);
            }
            for (Throwable suppressed : t.getSuppressed()) {
                clean(suppressed, seen);
            }
        }
    }

    private static StackTraceElement[] kept(StackTraceElement[] frames) {
        BitSet own = new BitSet(frames.length);
        for (int i = 0; i < frames.length; i++) {
            if (frames[i].getClassName().startsWith(JDBC_PROXY)) {
                own.set(i);
                for (int above = i - 1; above >= 0 && isIn(REFLECTION, frames[above]); above--) {
                    own.set(above);
                }
                for (int below = i + 1; below < frames.length && isIn(REFLECTION, frames[below]); below++) {
                    own.set(below);
                }
            } else if (isIn(OWN, frames[i])) {
                own.set(i);
            }
        }
        return IntStream.range(0, frames.length).filter(i -> !own.get(i)).mapToObj(i -> frames[i])
                .toArray(StackTraceElement[]::new);
    }

    private static boolean isIn(List<String> packages, StackTraceElement frame) {
        return packages.stream().anyMatch(frame.getClassName()::startsWith);
    }
}
