package io.github.akulebyakin.qopt.api.config;

import java.sql.PreparedStatement;
import java.util.Objects;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * JPA transaction manager of {@code qopt-api} (ADR 0016): at the start of every transaction made for a known user it
 * runs {@code SELECT set_config('qopt.current_user_id', <id>, true)}, the equivalent of {@code SET LOCAL}. The
 * database triggers for {@code audit_log} and {@code recommendation_status_history} read this setting. The value lasts
 * until the end of the transaction, so a pooled connection never keeps the user of an earlier request. Without a user
 * no statement is sent. Ported from {@code qopt-platform}'s JDBC {@code CurrentUserTransactionManager}.
 */
public class CurrentUserJpaTransactionManager extends JpaTransactionManager {

    /** Name of the PostgreSQL setting read by {@code current_platform_user_id()}. */
    public static final String CURRENT_USER_SETTING = "qopt.current_user_id";

    private static final long serialVersionUID = 1L;

    private final transient CurrentUserIdSource currentUser;

    public CurrentUserJpaTransactionManager(EntityManagerFactory entityManagerFactory, CurrentUserIdSource currentUser) {
        super(entityManagerFactory);
        this.currentUser = currentUser;
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        Optional<Long> userId = currentUser.currentUserId();
        if (userId.isEmpty()) {
            return;
        }
        EntityManagerHolder holder = (EntityManagerHolder) Objects.requireNonNull(
                TransactionSynchronizationManager.getResource(obtainEntityManagerFactory()),
                "no EntityManager bound to the transaction");
        EntityManager entityManager = holder.getEntityManager();
        // bind parameters instead of string concatenation
        entityManager.unwrap(Session.class).doWork(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT set_config(?, ?, true)")) {
                statement.setString(1, CURRENT_USER_SETTING);
                statement.setString(2, Long.toString(userId.get()));
                statement.execute();
            }
        });
    }
}
