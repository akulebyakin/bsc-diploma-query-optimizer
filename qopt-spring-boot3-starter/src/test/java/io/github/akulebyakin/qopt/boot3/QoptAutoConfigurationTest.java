package io.github.akulebyakin.qopt.boot3;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.collector.Collector;
import io.github.akulebyakin.qopt.collector.Sampler;
import java.lang.reflect.Proxy;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Auto-configuration wiring without Docker: conditions, DataSource wrapping, fail-open on bad configuration. */
class QoptAutoConfigurationTest {

    private static final String[] VALID = {
        "qopt.enabled=true", "qopt.token=t", "qopt.collector-url=http://127.0.0.1:9", "qopt.app-packages=com.example"
    };

    private static DataSource stubDataSource() {
        return (DataSource) Proxy.newProxyInstance(QoptAutoConfigurationTest.class.getClassLoader(),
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
            .withBean("dataSource", DataSource.class, QoptAutoConfigurationTest::stubDataSource);

    @Test
    void disabledByDefault() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(Collector.class);
            assertThat(Collector.isWrapped(context.getBean(DataSource.class))).isFalse();
        });
    }

    @Test
    void nonWebApplicationGetsWrappedDataSourceAndNoWebBeans() {
        runner.withPropertyValues(VALID).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(Collector.class).hasSingleBean(Sampler.class)
                    .doesNotHaveBean(QoptRequestFilter.class).doesNotHaveBean(WebMvcConfigurer.class);
            assertThat(Collector.isWrapped(context.getBean(DataSource.class))).isTrue();
        });
    }

    @Test
    void nonWebApplicationStartsWithoutServletAndMvcClasses() {
        runner.withPropertyValues(VALID)
                .withClassLoader(new FilteredClassLoader("jakarta.servlet", "org.springframework.web"))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(Collector.class);
                    assertThat(Collector.isWrapped(context.getBean(DataSource.class))).isTrue();
                });
    }

    @Test
    void servletApplicationGetsFilterAndRouteInterceptor() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(QoptAutoConfiguration.class))
                .withPropertyValues(VALID)
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(QoptRequestFilter.class).hasSingleBean(WebMvcConfigurer.class));
    }

    @Test
    void invalidConfigurationLeavesApplicationRunningWithoutCollection() {
        runner.withPropertyValues("qopt.enabled=true", "qopt.collector-url=ftp://nowhere").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBeanProvider(Collector.class).getIfAvailable()).isNull();
            assertThat(Collector.isWrapped(context.getBean(DataSource.class))).isFalse();
        });
    }

    @Test
    void malformedTypedPropertiesLeaveApplicationRunningWithoutCollection() {
        for (String bad : new String[] {"qopt.flush-interval=abc", "qopt.queue-capacity=abc", "qopt.batch-size=-1"}) {
            runner.withPropertyValues(VALID).withPropertyValues(bad).run(context -> {
                assertThat(context).as(bad).hasNotFailed();
                assertThat(context.getBeanProvider(Collector.class).getIfAvailable()).as(bad).isNull();
                assertThat(Collector.isWrapped(context.getBean(DataSource.class))).as(bad).isFalse();
            });
        }
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void theVersionComesFromQoptOrFromTheApplication(CapturedOutput output) {
        runner.withPropertyValues(VALID).withPropertyValues("spring.application.version=1.4.0")
                .run(context -> assertThat(output).contains("appVersion=1.4.0]"));
        runner.withPropertyValues(VALID).withPropertyValues("spring.application.version=1.4.0",
                "qopt.app-version=9f1c2ab").run(context -> assertThat(output).contains("appVersion=9f1c2ab]"));
    }

    @Test
    void missingTokenOrUrlWithCredentialsLeavesApplicationRunningWithoutCollection() {
        runner.withPropertyValues("qopt.enabled=true", "qopt.collector-url=http://127.0.0.1:9").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBeanProvider(Collector.class).getIfAvailable()).isNull();
        });
        runner.withPropertyValues("qopt.enabled=true", "qopt.token=t",
                "qopt.collector-url=http://user:pw@127.0.0.1:9").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeanProvider(Collector.class).getIfAvailable()).isNull();
                });
    }

    @Test
    void decoratorOverAWrappedDataSourceIsNotWrappedAgain() {
        runner.withPropertyValues(VALID).withUserConfiguration(DecoratorConfiguration.class).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(Collector.isWrapped(context.getBean("dataSource", DataSource.class))).isTrue();
            assertThat(Collector.isWrapped(context.getBean("transactionAware", DataSource.class))).isFalse();
            assertThat(Collector.isWrapped(context.getBean("routing", DataSource.class))).isFalse();
            // a decorator over a DataSource that is not a bean (and so not wrapped) is wrapped itself
            assertThat(Collector.isWrapped(context.getBean("standalone", DataSource.class))).isTrue();
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class DecoratorConfiguration {

        @Bean
        DataSource transactionAware(@Qualifier("dataSource") DataSource dataSource) {
            return new TransactionAwareDataSourceProxy(dataSource);
        }

        @Bean
        DataSource routing(@Qualifier("dataSource") DataSource dataSource) {
            AbstractRoutingDataSource routing = new AbstractRoutingDataSource() {
                @Override
                protected Object determineCurrentLookupKey() {
                    return "main";
                }
            };
            routing.setTargetDataSources(Map.of("main", dataSource));
            return routing;
        }

        @Bean
        DataSource standalone() {
            return new TransactionAwareDataSourceProxy(stubDataSource());
        }
    }

    @Test
    void neverWrapsTwice() {
        runner.withPropertyValues(VALID)
                .run(context -> {
                    Collector collector = context.getBean(Collector.class);
                    DataSource once = context.getBean("dataSource", DataSource.class);
                    assertThat(Collector.isWrapped(once)).isTrue();
                    assertThat(collector.wrap(once)).isSameAs(once);
                    Object again = context.getBean("qoptDataSourcePostProcessor", BeanPostProcessor.class)
                            .postProcessAfterInitialization(once, "dataSource");
                    assertThat(again).isSameAs(once);
                });
    }

    @Test
    void sampleRateIsReadAndAWrongOneTurnsCollectionOff() {
        runner.withPropertyValues(VALID).withPropertyValues("qopt.sample-rate=0")
                .run(context -> assertThat(context.getBean(Collector.class).samplesRequest()).isFalse());
        runner.withPropertyValues(VALID)
                .run(context -> assertThat(context.getBean(Collector.class).samplesRequest()).isTrue());
        runner.withPropertyValues(VALID).withPropertyValues("qopt.sample-rate=1.5")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeanProvider(Collector.class).getIfAvailable()).isNull();
                });
    }

    @Test
    void userSamplerReplacesTheDefault() {
        Sampler none = (method, uri) -> false;
        runner.withPropertyValues(VALID).withBean(Sampler.class, () -> none)
                .run(context -> assertThat(context.getBean(Sampler.class)).isSameAs(none));
    }
}
