package io.github.akulebyakin.qopt.api.security;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Method security through {@link Allowed} on every pair of {@link Action} and role of the matrix: a browser user
 * with exactly that role is let through or gets 403 {@code FORBIDDEN}; a guest gets 401.
 */
class MethodSecurityIT extends AbstractApiIT {

    static Stream<Arguments> matrix() {
        List<Arguments> cases = new ArrayList<>();
        for (Action operation : Action.values()) {
            for (PlatformRole role : PlatformRole.values()) {
                cases.add(Arguments.of(operation, role, operation.roles().contains(role)));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} as {1}: allowed={2}")
    @MethodSource("matrix")
    void eachRoleGetsExactlyTheRightsOfTheMatrix(Action operation, PlatformRole role, boolean allowed)
            throws Exception {
        var result = mvc.perform(get(AccessProbeController.BASE + "/" + operation).with(SignedIn.as(1L, role)));

        if (allowed) {
            result.andExpect(status().isOk());
        } else {
            result.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void rightsAddUp() throws Exception {
        mvc.perform(get(AccessProbeController.BASE + "/DECIDE")
                        .with(SignedIn.as(1L, PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD)))
                .andExpect(status().isOk());
        mvc.perform(get(AccessProbeController.BASE + "/START_VERIFICATION")
                        .with(SignedIn.as(1L, PlatformRole.ADMINISTRATOR, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk());
    }

    @Test
    void aUserWithoutRolesMayDoNothing() throws Exception {
        for (Action operation : Action.values()) {
            mvc.perform(get(AccessProbeController.BASE + "/" + operation).with(SignedIn.as(1L)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void aGuestIsUnauthenticated() throws Exception {
        mvc.perform(get(AccessProbeController.BASE + "/VIEW"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}
