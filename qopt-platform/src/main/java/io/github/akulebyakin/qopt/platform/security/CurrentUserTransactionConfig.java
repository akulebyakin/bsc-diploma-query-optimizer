package io.github.akulebyakin.qopt.platform.security;

import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Replaces Spring Boot's JDBC transaction manager with {@link CurrentUserTransactionManager}. */
@Configuration
public class CurrentUserTransactionConfig {

    @Bean
    CurrentUserTransactionManager transactionManager(DataSource dataSource) {
        return new CurrentUserTransactionManager(dataSource);
    }
}
