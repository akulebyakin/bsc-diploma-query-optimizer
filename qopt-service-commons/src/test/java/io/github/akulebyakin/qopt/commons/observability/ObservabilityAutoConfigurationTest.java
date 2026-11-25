package io.github.akulebyakin.qopt.commons.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.tracing.Tracer;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;

class ObservabilityAutoConfigurationTest {

    private final WebApplicationContextRunner web = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ObservabilityAutoConfiguration.class));

    @Test
    void servletApplicationGetsTheTraceIdFilterAfterTheObservationFilterAndBeforeSecurity() {
        web.run(context -> {
            assertThat(context).hasBean("traceIdResponseHeaderFilter");
            FilterRegistrationBean<?> registration =
                    context.getBean("traceIdResponseHeaderFilter", FilterRegistrationBean.class);
            assertThat(registration.getFilter()).isInstanceOf(TraceIdResponseHeaderFilter.class);
            assertThat(registration.getOrder()).isGreaterThan(Integer.MIN_VALUE + 1).isLessThan(-100);
        });
    }

    @Test
    void switchedOffByProperty() {
        web.withPropertyValues("qopt.observability.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean("traceIdResponseHeaderFilter"));
    }

    @Test
    void notActiveWithoutMicrometerTracing() {
        web.withClassLoader(new FilteredClassLoader(Tracer.class))
                .run(context -> assertThat(context).doesNotHaveBean("traceIdResponseHeaderFilter"));
    }

    @Test
    void noFilterOutsideAServletApplication() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ObservabilityAutoConfiguration.class))
                .run(context -> assertThat(context).doesNotHaveBean("traceIdResponseHeaderFilter"));
    }
}
