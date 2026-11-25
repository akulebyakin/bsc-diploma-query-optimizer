package io.github.akulebyakin.qopt.ingest.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

class IngestPropertiesTest {

    @Configuration
    @EnableConfigurationProperties(IngestProperties.class)
    static class Props {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(Props.class);

    @Test
    void defaults() {
        runner.run(context -> {
            IngestProperties p = context.getBean(IngestProperties.class);
            assertThat(p.maxBodySize()).isEqualTo(DataSize.ofMegabytes(8));
            assertThat(p.maxStatements()).isEqualTo(5000);
            assertThat(p.keyCache().ttl()).isEqualTo(Duration.ofMinutes(10));
            assertThat(p.topics().partitions()).isEqualTo(1);
            assertThat(p.topics().replicas()).isEqualTo(1);
        });
    }

    @Test
    void valuesFromTheEnvironment() {
        runner.withPropertyValues("qopt.ingest.max-body-size=1MB", "qopt.ingest.max-statements=10",
                "qopt.ingest.key-cache.ttl=30s", "qopt.ingest.topics.partitions=3").run(context -> {
                    IngestProperties p = context.getBean(IngestProperties.class);
                    assertThat(p.maxBodySize()).isEqualTo(DataSize.ofMegabytes(1));
                    assertThat(p.maxStatements()).isEqualTo(10);
                    assertThat(p.keyCache().ttl()).isEqualTo(Duration.ofSeconds(30));
                    assertThat(p.topics().partitions()).isEqualTo(3);
                });
    }

    @Test
    void invalidValuesStopTheStart() {
        for (String invalid : new String[] {"qopt.ingest.max-statements=0", "qopt.ingest.max-body-size=0B",
                "qopt.ingest.max-body-size=3GB", "qopt.ingest.key-cache.ttl=0s", "qopt.ingest.key-cache.ttl=-1s",
                "qopt.ingest.topics.partitions=0", "qopt.ingest.topics.replicas=0"}) {
            runner.withPropertyValues(invalid).run(context -> assertThat(context).as(invalid).hasFailed());
        }
    }
}
