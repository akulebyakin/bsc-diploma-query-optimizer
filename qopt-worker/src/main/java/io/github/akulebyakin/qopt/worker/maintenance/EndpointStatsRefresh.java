package io.github.akulebyakin.qopt.worker.maintenance;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The one place that knows how {@code mv_endpoint_daily_stats} (V11) is refreshed. Only the owner of a materialized
 * view may refresh it; the {@code SECURITY DEFINER} function {@code refresh_endpoint_daily_stats()} (V15) runs with the
 * rights of the owner {@code app_admin} and is executable by {@code svc_worker} only, so the worker refreshes the view
 * on its own connection ({@code qopt_worker}) and never holds the {@code app_admin} password (ADR 0017). The function
 * does a plain refresh while the view is still empty (created {@code WITH NO DATA}) and a concurrent one afterwards.
 */
@Component
@ConditionalOnProperty(name = "qopt.maintenance.endpoint-stats-refresh-enabled", havingValue = "true",
        matchIfMissing = true)
public class EndpointStatsRefresh {

    private final JdbcTemplate jdbc;

    public EndpointStatsRefresh(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Refreshes the view through {@code refresh_endpoint_daily_stats()}. */
    public void refresh() {
        jdbc.execute("SELECT refresh_endpoint_daily_stats()");
    }
}
