package io.github.akulebyakin.qopt.worker.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

/** The refresh job is scheduled with the configured interval, can be switched off and calls the V15 function. */
class EndpointStatsRefresherTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withUserConfiguration(SchedulingConfig.class, EndpointStatsRefresh.class, EndpointStatsRefresher.class);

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

    @Test
    void refreshCallsTheSecurityDefinerFunction() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        new EndpointStatsRefresh(jdbc).refresh();
        verify(jdbc).execute("SELECT refresh_endpoint_daily_stats()");
    }
}
