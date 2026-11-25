package io.github.akulebyakin.qopt.api.security;

/**
 * A signed-in principal that belongs to a platform account ({@code user_account.id}): the browser user
 * ({@link PlatformOidcUser}) and the script client ({@link PlatformJwtAuthentication}). Its Spring Security name is
 * the account id, so that Spring Session can find all sessions of an account.
 */
public interface PlatformIdentity {

    /** {@code user_account.id}. */
    long userId();
}
