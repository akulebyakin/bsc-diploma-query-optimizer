package io.github.akulebyakin.qopt.worker.maintenance;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The refresh job is scheduled with the configured interval and can be switched off. No database needed. */
// "test-only" below is a test-only value, not a real credential
class EndpointStatsRefresherTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingConfig.class, EndpointStatsRefresh.class, EndpointStatsRefresher.class)
            .withPropertyValues("spring.datasource.url=jdbc:postgresql://localhost:1/none",
                    "spring.flyway.user=app_admin", "spring.flyway.password=test-only");

    @Test
    void scheduledWithTheSimpleDurationFormat() {
        runner.withPropertyValues("qopt.maintenance.endpoint-stats-refresh-interval=15m")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(EndpointStatsRefresher.class));
    }

    @Test
    void canBeSwitchedOff() {
        runner.withPropertyValues("qopt.maintenance.endpoint-stats-refresh-enabled=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(EndpointStatsRefresher.class));
    }
}
