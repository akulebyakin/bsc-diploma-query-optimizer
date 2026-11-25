package io.github.akulebyakin.qopt.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The current user reaches the database triggers: {@code qopt.current_user_id} is set for the transaction only, and
 * the audit trigger writes it as the actor (ADR 0016, docs/database/design.md section 4).
 */
class CurrentUserJpaTransactionManagerIT extends AbstractApiIT {

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void theServiceUsesTheCurrentUserTransactionManager() {
        assertThat(transactionManager).isInstanceOf(CurrentUserJpaTransactionManager.class);
    }

    @Test
    void settingHoldsTheUserInsideTheTransactionOnly() {
        long userId = userId("timur.lead@example.org");
        TransactionTemplate withUser = template(Optional.of(userId));
        TransactionTemplate withoutUser = template(Optional.empty());

        String inside = withUser.execute(status -> currentSetting());
        String afterwards = withoutUser.execute(status -> currentSetting());

        assertThat(inside).isEqualTo(Long.toString(userId));
        assertThat(afterwards).isNullOrEmpty();
    }

    @Test
    void auditTriggerRecordsTheActingUser() {
        long userId = userId("olga.admin@example.org");
        long projectId = ApiDatabase.adminJdbc()
                .queryForObject("SELECT id FROM project WHERE name = 'petclinic-demo'", Long.class);
        String marker = "it-" + System.nanoTime();

        template(Optional.of(userId)).executeWithoutResult(status -> {
            EntityManager em = EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory);
            em.createNativeQuery("UPDATE project SET name = ?1 WHERE id = ?2")
                    .setParameter(1, marker).setParameter(2, projectId).executeUpdate();
            em.createNativeQuery("UPDATE project SET name = 'petclinic-demo' WHERE id = ?1")
                    .setParameter(1, projectId).executeUpdate();
        });

        Long actor = ApiDatabase.adminJdbc().queryForObject("""
                SELECT actor_user_id FROM audit_log
                 WHERE table_name = 'project' AND row_pk = ? AND action = 'UPDATE'
                 ORDER BY id DESC LIMIT 1""", Long.class, Long.toString(projectId));
        assertThat(actor).isEqualTo(userId);
    }

    private TransactionTemplate template(Optional<Long> user) {
        return new TransactionTemplate(new CurrentUserJpaTransactionManager(entityManagerFactory, () -> user));
    }

    private String currentSetting() {
        EntityManager em = EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory);
        return (String) em.createNativeQuery("SELECT current_setting('qopt.current_user_id', true)").getSingleResult();
    }

    private static long userId(String email) {
        return ApiDatabase.adminJdbc().queryForObject("SELECT id FROM user_account WHERE email = ?", Long.class, email);
    }
}
