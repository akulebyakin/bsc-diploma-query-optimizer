package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class OnceTest {

    private final AtomicInteger calls = new AtomicInteger();

    @Test
    void asksTheSourceOnlyOnce() {
        Once<Integer> once = new Once<>(calls::incrementAndGet);

        assertThat(once.get()).isEqualTo(1);
        assertThat(once.get()).isEqualTo(1);
    }

    @Test
    void keepsNullAsAnAnswer() {
        Once<String> once = new Once<>(() -> {
            calls.incrementAndGet();
            return null;
        });

        assertThat(once.get()).isNull();
        assertThat(once.get()).isNull();
        assertThat(calls).hasValue(1);
    }

    @Test
    void asksAgainAfterAnException() {
        Once<String> once = new Once<>(() -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("still in creation");
            }
            return "ready";
        });

        assertThatThrownBy(once::get).isInstanceOf(IllegalStateException.class);
        assertThat(once.get()).isEqualTo("ready");
    }
}
