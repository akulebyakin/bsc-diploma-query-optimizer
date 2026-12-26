package io.github.akulebyakin.qopt.api.fixplan.persistence;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

/** A row of {@code repository_connection} (V42, ADR 0092). */
public record RepositoryConnection(long projectId, String repository, String baseBranch, byte[] tokenEncrypted,
        boolean workflowFound, Instant connectedAt) {

    /** Compares the token by its bytes, not by the array reference (Sonar java:S6218). */
    @Override
    public boolean equals(Object other) {
        return other instanceof RepositoryConnection that && projectId == that.projectId
                && workflowFound == that.workflowFound && Objects.equals(repository, that.repository)
                && Objects.equals(baseBranch, that.baseBranch) && Arrays.equals(tokenEncrypted, that.tokenEncrypted)
                && Objects.equals(connectedAt, that.connectedAt);
    }

    @Override
    public int hashCode() {
        return 31 * Objects.hash(projectId, repository, baseBranch, workflowFound, connectedAt)
                + Arrays.hashCode(tokenEncrypted);
    }

    @Override
    public String toString() {
        return "RepositoryConnection[projectId=" + projectId + ", repository=" + repository + "]";
    }
}
