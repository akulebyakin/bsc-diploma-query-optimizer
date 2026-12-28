package io.github.akulebyakin.qopt.api.fixplan.persistence;

/**
 * The row of {@code github_app} (V48, ADR 0102). Read through accessors only: the two secrets are ciphertext.
 */
public final class GitHubAppRow {

    private final long appId;
    private final String slug;
    private final String clientId;
    private final byte[] clientSecretEncrypted;
    private final byte[] privateKeyEncrypted;

    public GitHubAppRow(long appId, String slug, String clientId, byte[] clientSecretEncrypted,
            byte[] privateKeyEncrypted) {
        this.appId = appId;
        this.slug = slug;
        this.clientId = clientId;
        this.clientSecretEncrypted = clientSecretEncrypted.clone();
        this.privateKeyEncrypted = privateKeyEncrypted.clone();
    }

    public long appId() {
        return appId;
    }

    /** Name of the App in the addresses of GitHub; its bot is {@code slug[bot]}. */
    public String slug() {
        return slug;
    }

    public String clientId() {
        return clientId;
    }

    public byte[] clientSecretEncrypted() {
        return clientSecretEncrypted.clone();
    }

    public byte[] privateKeyEncrypted() {
        return privateKeyEncrypted.clone();
    }

    @Override
    public String toString() {
        return "GitHubAppRow[appId=" + appId + ", slug=" + slug + "]";
    }
}
