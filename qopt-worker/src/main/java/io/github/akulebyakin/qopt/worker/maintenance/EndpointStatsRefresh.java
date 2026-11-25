package io.github.akulebyakin.qopt.worker.maintenance;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;

/**
 * The one place that knows how {@code mv_endpoint_daily_stats} (V11) is refreshed.
 *
 * <p><b>Interim (until step B3 is merged).</b> Only the owner of a materialized view may refresh it, so this class
 * opens one short connection per refresh as {@code app_admin} with {@code qopt.maintenance.owner-user} /
 * {@code owner-password} (the worker's {@code qopt-worker.yml} maps them to {@code QOPT_DB_ADMIN_USER} /
 * {@code QOPT_DB_ADMIN_PASSWORD}; without them it falls back to {@code spring.flyway.user} / {@code password}, as the
 * platform configures them). B3 adds the {@code SECURITY DEFINER} function {@code refresh_endpoint_daily_stats()},
 * executable by {@code svc_worker}; then the body of {@link #refresh()} becomes
 * {@code jdbc.execute("SELECT refresh_endpoint_daily_stats()")} on the worker's own data source and the
 * {@code app_admin} credentials leave the worker (ADR 0017).
 */
@Component
@ConditionalOnProperty(name = "qopt.maintenance.endpoint-stats-refresh-enabled", havingValue = "true",
        matchIfMissing = true)
public class EndpointStatsRefresh {

    private final JdbcTemplate owner;

    public EndpointStatsRefresh(Environment environment) {
        this.owner = new JdbcTemplate(new DriverManagerDataSource(
                environment.getRequiredProperty("spring.datasource.url"),
                environment.resolveRequiredPlaceholders("${qopt.maintenance.owner-user:${spring.flyway.user}}"),
                environment.resolveRequiredPlaceholders(
                        "${qopt.maintenance.owner-password:${spring.flyway.password}}")));
    }

    /** Refreshes the view; the first refresh of the view, created {@code WITH NO DATA}, is a plain one. */
    public void refresh() {
        // created WITH NO DATA (V11); CONCURRENTLY needs a populated view, so the first refresh is a plain one
        Boolean populated = owner.queryForObject(
                "SELECT relispopulated FROM pg_class WHERE oid = 'mv_endpoint_daily_stats'::regclass", Boolean.class);
        owner.execute(Boolean.TRUE.equals(populated)
                ? "REFRESH MATERIALIZED VIEW CONCURRENTLY mv_endpoint_daily_stats"
                : "REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats");
    }
}
