package io.github.akulebyakin.qopt.temporal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class StackTracesTest {

    private static final String ROOT = "io.github.akulebyakin.qopt.";

    private static <T extends Throwable> T thrown(T error, String... classes) {
        error.setStackTrace(Arrays.stream(classes).map(c -> new StackTraceElement(c, "m", "F.java", 1))
                .toArray(StackTraceElement[]::new));
        return error;
    }

    private static List<String> classes(Throwable error) {
        return Arrays.stream(error.getStackTrace()).map(StackTraceElement::getClassName).toList();
    }

    @Test
    void takesOutTheFramesOfQoptAndOfItsJdbcProxy() {
        Throwable cause = thrown(new IllegalStateException("cause"), "org.postgresql.jdbc.PgStatement",
                "jdk.internal.reflect.DirectMethodHandleAccessor", "java.lang.reflect.Method",
                ROOT + "shaded.dsproxy.proxy.StatementProxyLogic", "jdk.proxy2.$Proxy7", "com.example.Repository");
        Throwable suppressed = thrown(new IllegalStateException("suppressed"), ROOT + "collector.CollectedConnection",
                "com.example.Repository");
        Throwable error = thrown(new IllegalStateException("error", cause), "com.example.Orders",
                "java.lang.reflect.Method", QoptTemporalInterceptor.class.getName() + "$ActivityRuns",
                "io.temporal.internal.activity.Executor");
        error.addSuppressed(suppressed);

        StackTraces.withoutOwnFrames(error);

        assertThat(classes(error)).as("reflection of others stays").containsExactly("com.example.Orders",
                "java.lang.reflect.Method", "io.temporal.internal.activity.Executor");
        assertThat(classes(cause)).containsExactly("org.postgresql.jdbc.PgStatement", "com.example.Repository");
        assertThat(classes(suppressed)).containsExactly("com.example.Repository");
    }

    @Test
    void survivesACycleAndAnErrorWithoutAStackTrace() {
        Throwable first = thrown(new IllegalStateException("first"), ROOT + "collector.Collector", "com.example.A");
        Throwable second = new IllegalStateException("second", first);
        first.initCause(second);
        StackTraces.withoutOwnFrames(first);
        assertThat(classes(first)).containsExactly("com.example.A");

        StackTraces.withoutOwnFrames(new Error("fixed", null, false, false) { });
        StackTraces.withoutOwnFrames(new RuntimeException("broken") {
            @Override
            public StackTraceElement[] getStackTrace() {
                throw new IllegalStateException("no stack trace");
            }
        });
    }
}
