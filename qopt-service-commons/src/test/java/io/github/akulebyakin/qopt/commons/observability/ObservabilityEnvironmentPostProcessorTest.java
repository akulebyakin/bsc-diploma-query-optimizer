package io.github.akulebyakin.qopt.commons.observability;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import io.micrometer.tracing.Tracer;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.DefaultResourceLoader;

class ObservabilityEnvironmentPostProcessorTest {

    private final ObservabilityEnvironmentPostProcessor processor = new ObservabilityEnvironmentPostProcessor();

    @Test
    void addsEcsLoggingAndFullSamplingAsDefaults() {
        StandardEnvironment environment = new StandardEnvironment();

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("logging.structured.format.console")).isEqualTo("ecs");
        assertThat(environment.getProperty("management.tracing.sampling.probability")).isEqualTo("1.0");
    }

    @Test
    void theServiceOverridesEveryDefault() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("service",
                Map.of("logging.structured.format.console", "logstash")));

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("logging.structured.format.console")).isEqualTo("logstash");
        assertThat(environment.getPropertySources().stream().reduce((first, second) -> second).orElseThrow().getName())
                .isEqualTo(ObservabilityEnvironmentPostProcessor.PROPERTY_SOURCE_NAME);
    }

    @Test
    void switchedOffByProperty() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("service",
                Map.of(ObservabilityEnvironmentPostProcessor.ENABLED_PROPERTY, "false")));

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getPropertySources().contains(ObservabilityEnvironmentPostProcessor.PROPERTY_SOURCE_NAME))
                .isFalse();
    }

    @Test
    void applicationsWithoutMicrometerTracingKeepTheirLogFormat() {
        StandardEnvironment environment = new StandardEnvironment();
        SpringApplication application =
                new SpringApplication(new DefaultResourceLoader(new FilteredClassLoader(Tracer.class)));

        processor.postProcessEnvironment(environment, application);

        assertThat(environment.getProperty("logging.structured.format.console")).isNull();
    }
}
