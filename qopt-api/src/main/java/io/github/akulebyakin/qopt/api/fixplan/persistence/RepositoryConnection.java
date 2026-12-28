package io.github.akulebyakin.qopt.api.fixplan.persistence;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

/**
 * A row of {@code repository_connection} (V42, ADR 0092; V48, ADR 0102).
 *
 * @param tokenEncrypted      token of a person; null for a connection through the GitHub App
 * @param installationId      installation of the GitHub App; null for a connection with a token
 * @param workflowPullNumber  pull request that adds the workflow; null when qopt opened none
 */
public record RepositoryConnection(long projectId, String repository, String baseBranch, byte[] tokenEncrypted,
        Long installationId, boolean workflowFound, Integer workflowPullNumber, String workflowPullUrl,
        Instant connectedAt) {

    /** Compares the token by its bytes, not by the array reference (Sonar java:S6218). */
    @Override
    public boolean equals(Object other) {
        return other instanceof RepositoryConnection that && projectId == that.projectId
                && workflowFound == that.workflowFound && Objects.equals(repository, that.repository)
                && Objects.equals(baseBranch, that.baseBranch) && Arrays.equals(tokenEncrypted, that.tokenEncrypted)
                && Objects.equals(installationId, that.installationId)
                && Objects.equals(workflowPullNumber, that.workflowPullNumber)
                && Objects.equals(workflowPullUrl, that.workflowPullUrl)
                && Objects.equals(connectedAt, that.connectedAt);
    }

    @Override
    public int hashCode() {
        return 31 * Objects.hash(projectId, repository, baseBranch, installationId, workflowFound, workflowPullNumber,
                workflowPullUrl, connectedAt) + Arrays.hashCode(tokenEncrypted);
    }

    @Override
    public String toString() {
        return "RepositoryConnection[projectId=" + projectId + ", repository=" + repository + "]";
    }
}
