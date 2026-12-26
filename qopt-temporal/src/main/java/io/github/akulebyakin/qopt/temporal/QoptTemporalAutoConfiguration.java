package io.github.akulebyakin.qopt.temporal;

import io.github.akulebyakin.qopt.collector.BackgroundRuns;
import io.temporal.common.interceptors.WorkerInterceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Registers the interceptor next to a collector starter. The Spring Boot integration of Temporal adds every
 * {@code WorkerInterceptor} bean to its workers; an application that builds its {@code WorkerFactory} itself calls
 * {@link QoptTemporalInterceptor#addTo}.
 */
@AutoConfiguration(afterName = {"io.github.akulebyakin.qopt.boot3.QoptAutoConfiguration",
        "io.github.akulebyakin.qopt.boot4.QoptAutoConfiguration"},
        beforeName = "io.temporal.spring.boot.autoconfigure.RootNamespaceAutoConfiguration")
@ConditionalOnClass(WorkerInterceptor.class)
@ConditionalOnBean(BackgroundRuns.class)
public class QoptTemporalAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public QoptTemporalInterceptor qoptTemporalInterceptor(BackgroundRuns runs) {
        return new QoptTemporalInterceptor(runs);
    }
}
