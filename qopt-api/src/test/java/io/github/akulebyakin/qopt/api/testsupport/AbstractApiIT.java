package io.github.akulebyakin.qopt.api.testsupport;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base of the integration tests: the whole service on a random port (management port random too) against the
 * migrated {@link ApiDatabase}, with tracing and metrics on as in production, MockMvc through the real filter chain and
 * the {@link StatementCounter}. All subclasses share one application context.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@AutoConfigureMockMvc
@AutoConfigureTracing
@AutoConfigureMetrics
@Import(StatementCountingConfig.class)
public abstract class AbstractApiIT {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected StatementCounter statements;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", ApiDatabase::jdbcUrl);
        registry.add("spring.datasource.username", () -> ApiDatabase.API_USER);
        registry.add("spring.datasource.password", () -> ApiDatabase.API_PASSWORD);
    }
}
