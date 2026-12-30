package io.github.akulebyakin.qopt.boot3;

import io.github.akulebyakin.qopt.collector.BackgroundRuns;
import io.github.akulebyakin.qopt.collector.Collector;
import io.github.akulebyakin.qopt.collector.CollectorConfig;
import io.github.akulebyakin.qopt.collector.Once;
import io.github.akulebyakin.qopt.collector.Sampler;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import javax.sql.DataSource;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.util.ClassUtils;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Auto-configuration of the collector for Spring Boot 3 applications. Active only with {@code qopt.enabled=true}.
 * Delegates all work to {@code qopt-collector-core}; a misconfiguration is logged and leaves the application
 * running without collection (NFR6).
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "qopt", name = "enabled", havingValue = "true")
public class QoptAutoConfiguration {

    private static final Log LOG = LogFactory.getLog(QoptAutoConfiguration.class);

    /**
     * The collector, or a null bean if the configuration is invalid (collection is then off). The properties are bound
     * here rather than through {@code @EnableConfigurationProperties}, so that a malformed value (e.g.
     * {@code qopt.flush-interval=abc}) is caught instead of failing the application context.
     */
    @Bean(destroyMethod = "close")
    public Collector qoptCollector(Environment environment, BeanFactory beanFactory) {
        try {
            QoptProperties properties = Binder.get(environment)
                    .bind("qopt", QoptProperties.class).orElseGet(QoptProperties::new);
            List<String> packages = properties.getAppPackages();
            if (packages.isEmpty() && AutoConfigurationPackages.has(beanFactory)) {
                packages = AutoConfigurationPackages.get(beanFactory);
            }
            String appName = properties.getAppName() != null ? properties.getAppName()
                    : environment.getProperty("spring.application.name");
            String appVersion = properties.getAppVersion() != null ? properties.getAppVersion()
                    : environment.getProperty("spring.application.version");
            if (properties.getCollectorUrl() == null || properties.getCollectorUrl().isBlank()) {
                throw new IllegalArgumentException("qopt.collector-url must be set");
            }
            CollectorConfig config = new CollectorConfig(parseUrl(properties.getCollectorUrl()),
                    properties.getToken(), appName, packages, properties.getQueueCapacity(),
                    properties.getBatchSize(), properties.getFlushInterval(), properties.getConnectTimeout(),
                    properties.getRequestTimeout(), properties.getHeartbeatInterval(), properties.getSource(),
                    properties.getBackgroundSampleRate(), properties.isCountRows(), appVersion,
                    properties.getSampleRate(), properties.isRunOutcomes(),
                    properties.isListenerOutcomes());
            LOG.info("qopt collector enabled: " + config);
            return Collector.start(config);
        } catch (BindException e) {
            // the message of the cause may quote the value; only the property name is logged
            var property = e.getProperty();
            String name = String.valueOf(property != null ? property.getName() : e.getName());
            LOG.warn("qopt collector disabled: invalid value for property '" + name + "'");
            return null;
        } catch (RuntimeException e) {
            LOG.warn("qopt collector disabled because of invalid configuration: " + e.getMessage());
            return null;
        }
    }

    /** Parses the URL without echoing it in error messages (it might carry credentials). */
    private static URI parseUrl(String url) {
        try {
            return new URI(url.trim());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("qopt.collector-url is not a valid URI");
        }
    }

    @Bean
    @ConditionalOnMissingBean
    public Sampler qoptSampler() {
        return Sampler.ALWAYS;
    }

    /** Wraps every {@code DataSource} bean once; static so that it does not initialise the configuration early. */
    @Bean
    public static BeanPostProcessor qoptDataSourcePostProcessor(ObjectProvider<Collector> collector) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (!(bean instanceof DataSource dataSource) || Collector.isWrapped(dataSource)) {
                    return bean;
                }
                try {
                    if (DelegationChecks.delegatesToWrapped(dataSource)) {
                        // e.g. TransactionAwareDataSourceProxy or a routing DataSource over a wrapped pool:
                        // wrapping it as well would report every statement twice
                        return bean;
                    }
                    Collector c = collector.getIfAvailable();
                    return c == null ? bean : c.wrap(dataSource);
                } catch (RuntimeException e) {
                    LOG.warn("qopt collector could not wrap DataSource '" + beanName + "': " + e.getClass().getName());
                    return bean;
                }
            }
        };
    }

    /** Starts runs of background work (ADR 0086); applications may use it for work without a Spring annotation. */
    @Bean
    @ConditionalOnMissingBean
    public BackgroundRuns qoptBackgroundRuns(ObjectProvider<Collector> collector) {
        return new BackgroundRuns(new Once<>(collector::getIfAvailable));
    }

    /** Names the runs of jobs, listeners and asynchronous methods; off with {@code qopt.background-runs=false}. */
    @Bean
    @ConditionalOnProperty(prefix = "qopt", name = "background-runs", havingValue = "true", matchIfMissing = true)
    static QoptWorkPostProcessor qoptWorkPostProcessor(ObjectProvider<BackgroundRuns> runs) {
        return new QoptWorkPostProcessor(runs);
    }

    /** Passes these runs on to Spring task executors (ADR 0098). */
    @Bean
    @ConditionalOnProperty(prefix = "qopt", name = "background-runs", havingValue = "true", matchIfMissing = true)
    static QoptPoolPostProcessor qoptPoolPostProcessor(ObjectProvider<BackgroundRuns> runs) {
        return new QoptPoolPostProcessor(runs);
    }

    /** Warns at the start if there are Temporal workers but no {@code qopt-temporal} (ADR 0098). */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "io.temporal.worker.WorkerFactory")
    static class TemporalConfiguration {

        @Bean
        SmartInitializingSingleton qoptTemporalHint(ConfigurableListableBeanFactory beans) {
            return () -> {
                Class<?> workers = ClassUtils.resolveClassName("io.temporal.worker.WorkerFactory",
                        beans.getBeanClassLoader());
                if (beans.getBeanNamesForType(workers, true, false).length > 0
                        && !beans.containsBean("qoptTemporalInterceptor")) {
                    LOG.warn("qopt does not name the Temporal activities of this application:"
                            + " add the dependency qopt-temporal");
                }
            };
        }
    }

    /** Unread messages of the Kafka topics (ADR 0113); only with {@code qopt.listener-outcomes=true}. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.kafka.config.KafkaListenerEndpointRegistry")
    @ConditionalOnProperty(prefix = "qopt", name = "listener-outcomes", havingValue = "true")
    static class KafkaConfiguration {

        @Bean
        SmartInitializingSingleton qoptKafkaLag(ObjectProvider<Collector> collector,
                ObjectProvider<org.springframework.kafka.config.KafkaListenerEndpointRegistry> listeners) {
            return () -> {
                Collector target = collector.getIfAvailable();
                if (target != null) {
                    target.watchQueues(new KafkaLag(new Once<>(listeners::getIfAvailable)));
                }
            };
        }
    }

    /** The mapping report of JPA applications (ADR 0064); off with {@code qopt.mapping-report=false}. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "jakarta.persistence.EntityManagerFactory")
    @ConditionalOnProperty(prefix = "qopt", name = "mapping-report", havingValue = "true", matchIfMissing = true)
    static class MappingConfiguration {

        @Bean
        QoptMappingReporter qoptMappingReporter(ObjectProvider<Collector> collector,
                                                ObjectProvider<jakarta.persistence.EntityManagerFactory> factories,
                                                Environment environment, ApplicationContext context) {
            return new QoptMappingReporter(collector, factories, environment, context);
        }
    }

    /** Request id and endpoint for servlet applications; absent in non-web applications. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "jakarta.servlet.Filter")
    static class WebConfiguration {

        @Bean
        QoptRequestFilter qoptRequestFilter(Sampler sampler, ObjectProvider<Collector> collector) {
            return new QoptRequestFilter(sampler, new Once<>(collector::getIfAvailable));
        }

        @Configuration(proxyBeanMethods = false)
        @ConditionalOnClass(name = "org.springframework.web.servlet.HandlerInterceptor")
        static class MvcConfiguration {

            @Bean
            WebMvcConfigurer qoptRoutePatternConfigurer() {
                return new WebMvcConfigurer() {
                    @Override
                    public void addInterceptors(InterceptorRegistry registry) {
                        registry.addInterceptor(new QoptRouteInterceptor());
                    }
                };
            }
        }
    }
}
