package io.github.akulebyakin.qopt.api.security;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import org.junit.jupiter.api.Test;

import static io.github.akulebyakin.qopt.commons.reference.PlatformRole.ADMINISTRATOR;
import static io.github.akulebyakin.qopt.commons.reference.PlatformRole.DBA;
import static io.github.akulebyakin.qopt.commons.reference.PlatformRole.DEVELOPER;
import static io.github.akulebyakin.qopt.commons.reference.PlatformRole.TECH_LEAD;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The matrix against the table of UX specification section 3.3, copied here independently, row by row (columns
 * Developer, Tech lead, DBA, Administrator).
 */
class ActionTest {

    static final Map<Action, Set<PlatformRole>> UX_SPEC_3_3 = Map.ofEntries(
            // Problems, Suggestions, Verifications (view); Connection (view); Database copies (view)
            Map.entry(Action.VIEW, EnumSet.of(DEVELOPER, TECH_LEAD, DBA, ADMINISTRATOR)),
            // "Verify" and "Verify again": yes, yes, yes, hidden unless also Developer
            Map.entry(Action.START_VERIFICATION, EnumSet.of(DEVELOPER, TECH_LEAD, DBA)),
            // "Cancel verification": own verifications, any, own, -
            Map.entry(Action.CANCEL_OWN_VERIFICATION, EnumSet.of(DEVELOPER, TECH_LEAD, DBA)),
            Map.entry(Action.CANCEL_ANY_VERIFICATION, EnumSet.of(TECH_LEAD)),
            // Decision panel: hidden, yes, hidden, hidden
            Map.entry(Action.DECIDE, EnumSet.of(TECH_LEAD)),
            // Fix plan "Add to plan", "Remove", "Code is changed": who may test a fix (ADR 0091)
            Map.entry(Action.EDIT_FIX_PLAN, EnumSet.of(DEVELOPER, TECH_LEAD, DBA)),
            // Connection "Create new key" and Members: every role, of an own project (ADR 0073)
            Map.entry(Action.MANAGE_PROJECT, EnumSet.of(DEVELOPER, TECH_LEAD, DBA, ADMINISTRATOR)),
            // Database copies: "Add database copy" for the DBA only
            Map.entry(Action.ADD_SNAPSHOT, EnumSet.of(DBA, ADMINISTRATOR)),
            // "Register project": every role (ADR 0073)
            Map.entry(Action.REGISTER_PROJECT, EnumSet.of(DEVELOPER, TECH_LEAD, DBA, ADMINISTRATOR)),
            // Administration: administrator only
            Map.entry(Action.MANAGE_USERS, EnumSet.of(ADMINISTRATOR)),
            // AI assistant (only if turned on): every role, like the views it explains (ADR 0046)
            Map.entry(Action.ASK_ASSISTANT, EnumSet.of(DEVELOPER, TECH_LEAD, DBA, ADMINISTRATOR)),
            // Profile page, the own account and the own name: every role (ADR 0056)
            Map.entry(Action.MANAGE_OWN_PROFILE, EnumSet.of(DEVELOPER, TECH_LEAD, DBA, ADMINISTRATOR)),
            // Administration > Assistant, the models of the assistant: administrator only (ADR 0054)
            Map.entry(Action.CONFIGURE_ASSISTANT, EnumSet.of(ADMINISTRATOR)),
            // Project settings > GitHub, the GitHub App of the platform: administrator only (ADR 0102)
            Map.entry(Action.CONFIGURE_GITHUB, EnumSet.of(ADMINISTRATOR)),
            // contract startAnalysis: ADMINISTRATOR or the experiment script client
            Map.entry(Action.START_ANALYSIS, EnumSet.of(ADMINISTRATOR)));

    @Test
    void theMatrixIsTheTableOfTheUxSpecification() {
        assertThat(UX_SPEC_3_3).containsOnlyKeys(Action.values());
        for (Action action : Action.values()) {
            assertThat(action.roles()).as(action.name()).isEqualTo(UX_SPEC_3_3.get(action));
        }
    }

    @Test
    void onlyStartAnalysisAllowsTheScriptClientWithoutRole() {
        for (Action action : Action.values()) {
            assertThat(action.allows(List.of(Roles.SCRIPT_CLIENT))).as(action.name())
                    .isEqualTo(action == Action.START_ANALYSIS);
        }
    }

    @Test
    void rightsAddUp() {
        assertThat(Action.DECIDE.allows(List.of(Roles.DEVELOPER, Roles.TECH_LEAD))).isTrue();
        assertThat(Action.DECIDE.allows(List.of(Roles.DEVELOPER, Roles.DBA))).isFalse();
        assertThat(Action.VIEW.allows(List.of())).isFalse();
        assertThat(Action.VIEW.authorities()).containsExactly(Roles.DEVELOPER, Roles.TECH_LEAD, Roles.DBA,
                Roles.ADMINISTRATOR);
    }

    @Test
    void authorityNamesFollowTheSpringSecurityRolePrefix() {
        for (PlatformRole role : PlatformRole.values()) {
            assertThat(Roles.authority(role)).isEqualTo("ROLE_" + role.name());
        }
        assertThat(List.of(Roles.DEVELOPER, Roles.TECH_LEAD, Roles.DBA, Roles.ADMINISTRATOR))
                .containsExactly("ROLE_DEVELOPER", "ROLE_TECH_LEAD", "ROLE_DBA", "ROLE_ADMINISTRATOR");
    }
}
