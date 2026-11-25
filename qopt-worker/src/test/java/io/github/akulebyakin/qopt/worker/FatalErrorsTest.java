package io.github.akulebyakin.qopt.worker;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FatalErrorsTest {

    @Test
    void onlyVirtualMachineErrorsOtherThanStackOverflowAreFatal() {
        assertThat(FatalErrors.isFatal(new OutOfMemoryError())).isTrue();
        assertThat(FatalErrors.isFatal(new InternalError())).isTrue();
        assertThat(FatalErrors.isFatal(new UnknownError())).isTrue();

        assertThat(FatalErrors.isFatal(new StackOverflowError())).isFalse();
        assertThat(FatalErrors.isFatal(new NoClassDefFoundError("x"))).isFalse();
        assertThat(FatalErrors.isFatal(new ExceptionInInitializerError("x"))).isFalse();
        assertThat(FatalErrors.isFatal(new AssertionError())).isFalse();
        assertThat(FatalErrors.isFatal(new IllegalStateException())).isFalse();
    }
}
