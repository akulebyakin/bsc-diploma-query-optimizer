package io.github.akulebyakin.qopt.api.config;

import java.util.Optional;

import jakarta.persistence.EntityManagerFactory;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Persistence set-up of {@code qopt-api} (ADR 0016). Hibernate settings ({@code ddl-auto=validate},
 * {@code open-in-view=false}, {@code default_batch_fetch_size=50}) are in {@code application.yml}; this class replaces
 * Spring Boot's JPA transaction manager with {@link CurrentUserJpaTransactionManager}.
 */
@Configuration(proxyBeanMethods = false)
public class JpaConfig {

    @Bean
    CurrentUserJpaTransactionManager transactionManager(EntityManagerFactory entityManagerFactory,
            CurrentUserIdSource currentUser) {
        return new CurrentUserJpaTransactionManager(entityManagerFactory, currentUser);
    }

    /** No signed-in users before step B7 (Keycloak); B7 replaces this bean with one that reads the session. */
    @Bean
    CurrentUserIdSource currentUserIdSource() {
        return Optional::empty;
    }
}
