package io.github.akulebyakin.qopt.api.snapshot.persistence;

import io.github.akulebyakin.qopt.api.project.persistence.ProjectEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/** {@link SnapshotRegistration} with entity references (Spring Data repository fragment). */
class SnapshotRegistrationImpl implements SnapshotRegistration {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public long register(long projectId, String fileName, String fileSha256, long sizeBytes, String serverVersion,
            String storedName, Long registeredByUserId) {
        UserAccountEntity registeredBy = registeredByUserId == null ? null
                : entityManager.getReference(UserAccountEntity.class, registeredByUserId);
        SnapshotEntity snapshot = new SnapshotEntity(entityManager.getReference(ProjectEntity.class, projectId),
                fileName, fileSha256, sizeBytes, serverVersion, storedName, registeredBy);
        entityManager.persist(snapshot);
        entityManager.flush();
        return snapshot.getId();
    }
}
