package io.github.akulebyakin.qopt.boot4;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.boot4.jpa.Owner;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.Fetch;
import io.github.akulebyakin.qopt.protocol.MappingReport.IdGeneration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** ADR 0064: the mapping report of a Spring Boot JPA application (H2, no Docker). */
class QoptMappingReporterTest {

    private static final String[] VALID = {
        "qopt.enabled=true", "qopt.token=t", "qopt.collector-url=http://127.0.0.1:9", "qopt.app-name=shop",
        "spring.datasource.url=jdbc:h2:mem:reporter;DB_CLOSE_DELAY=-1",
        "spring.jpa.properties.hibernate.jdbc.batch_size=25"
    };

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = Owner.class)
    static class Entities {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                    HibernateJpaAutoConfiguration.class, QoptAutoConfiguration.class))
            .withUserConfiguration(Entities.class);

    @Test
    void reportsEntitiesSettingsAndNoOpenInViewOutsideTheWeb() {
        runner.withPropertyValues(VALID).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(QoptMappingReporter.class);
            MappingReport report = context.getBean(QoptMappingReporter.class).report().orElseThrow();
            assertThat(report.appName()).isEqualTo("shop");
            assertThat(report.openInView()).isFalse();
            assertThat(report.settings()).containsEntry("hibernate.jdbc.batch_size", "25");
            assertThat(report.entities()).anySatisfy(e -> {
                assertThat(e.table()).isEqualTo("owners");
                assertThat(e.idGeneration()).isEqualTo(IdGeneration.IDENTITY);
            });
            assertThat(report.associations()).anySatisfy(a -> {
                assertThat(a.attribute()).isEqualTo("owner");
                assertThat(a.fetch()).isEqualTo(Fetch.EAGER);
            });
        });
    }

    @Test
    void detectsOpenInViewInAWebApplication() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                        HibernateJpaAutoConfiguration.class, WebMvcAutoConfiguration.class,
                        QoptAutoConfiguration.class))
                .withUserConfiguration(Entities.class)
                .withPropertyValues(VALID)
                .run(context -> {
                    QoptMappingReporter reporter = context.getBean(QoptMappingReporter.class);
                    assertThat(reporter.openInView()).isTrue();
                });
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                        HibernateJpaAutoConfiguration.class, WebMvcAutoConfiguration.class,
                        QoptAutoConfiguration.class))
                .withUserConfiguration(Entities.class)
                .withPropertyValues(VALID)
                .withPropertyValues("spring.jpa.open-in-view=false")
                .run(context -> assertThat(context.getBean(QoptMappingReporter.class).openInView()).isFalse());
    }

    @Test
    void canBeSwitchedOffAndIsAbsentWithoutJpa() {
        runner.withPropertyValues(VALID).withPropertyValues("qopt.mapping-report=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(QoptMappingReporter.class));
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(QoptAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("jakarta.persistence"))
                .withPropertyValues(VALID)
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(QoptMappingReporter.class));
    }

    @Test
    void noReportWithoutEntityManagerFactory() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(QoptAutoConfiguration.class))
                .withPropertyValues(VALID)
                .run(context -> assertThat(context.getBean(QoptMappingReporter.class).report()).isEmpty());
    }
}
