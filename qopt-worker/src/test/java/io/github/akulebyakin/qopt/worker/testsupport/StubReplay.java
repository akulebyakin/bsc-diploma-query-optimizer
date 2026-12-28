package io.github.akulebyakin.qopt.worker.testsupport;

import java.util.concurrent.atomic.AtomicInteger;

import io.github.akulebyakin.qopt.worker.verification.ReplayRunner;
import io.github.akulebyakin.qopt.worker.verification.VerificationResults;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Replaces the container replay with a replay-shaped result (IMPROVES) for tests of the job lifecycle around it; the
 * real replay is checked by {@code VerificationWorkflowIT}. Counts its calls.
 */
@TestConfiguration(proxyBeanMethods = false)
public class StubReplay {

    public static final AtomicInteger CALLS = new AtomicInteger();

    @Bean
    @Primary
    ReplayRunner stubReplayRunner() {
        return (spec, file, progress) -> {
            CALLS.incrementAndGet();
            return VerificationResults.improves();
        };
    }
}
