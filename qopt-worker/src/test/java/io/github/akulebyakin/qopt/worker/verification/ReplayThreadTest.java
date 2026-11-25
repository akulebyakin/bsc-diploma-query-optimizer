package io.github.akulebyakin.qopt.worker.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Replays run on one named platform thread; their exceptions come back unwrapped. */
class ReplayThreadTest {

    private final ReplayThread thread = new ReplayThread();

    @AfterEach
    void stop() {
        thread.destroy();
    }

    @Test
    void runsOnOneNamedPlatformThread() throws Exception {
        Thread first = thread.call(Thread::currentThread);
        Thread second = thread.call(Thread::currentThread);
        assertThat(first).isSameAs(second).isNotSameAs(Thread.currentThread());
        assertThat(first.getName()).isEqualTo(ReplayThread.NAME);
        assertThat(first.isVirtual()).isFalse();
    }

    @Test
    void exceptionsAndErrorsAreUnwrapped() {
        assertThatThrownBy(() -> thread.call(() -> {
            throw new IOException("disk");
        })).isInstanceOf(IOException.class).hasMessage("disk");
        assertThatThrownBy(() -> thread.call(() -> {
            throw new AssertionError("broken");
        })).isInstanceOf(AssertionError.class);
    }
}
