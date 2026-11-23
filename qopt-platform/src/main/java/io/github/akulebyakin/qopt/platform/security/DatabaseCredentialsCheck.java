package io.github.akulebyakin.qopt.platform.security;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Stops start-up with a clear message when a database password is missing. There are no default passwords; without
 * this check the platform would only fail later with a connection or authentication error from the driver.
 * Runs as a {@link BeanFactoryPostProcessor}, so it fails before the data source or Flyway open a connection.
 */
@Component
public class DatabaseCredentialsCheck implements BeanFactoryPostProcessor, EnvironmentAware {

    /** Spring property -> environment variable that sets it in {@code application.yml}. */
    static final Map<String, String> REQUIRED = new LinkedHashMap<>();

    static {
        REQUIRED.put("spring.datasource.password", "QOPT_DB_APP_PASSWORD");
        REQUIRED.put("spring.flyway.password", "QOPT_DB_ADMIN_PASSWORD");
    }

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        REQUIRED.forEach((property, variable) -> {
            String value = environment.getProperty(property);
            if (value == null || value.isBlank()) {
                throw new IllegalStateException(variable + " must be set (" + property
                        + "); there is no default database password. See .env.example.");
            }
        });
    }
}
