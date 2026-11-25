package io.github.akulebyakin.qopt.api.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a controller method that answers without sign-in ({@code GET /session}, {@code GET /roles}). Documentation
 * for readers and for the architecture test, which requires every handler method to carry either this or
 * {@link Allowed}; the paths themselves are opened in {@link SecurityConfig#GUEST_PATHS}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OpenToGuests {
}
