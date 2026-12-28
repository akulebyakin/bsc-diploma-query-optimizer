package io.github.akulebyakin.qopt.temporal;

import io.github.akulebyakin.qopt.collector.BackgroundRuns;
import io.temporal.common.interceptors.WorkerInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the interceptor next to a collector starter and adds it to the workers of the Temporal Spring Boot starter;
 * an application that builds its {@code WorkerFactory} itself calls {@link QoptTemporalInterceptor#addTo}.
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

    @Bean
    QoptTemporalCheck qoptTemporalCheck(ConfigurableListableBeanFactory beans) {
        return new QoptTemporalCheck(beans);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "io.temporal.spring.boot.TemporalOptionsCustomizer")
    static class StarterConfiguration {

        @Bean
        static QoptWorkerFactoryCustomizer qoptWorkerFactoryCustomizer(
                ObjectProvider<QoptTemporalInterceptor> interceptor) {
            return new QoptWorkerFactoryCustomizer(interceptor);
        }
    }
}
