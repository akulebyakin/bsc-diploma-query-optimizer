package io.github.akulebyakin.qopt.platform.maintenance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Refreshes the materialized view {@code mv_endpoint_daily_stats} (V11) on a schedule (default every 15 minutes,
 * {@code qopt.maintenance.endpoint-stats-refresh-interval}; off with
 * {@code qopt.maintenance.endpoint-stats-refresh-enabled=false}). {@code REFRESH MATERIALIZED VIEW CONCURRENTLY}
 * does not block readers; the very first refresh of the view, created {@code WITH NO DATA}, is a plain one. Only the owner of a materialized view may refresh it, so this job connects as
 * {@code app_admin} with the migration credentials ({@code spring.flyway.user} / {@code password}), opening one
 * short connection per refresh; the application account {@code qopt_app} keeps no such right
 * (docs/database/security.md section 1).
 */
@Component
@ConditionalOnProperty(name = "qopt.maintenance.endpoint-stats-refresh-enabled", havingValue = "true",
        matchIfMissing = true)
public class EndpointStatsRefresher {

    private static final Logger log = LoggerFactory.getLogger(EndpointStatsRefresher.class);

    private final JdbcTemplate owner;

    public EndpointStatsRefresher(Environment environment) {
        this.owner = new JdbcTemplate(new DriverManagerDataSource(
                environment.getRequiredProperty("spring.datasource.url"),
                environment.getRequiredProperty("spring.flyway.user"),
                environment.getRequiredProperty("spring.flyway.password")));
    }

    @Scheduled(fixedDelayString = "${qopt.maintenance.endpoint-stats-refresh-interval:15m}",
            initialDelayString = "${qopt.maintenance.endpoint-stats-refresh-interval:15m}")
    public void refresh() {
        long started = System.nanoTime();
        // created WITH NO DATA (V11); CONCURRENTLY needs a populated view, so the first refresh is a plain one
        Boolean populated = owner.queryForObject(
                "SELECT relispopulated FROM pg_class WHERE oid = 'mv_endpoint_daily_stats'::regclass", Boolean.class);
        owner.execute(Boolean.TRUE.equals(populated)
                ? "REFRESH MATERIALIZED VIEW CONCURRENTLY mv_endpoint_daily_stats"
                : "REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats");
        log.info("mv_endpoint_daily_stats refreshed in {} ms", (System.nanoTime() - started) / 1_000_000);
    }
}
