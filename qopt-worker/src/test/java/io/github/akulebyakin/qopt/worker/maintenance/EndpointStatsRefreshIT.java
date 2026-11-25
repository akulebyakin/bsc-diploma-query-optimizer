package io.github.akulebyakin.qopt.worker.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.testsupport.TestBatches;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;

/**
 * The worker refreshes {@code mv_endpoint_daily_stats} as {@code qopt_worker} through
 * {@code refresh_endpoint_daily_stats()} (V15), without the owner's password, and may not refresh the view directly.
 */
class EndpointStatsRefreshIT extends AbstractWorkerIT {

    @Test
    void refreshesTheViewWithTheWorkerRole() {
        long project = fixtures.project("stats");
        fixtures.batch(project, TestBatches.twoStatements());

        // the scheduled job is off in the test configuration; the refresh runs on the worker's own connection
        EndpointStatsRefresh refresh = new EndpointStatsRefresh(jdbc);
        refresh.refresh();   // first refresh: the view was created WITH NO DATA
        refresh.refresh();   // then a concurrent one

        assertThat(jdbc.queryForObject("SELECT current_user", String.class)).isEqualTo(DB_WORKER_USER);
        // the view is a read model of qopt-api; the worker refreshes it but may not read it
        assertThat(adminJdbc.queryForObject("SELECT sum(statements) FROM mv_endpoint_daily_stats", Long.class))
                .isEqualTo(adminJdbc.queryForObject("SELECT count(*) FROM statement_event", Long.class));
    }

    @Test
    void workerRoleCannotRefreshTheViewDirectly() {
        assertThatThrownBy(() -> jdbc.execute("REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats"))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageMatching("(?s).*(must be owner|permission denied).*");
    }
}
