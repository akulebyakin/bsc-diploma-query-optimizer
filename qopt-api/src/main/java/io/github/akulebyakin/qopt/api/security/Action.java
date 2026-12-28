package io.github.akulebyakin.qopt.api.security;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

/**
 * The role rules of UX specification section 3.3, written once (ADR 0019). Each constant is a protected action of the
 * API with the authorities that may perform it; rights add up, so a user may perform an action when any of their
 * authorities is listed. Controllers name the action with {@link Allowed}; tests iterate this matrix.
 *
 * <p>Ownership rules ("own verifications", the owner of a project) are checked by the service of the operation, after
 * this check. Whether the caller may open the project at all is a separate check of every path (ADR 0073).
 */
public enum Action {

    /** Read problems, suggestions, verifications, projects, connection (key hidden) and database copies. */
    VIEW(roles(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA, PlatformRole.ADMINISTRATOR)),
    /** "Verify" and "Verify again" ({@code startVerification}); an administrator only if also a developer. */
    START_VERIFICATION(roles(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA)),
    /** "Cancel verification" ({@code cancelVerification}) of an own verification. */
    CANCEL_OWN_VERIFICATION(roles(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA)),
    /** "Cancel verification" of anyone's verification. */
    CANCEL_ANY_VERIFICATION(roles(PlatformRole.TECH_LEAD)),
    /** "Accept", "Reject", "Reopen decision" ({@code decide}); "Won't fix" of a problem (ADR 0099). */
    DECIDE(roles(PlatformRole.TECH_LEAD)),
    /**
     * Change the fix plan ({@code addPlannedFix}, {@code removePlannedFix}, {@code markCodeChanged}, ADR 0091): who
     * may test a fix may also plan it.
     */
    EDIT_FIX_PLAN(roles(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA)),
    /**
     * "Create new key" and the members of a project ({@code createAccessKey}, {@code addMember},
     * {@code removeMember}): every role, of the project's owner; an administrator for every project (ADR 0073).
     */
    MANAGE_PROJECT(roles(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA,
            PlatformRole.ADMINISTRATOR)),
    /** Upload, add and delete a database copy ({@code addSnapshot}, {@code createSnapshotUpload}, ...; ADR 0078). */
    ADD_SNAPSHOT(roles(PlatformRole.DBA, PlatformRole.ADMINISTRATOR)),
    /** "Register project" ({@code registerProject}): the caller becomes the owner (ADR 0073). */
    REGISTER_PROJECT(roles(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA,
            PlatformRole.ADMINISTRATOR)),
    /** Administration pages ({@code listUsers}, {@code addUser}, {@code PATCH /users/{id}}). */
    MANAGE_USERS(roles(PlatformRole.ADMINISTRATOR)),
    /** The query tuning assistant: every role that may read problems may ask about them (ADR 0046). */
    ASK_ASSISTANT(roles(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA, PlatformRole.ADMINISTRATOR)),
    /** The own profile page: read the own account and change the own name ({@code getProfile}, {@code updateProfile}). */
    MANAGE_OWN_PROFILE(roles(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA,
            PlatformRole.ADMINISTRATOR)),
    /** Models, providers and keys of the assistant ({@code getAssistantSettings} and the other settings, ADR 0054). */
    CONFIGURE_ASSISTANT(roles(PlatformRole.ADMINISTRATOR)),
    /** Create the GitHub App of the platform ({@code registerGitHubApp}, ADR 0102). */
    CONFIGURE_GITHUB(roles(PlatformRole.ADMINISTRATOR)),
    /** {@code startAnalysis}: administrator or the experiment script client (contract). */
    START_ANALYSIS(with(roles(PlatformRole.ADMINISTRATOR), Roles.SCRIPT_CLIENT));

    private final Set<String> authorities;

    Action(Set<String> authorities) {
        this.authorities = Collections.unmodifiableSet(authorities);
    }

    /** Authorities that may perform the action. */
    public Set<String> authorities() {
        return authorities;
    }

    /** True when any of the given authorities may perform the action. */
    public boolean allows(Iterable<String> granted) {
        for (String authority : granted) {
            if (authorities.contains(authority)) {
                return true;
            }
        }
        return false;
    }

    /** Platform roles that may perform the action (without non-role authorities such as the script client). */
    public Set<PlatformRole> roles() {
        Set<PlatformRole> result = EnumSet.noneOf(PlatformRole.class);
        for (PlatformRole role : PlatformRole.values()) {
            if (authorities.contains(Roles.authority(role))) {
                result.add(role);
            }
        }
        return result;
    }

    private static Set<String> roles(PlatformRole... roles) {
        Set<String> result = new LinkedHashSet<>();
        Arrays.stream(roles).map(Roles::authority).forEach(result::add);
        return result;
    }

    private static Set<String> with(Set<String> authorities, String extra) {
        Set<String> result = new LinkedHashSet<>(authorities);
        result.add(extra);
        return result;
    }
}
