package io.github.akulebyakin.qopt.api.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Stops start-up with a clear message when the database password is missing. There is no default password; without
 * this check the service would only fail later with an authentication error from the driver. Runs as a
 * {@link BeanFactoryPostProcessor}, so it fails before the data source opens a connection. Ported from
 * {@code qopt-platform}.
 */
@Component
public class DatabaseCredentialsCheck implements BeanFactoryPostProcessor, EnvironmentAware {

    static final String PROPERTY = "spring.datasource.password";
    static final String VARIABLE = "QOPT_DB_API_PASSWORD";

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        String value = environment.getProperty(PROPERTY);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(VARIABLE + " must be set (" + PROPERTY
                    + "); there is no default database password. See qopt-api/README.md.");
        }
    }
}
