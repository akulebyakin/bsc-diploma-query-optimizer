package io.github.akulebyakin.qopt.api.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.api.testsupport.TestAccounts;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Role matrix of the B8 operations (UX specification 3.3, {@link Action}): every operation with every single role.
 * A role the matrix allows passes the access check (any answer but 401 and 403; the requests aim at unknown ids or
 * create throw-away rows), any other role gets 403 {@code FORBIDDEN}, and a guest gets 401.
 */
class ProjectAndUserRoleMatrixIT extends AbstractApiIT {

    static final long UNKNOWN = 987654321L;

    static long account;

    @BeforeAll
    static void account() {
        account = TestAccounts.create("Matrix Person", PlatformRole.DEVELOPER);
    }

    record Operation(String name, Action action, Supplier<MockHttpServletRequestBuilder> request) {

        @Override
        public String toString() {
            return name;
        }
    }

    static List<Operation> operations() {
        return List.of(
                new Operation("listProjects", Action.VIEW, () -> get("/api/v1/projects")),
                new Operation("registerProject", Action.REGISTER_PROJECT, () -> json(post("/api/v1/projects"),
                        "{\"name\":\"matrix-" + UUID.randomUUID() + "\"}")),
                new Operation("getProject", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN)),
                new Operation("getConnection", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN + "/connection")),
                new Operation("getLiveIngest", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN + "/live")),
                new Operation("streamLiveIngest", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN + "/live/stream")
                        .accept(MediaType.TEXT_EVENT_STREAM)),
                new Operation("getEndpointAnalytics", Action.VIEW,
                        () -> get("/api/v1/projects/" + UNKNOWN + "/live/analytics")),
                new Operation("getQueryStatistics", Action.VIEW,
                        () -> get("/api/v1/projects/" + UNKNOWN + "/live/query-statistics")),
                new Operation("getRunQueries", Action.VIEW,
                        () -> get("/api/v1/projects/" + UNKNOWN + "/live/queries?endpoint=x")),
                new Operation("listVersions", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN + "/versions")),
                new Operation("compareVersions", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN
                        + "/version-comparison?before=1.4.0&after=1.5.0")),
                new Operation("listVersionTests", Action.VIEW,
                        () -> get("/api/v1/projects/" + UNKNOWN + "/version-tests")),
                new Operation("getVersionTests", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN
                        + "/version-tests/result?before=1.4.0&after=1.5.0")),
                new Operation("createAccessKey", Action.MANAGE_PROJECT,
                        () -> post("/api/v1/projects/" + UNKNOWN + "/access-key").with(SignedIn.csrfToken())),
                new Operation("listMembers", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN + "/members")),
                new Operation("addMember", Action.MANAGE_PROJECT, () -> json(
                        post("/api/v1/projects/" + UNKNOWN + "/members"), "{\"email\":\"x@example.org\"}")),
                new Operation("removeMember", Action.MANAGE_PROJECT,
                        () -> delete("/api/v1/projects/" + UNKNOWN + "/members/1").with(SignedIn.csrfToken())),
                new Operation("registerGitHubApp", Action.CONFIGURE_GITHUB, () -> post("/api/v1/projects/" + UNKNOWN
                        + "/repository/github-app").with(SignedIn.csrfToken())),
                new Operation("signInToGitHub", Action.MANAGE_PROJECT, () -> post("/api/v1/projects/" + UNKNOWN
                        + "/repository/github-sign-in").with(SignedIn.csrfToken())),
                new Operation("listRepositoryChoices", Action.MANAGE_PROJECT,
                        () -> get("/api/v1/projects/" + UNKNOWN + "/repository/choices")),
                new Operation("addWorkflow", Action.MANAGE_PROJECT, () -> json(post("/api/v1/projects/" + UNKNOWN
                        + "/repository/workflow"), "{\"runnerLabels\":[\"ubuntu-latest\"]}")),
                new Operation("listEndpoints", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN + "/endpoints")),
                new Operation("listSnapshots", Action.VIEW, () -> get("/api/v1/projects/" + UNKNOWN + "/snapshots")),
                new Operation("addSnapshot", Action.ADD_SNAPSHOT, () -> json(
                        post("/api/v1/projects/" + UNKNOWN + "/snapshots"), "{\"fileName\":\"x.dump\"}")),
                new Operation("deleteSnapshot", Action.ADD_SNAPSHOT,
                        () -> delete("/api/v1/projects/" + UNKNOWN + "/snapshots/1").with(SignedIn.csrfToken())),
                new Operation("createSnapshotUpload", Action.ADD_SNAPSHOT, () -> json(
                        post("/api/v1/projects/" + UNKNOWN + "/snapshot-uploads"),
                        "{\"fileName\":\"x.dump\",\"sizeBytes\":9,\"lastModified\":1}")),
                new Operation("uploadSnapshotPart", Action.ADD_SNAPSHOT,
                        () -> put("/api/v1/projects/" + UNKNOWN + "/snapshot-uploads/" + UUID.randomUUID())
                                .param("offset", "0").with(SignedIn.csrfToken())
                                .contentType(MediaType.APPLICATION_OCTET_STREAM).content("x")),
                new Operation("completeSnapshotUpload", Action.ADD_SNAPSHOT,
                        () -> post("/api/v1/projects/" + UNKNOWN + "/snapshot-uploads/" + UUID.randomUUID()
                                + "/complete").with(SignedIn.csrfToken())),
                new Operation("cancelSnapshotUpload", Action.ADD_SNAPSHOT,
                        () -> delete("/api/v1/projects/" + UNKNOWN + "/snapshot-uploads/" + UUID.randomUUID())
                                .with(SignedIn.csrfToken())),
                new Operation("listUsers", Action.MANAGE_USERS, () -> get("/api/v1/users")),
                new Operation("addUser", Action.MANAGE_USERS, () -> json(post("/api/v1/users"),
                        "{\"email\":\"matrix-" + UUID.randomUUID() + "@example.org\",\"fullName\":\"Matrix Added\","
                                + "\"roles\":[\"DEVELOPER\"],\"temporaryPassword\":\"Matrix-" + UUID.randomUUID()
                                + "\"}")),
                new Operation("deactivateUser", Action.MANAGE_USERS,
                        () -> json(patch("/api/v1/users/" + UNKNOWN), "{\"active\":false}")),
                new Operation("setUserRoles", Action.MANAGE_USERS,
                        () -> json(put("/api/v1/users/" + UNKNOWN + "/roles"), "{\"roles\":[\"DBA\"]}")));
    }

    static Stream<Arguments> matrix() {
        List<Arguments> cases = new ArrayList<>();
        for (Operation operation : operations()) {
            for (PlatformRole role : PlatformRole.values()) {
                cases.add(Arguments.of(operation, role, operation.action().roles().contains(role)));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} as {1}: allowed={2}")
    @MethodSource("matrix")
    void eachRoleGetsExactlyTheRightsOfTheMatrix(Operation operation, PlatformRole role, boolean allowed)
            throws Exception {
        var result = mvc.perform(operation.request().get().with(SignedIn.as(account, role)));

        if (allowed) {
            result.andExpect(status().is(org.hamcrest.Matchers.not(org.hamcrest.Matchers.oneOf(401, 403))));
        } else {
            result.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @ParameterizedTest(name = "{0} as guest")
    @MethodSource("operations")
    void aGuestIsUnauthenticated(Operation operation) throws Exception {
        mvc.perform(operation.request().get())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
