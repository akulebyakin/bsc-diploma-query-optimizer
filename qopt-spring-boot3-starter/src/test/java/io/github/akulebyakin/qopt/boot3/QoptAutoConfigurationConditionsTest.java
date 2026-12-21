package io.github.akulebyakin.qopt.boot3;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.collector.Collector;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Conditions of the starter (issue #119): it is registered as an auto-configuration, it stays off unless
 * {@code qopt.enabled} is exactly "true" (any letter case), and the documented default is false. Without Docker.
 */
class QoptAutoConfigurationConditionsTest {

    private static final String[] REQUIRED = {
        "qopt.token=t", "qopt.collector-url=http://127.0.0.1:9", "qopt.app-packages=com.example"
    };

    private static DataSource stubDataSource() {
        return (DataSource) Proxy.newProxyInstance(QoptAutoConfigurationConditionsTest.class.getClassLoader(),
                new Class<?>[] {DataSource.class}, (p, m, a) -> switch (m.getName()) {
                    case "toString" -> "stub";
                    // identity semantics: with JPA on the test classpath Spring keys post-processors by bean
                    case "hashCode" -> System.identityHashCode(p);
                    case "equals" -> p == a[0];
                    default -> null;
                });
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(QoptAutoConfiguration.class))
            .withBean("dataSource", DataSource.class, QoptAutoConfigurationConditionsTest::stubDataSource)
            .withPropertyValues(REQUIRED);

    @Test
    void starterIsRegisteredAsAnAutoConfiguration() {
        List<String> candidates = new ArrayList<>();
        ImportCandidates.load(org.springframework.boot.autoconfigure.AutoConfiguration.class,
                getClass().getClassLoader()).forEach(candidates::add);
        assertThat(candidates).contains(QoptAutoConfiguration.class.getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "FALSE", "no", "0", "", "yes", "enabled"})
    void anythingButTrueKeepsTheStarterOff(String value) {
        runner.withPropertyValues("qopt.enabled=" + value).run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(Collector.class);
            assertThat(Collector.isWrapped(context.getBean(DataSource.class))).isFalse();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "TRUE", "True"})
    void trueInAnyLetterCaseTurnsItOn(String value) {
        runner.withPropertyValues("qopt.enabled=" + value).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(Collector.class);
            assertThat(Collector.isWrapped(context.getBean(DataSource.class))).isTrue();
        });
    }

    @Test
    void webApplicationWithoutTheSwitchGetsNoFilterAndNoInterceptor() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(QoptAutoConfiguration.class))
                .withPropertyValues(REQUIRED)
                .run(context -> assertThat(context).hasNotFailed()
                        .doesNotHaveBean(QoptRequestFilter.class).doesNotHaveBean(WebMvcConfigurer.class));
    }

    @Test
    void configurationMetadataDocumentsTheDefaultAsFalse() throws Exception {
        try (InputStream in = getClass().getResourceAsStream(
                "/META-INF/additional-spring-configuration-metadata.json")) {
            assertThat(in).isNotNull();
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("\\s+", "");
            assertThat(json).contains("{\"name\":\"qopt.enabled\",\"type\":\"java.lang.Boolean\",\"defaultValue\":false}");
        }
    }
}
