package io.github.akulebyakin.qopt.api.fixplan.service;

/** A call to GitHub that did not succeed (ADR 0092). The message never holds the token. */
public class GitHubException extends RuntimeException {

    /** What the caller can do about it. */
    public enum Kind {
        /** The token is wrong, expired or lacks a permission. */
        NO_ACCESS,
        /** GitHub knows no such thing, or hides it from the token. */
        NOT_FOUND,
        /** GitHub understood the request and refused it. */
        REFUSED,
        /** No answer, a server error or the rate limit: worth another try later. */
        UNAVAILABLE
    }

    private static final long serialVersionUID = 1L;

    private final Kind kind;

    public GitHubException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
