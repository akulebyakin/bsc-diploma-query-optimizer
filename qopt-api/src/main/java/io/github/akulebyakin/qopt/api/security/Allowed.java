package io.github.akulebyakin.qopt.api.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Method security by the matrix {@link Action}: the annotated controller method or service method runs only for a
 * caller whose authorities the operation lists; anyone else gets 403 {@code FORBIDDEN} (401 without sign-in). The
 * {@code {value}} placeholder is filled in by the template defaults of {@link MethodSecurityConfig}.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("@accessRules.allows(authentication, '{value}')")
public @interface Allowed {

    /** The protected action. */
    Action value();
}
