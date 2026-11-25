package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

/** Implementation of {@link StatusWriter}. */
class StatusWriterImpl implements StatusWriter {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Optional<RecommendationStatusEntity> lockById(long id) {
        return Optional.ofNullable(entityManager.find(RecommendationStatusEntity.class, id,
                LockModeType.PESSIMISTIC_WRITE));
    }

    @Override
    public void flushChanges() {
        entityManager.flush();
    }
}
