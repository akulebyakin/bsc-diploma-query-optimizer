package io.github.akulebyakin.qopt.compare;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TriggerCommandTest {

    private static void run(String script, Duration timeout) throws Exception {
        TriggerCommand.run(List.of("sh", "-c", script), Map.of("QOPT_BASE_URL", "http://shop"), timeout);
    }

    @Test
    void passesTheAddressOfTheVersion() {
        assertThatCode(() -> run("test \"$QOPT_BASE_URL\" = http://shop", Duration.ofSeconds(10)))
                .doesNotThrowAnyException();
    }

    @Test
    void aFailedCommandShowsTheEndOfItsOutput() {
        assertThatThrownBy(() -> run("seq 1 100000; echo out; echo err >&2; exit 3", Duration.ofSeconds(30)))
                .isInstanceOf(IllegalStateException.class).hasMessageStartingWith("the command ended with 3:")
                .hasMessageEndingWith("out\nerr\n").message().hasSizeLessThan(3100);
    }

    @Test
    void aCommandThatHangsIsStopped() {
        assertThatThrownBy(() -> run("exec sleep 60", Duration.ofMillis(200)))
                .isInstanceOf(IllegalStateException.class).hasMessage("the command did not end within 200 ms");
    }

    @Test
    void doesNotWaitForAProcessThatTheCommandLeavesBehind() {
        assertThatCode(() -> run("sleep 20 & exit 0", Duration.ofSeconds(5))).doesNotThrowAnyException();
    }
}
