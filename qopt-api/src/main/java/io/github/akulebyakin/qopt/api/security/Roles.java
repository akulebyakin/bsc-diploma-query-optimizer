package io.github.akulebyakin.qopt.api.security;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

/**
 * Granted-authority names of {@code qopt-api} (ADR 0019). A platform role is the authority {@code ROLE_<code>} of
 * table {@code role}; a Bearer token of the experiment script client additionally carries {@link #SCRIPT_CLIENT}.
 * Authorities come from {@code user_role}, never from Keycloak role claims.
 */
public final class Roles {

    /** Prefix that Spring Security's {@code hasRole} expects. */
    public static final String PREFIX = "ROLE_";

    public static final String DEVELOPER = PREFIX + "DEVELOPER";
    public static final String TECH_LEAD = PREFIX + "TECH_LEAD";
    public static final String DBA = PREFIX + "DBA";
    public static final String ADMINISTRATOR = PREFIX + "ADMINISTRATOR";

    /** Authority of a request made with a Bearer token of the Keycloak client {@code qopt-scripts}. */
    public static final String SCRIPT_CLIENT = "CLIENT_SCRIPTS";

    private Roles() {
    }

    /** Authority of a platform role, e.g. {@code ROLE_DBA}. */
    public static String authority(PlatformRole role) {
        return PREFIX + role.name();
    }
}
