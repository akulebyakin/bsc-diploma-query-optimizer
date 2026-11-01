package io.github.akulebyakin.qopt.boot3;

import io.github.akulebyakin.qopt.collector.Collector;
import io.github.akulebyakin.qopt.collector.CollectorConfig;
import io.github.akulebyakin.qopt.collector.Sampler;
import java.net.URI;
import java.util.List;
import javax.sql.DataSource;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Auto-configuration of the collector for Spring Boot 3 applications. Active only with {@code qopt.enabled=true}.
 * Delegates all work to {@code qopt-collector-core}; a misconfiguration is logged and leaves the application
 * running without collection (NFR6).
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "qopt", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(QoptProperties.class)
public class QoptAutoConfiguration {

    private static final Log LOG = LogFactory.getLog(QoptAutoConfiguration.class);

    /** The collector, or a null bean if the configuration is invalid (collection is then off). */
    @Bean(destroyMethod = "close")
    public Collector qoptCollector(QoptProperties properties, Environment environment, BeanFactory beanFactory) {
        try {
            List<String> packages = properties.getAppPackages();
            if (packages.isEmpty() && AutoConfigurationPackages.has(beanFactory)) {
                packages = AutoConfigurationPackages.get(beanFactory);
            }
            String appName = properties.getAppName() != null ? properties.getAppName()
                    : environment.getProperty("spring.application.name");
            if (properties.getCollectorUrl() == null || properties.getCollectorUrl().isBlank()) {
                throw new IllegalArgumentException("qopt.collector-url must be set");
            }
            CollectorConfig config = new CollectorConfig(URI.create(properties.getCollectorUrl().trim()),
                    properties.getToken(), appName, packages, properties.getQueueCapacity(),
                    properties.getBatchSize(), properties.getFlushInterval(), properties.getConnectTimeout(),
                    properties.getRequestTimeout());
            LOG.info("qopt collector enabled: " + config);
            return Collector.start(config);
        } catch (RuntimeException e) {
            LOG.warn("qopt collector disabled because of invalid configuration: " + e.getMessage());
            return null;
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
                    Collector c = collector.getIfAvailable();
                    return c == null ? bean : c.wrap(dataSource);
                } catch (RuntimeException e) {
                    LOG.warn("qopt collector could not wrap DataSource '" + beanName + "': " + e.getClass().getName());
                    return bean;
                }
            }
        };
    }

    /** Request id and endpoint for servlet applications; absent in non-web applications. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "jakarta.servlet.Filter")
    static class WebConfiguration {

        @Bean
        QoptRequestFilter qoptRequestFilter(Sampler sampler) {
            return new QoptRequestFilter(sampler);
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
