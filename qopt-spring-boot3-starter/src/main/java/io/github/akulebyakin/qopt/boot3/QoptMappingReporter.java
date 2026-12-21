package io.github.akulebyakin.qopt.boot3;

import io.github.akulebyakin.qopt.collector.Collector;
import io.github.akulebyakin.qopt.collector.MappingScanner;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.Optional;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.Environment;
import org.springframework.util.ClassUtils;

/**
 * Sends the mapping report once the application is ready (ADR 0059): the entities of every JPA
 * {@code EntityManagerFactory}, selected Hibernate settings, and whether Open Session in View is on. Any failure is
 * counted by the collector and leaves the application running (NFR6).
 */
class QoptMappingReporter implements ApplicationListener<ApplicationReadyEvent> {

    private static final Log LOG = LogFactory.getLog(QoptMappingReporter.class);

    static final String OPEN_IN_VIEW_INTERCEPTOR =
            "org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor";

    private final ObjectProvider<Collector> collector;
    private final ObjectProvider<EntityManagerFactory> factories;
    private final Environment environment;
    private final ApplicationContext context;

    QoptMappingReporter(ObjectProvider<Collector> collector, ObjectProvider<EntityManagerFactory> factories,
                        Environment environment, ApplicationContext context) {
        this.collector = collector;
        this.factories = factories;
        this.environment = environment;
        this.context = context;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (event.getApplicationContext() != context) {
            return; // a child context is ready, not this one
        }
        Collector c = collector.getIfAvailable();
        if (c == null) {
            return;
        }
        try {
            report().ifPresent(c::reportMapping);
        } catch (RuntimeException e) {
            LOG.warn("qopt mapping report not sent: " + e.getClass().getName());
        }
    }

    /** The report of this context, or empty if it has no entities. */
    Optional<MappingReport> report() {
        List<EntityManagerFactory> all = factories.orderedStream().toList();
        if (all.isEmpty()) {
            return Optional.empty();
        }
        String appName = environment.getProperty("qopt.app-name");
        if (appName == null) {
            appName = environment.getProperty("spring.application.name");
        }
        return MappingScanner.scan(all, appName, openInView());
    }

    /** True if Spring registered the interceptor that keeps the persistence context open while views render. */
    boolean openInView() {
        ClassLoader loader = context.getClassLoader();
        if (!ClassUtils.isPresent(OPEN_IN_VIEW_INTERCEPTOR, loader)) {
            return false;
        }
        Class<?> interceptor = ClassUtils.resolveClassName(OPEN_IN_VIEW_INTERCEPTOR, loader);
        return context.getBeanNamesForType(interceptor, false, false).length > 0;
    }
}
