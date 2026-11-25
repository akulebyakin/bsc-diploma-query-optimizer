package io.github.akulebyakin.qopt.commons.observability;

import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.ClassUtils;

/**
 * Shared logging and tracing defaults of the services (ADR 0023): ECS JSON on the console and every request traced.
 * The defaults are added as the property source with the lowest precedence, so a service's {@code application.yml}
 * or an environment variable still overrides each of them.
 *
 * <p>Active only in an application that has Micrometer Tracing on its class path (the services add it together with
 * this module) and does not set {@value #ENABLED_PROPERTY} to {@code false}. Applications that use this module only
 * for its contracts ({@code qopt-platform} until B11, the tests of {@code qopt-migrate}) keep their log format.
 */
public class ObservabilityEnvironmentPostProcessor implements EnvironmentPostProcessor {

    /** Switch for the shared observability set-up; default {@code true}. */
    public static final String ENABLED_PROPERTY = "qopt.observability.enabled";

    /** Name of the property source with the defaults. */
    public static final String PROPERTY_SOURCE_NAME = "qoptObservabilityDefaults";

    static final String TRACER_CLASS = "io.micrometer.tracing.Tracer";

    /** Default values; each can be overridden by the service. */
    static final Map<String, Object> DEFAULTS = Map.of(
            "logging.structured.format.console", "ecs",
            // 100% sampling: the trace ID is the correlation ID of every log line, not a sample (ADR 0023)
            "management.tracing.sampling.probability", "1.0");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        ClassLoader classLoader = application == null ? null : application.getClassLoader();
        if (!ClassUtils.isPresent(TRACER_CLASS, classLoader)) {
            return;
        }
        if (!environment.getProperty(ENABLED_PROPERTY, Boolean.class, Boolean.TRUE)) {
            return;
        }
        environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, DEFAULTS));
    }
}
