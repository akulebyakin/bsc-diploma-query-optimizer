package io.github.akulebyakin.qopt.boot3;

import io.github.akulebyakin.qopt.collector.Collector;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;
import org.springframework.util.ClassUtils;

/**
 * Detects Spring {@code DataSource} decorators whose target is already wrapped by the collector. {@code isWrapperFor}
 * does not reveal this, so the delegation chain is followed explicitly. Spring JDBC is optional: without it nothing is
 * a decorator.
 */
final class DelegationChecks {

    private static final boolean SPRING_JDBC_PRESENT = ClassUtils.isPresent(
            "org.springframework.jdbc.datasource.DelegatingDataSource", DelegationChecks.class.getClassLoader());

    private DelegationChecks() {
    }

    static boolean delegatesToWrapped(DataSource dataSource) {
        return SPRING_JDBC_PRESENT && SpringJdbc.delegatesToWrapped(dataSource, 0);
    }

    /** Separate class so that Spring JDBC types are loaded only when present. */
    private static final class SpringJdbc {

        private static final int MAX_DEPTH = 16;

        static boolean delegatesToWrapped(DataSource dataSource, int depth) {
            if (dataSource == null || depth > MAX_DEPTH) {
                return false;
            }
            if (depth > 0 && Collector.isWrapped(dataSource)) {
                return true;
            }
            if (dataSource instanceof DelegatingDataSource delegating) {
                return delegatesToWrapped(delegating.getTargetDataSource(), depth + 1);
            }
            if (dataSource instanceof AbstractRoutingDataSource routing) {
                Map<Object, DataSource> targets;
                try {
                    targets = routing.getResolvedDataSources();
                } catch (IllegalStateException notInitialized) {
                    return false;
                }
                for (DataSource target : targets.values()) {
                    if (delegatesToWrapped(target, depth + 1)) {
                        return true;
                    }
                }
                return delegatesToWrapped(routing.getResolvedDefaultDataSource(), depth + 1);
            }
            return false;
        }
    }
}
