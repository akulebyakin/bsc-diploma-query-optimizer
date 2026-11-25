package io.github.akulebyakin.qopt.commons.observability;

import io.micrometer.tracing.Tracer;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * Shared observability beans of the services (ADR 0023). The logging and sampling defaults come from
 * {@link ObservabilityEnvironmentPostProcessor}; the tracer itself comes from Spring Boot's Micrometer Tracing
 * auto-configuration with the OpenTelemetry bridge, which the service adds as a dependency.
 */
@AutoConfiguration
@ConditionalOnClass(Tracer.class)
@ConditionalOnProperty(name = ObservabilityEnvironmentPostProcessor.ENABLED_PROPERTY, havingValue = "true",
        matchIfMissing = true)
public class ObservabilityAutoConfiguration {

    /**
     * Order of the trace ID filter: after Spring Boot's {@code ServerHttpObservationFilter}
     * ({@code HIGHEST_PRECEDENCE + 1}), which starts the span, and before Spring Security ({@code -100}).
     */
    public static final int TRACE_ID_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnMissingBean(name = "traceIdResponseHeaderFilter")
    FilterRegistrationBean<TraceIdResponseHeaderFilter> traceIdResponseHeaderFilter(ObjectProvider<Tracer> tracer) {
        FilterRegistrationBean<TraceIdResponseHeaderFilter> registration =
                new FilterRegistrationBean<>(new TraceIdResponseHeaderFilter(tracer));
        registration.setOrder(TRACE_ID_FILTER_ORDER);
        return registration;
    }
}
