package io.github.akulebyakin.qopt.worker.maintenance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Refreshes the materialized view {@code mv_endpoint_daily_stats} (V11) on a schedule (default every 15 minutes,
 * {@code qopt.maintenance.endpoint-stats-refresh-interval}; off with
 * {@code qopt.maintenance.endpoint-stats-refresh-enabled=false}). {@code REFRESH MATERIALIZED VIEW CONCURRENTLY}
 * does not block readers. How the view is refreshed, and with which account, is {@link EndpointStatsRefresh}'s
 * business.
 */
@Component
@ConditionalOnProperty(name = "qopt.maintenance.endpoint-stats-refresh-enabled", havingValue = "true",
        matchIfMissing = true)
public class EndpointStatsRefresher {

    private static final Logger log = LoggerFactory.getLogger(EndpointStatsRefresher.class);

    private final EndpointStatsRefresh refresh;

    public EndpointStatsRefresher(EndpointStatsRefresh refresh) {
        this.refresh = refresh;
    }

    @Scheduled(fixedDelayString = "${qopt.maintenance.endpoint-stats-refresh-interval:15m}",
            initialDelayString = "${qopt.maintenance.endpoint-stats-refresh-interval:15m}")
    public void refresh() {
        long started = System.nanoTime();
        refresh.refresh();
        log.info("mv_endpoint_daily_stats refreshed in {} ms", (System.nanoTime() - started) / 1_000_000);
    }
}
