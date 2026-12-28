package io.github.akulebyakin.qopt.api.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jayway.jsonpath.JsonPath;
import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.project.service.ProjectAccess;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.api.testsupport.TestAccounts;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Who may open a project (ADR 0073), for every operation of the API: a person who is not in the project gets the answer
 * of an unknown id, whatever their roles; the owner, members and administrators get in.
 */
class ProjectAccessIT extends AbstractApiIT {

    /** Path variables that do not name a part of a project; a new one needs a decision here and in the interceptor. */
    static final Set<String> NOT_A_PROJECT_PART = Set.of("conversationId", "messageId", "keyId", "userId", "slotId",
            "snapshotId", "uploadId", "fixId");
    static final Pattern VARIABLE = Pattern.compile("\\{(\\w+)}");
    static final PlatformRole[] ENGINEER = {PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA};

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    final PlatformFixtures fixtures = new PlatformFixtures();
    long owner;
    long member;
    long stranger;
    long administrator;
    long project;
    Map<String, Long> ids;

    @BeforeEach
    void projectWithData() {
        owner = TestAccounts.outsider("Olive Owner", ENGINEER);
        member = TestAccounts.outsider("Max Member", ENGINEER);
        stranger = TestAccounts.outsider("Sam Stranger", ENGINEER);
        administrator = TestAccounts.outsider("Ada Admin", PlatformRole.ADMINISTRATOR);
        project = fixtures.project();
        fixtures.admin().update("UPDATE project SET created_by_user_id = ? WHERE id = ?", owner, project);
        fixtures.admin().update("DELETE FROM project_member WHERE project_id = ?", project); // see ApiDatabase
        fixtures.admin().update("INSERT INTO project_member (project_id, user_id) VALUES (?, ?)", project, member);
        PlatformFixtures.Suggestion suggestion = fixtures.suggestion(project);
        fixtures.requests(suggestion, 12, Duration.ofHours(1));
        long snapshot = fixtures.snapshot(project, owner);
        long verification = fixtures.queuedVerification(suggestion, snapshot, owner);
        long problem = fixtures.admin().queryForObject("SELECT problem_id FROM recommendation WHERE id = ?",
                Long.class, suggestion.recommendationId());
        fixtures.analysisRun(project, snapshot, Duration.ofMinutes(5), problem, 12);
        ids = Map.of("projectId", project, "problemId", problem, "suggestionId", suggestion.recommendationId(),
                "verificationId", verification);
    }

    record Operation(HttpMethod method, String path, Action action) {
    }

    /** Every operation of the API whose path names a project or a part of one, taken from the running application. */
    List<Operation> projectOperations() {
        List<Operation> operations = new ArrayList<>();
        mappings.getHandlerMethods().forEach((info, handler) -> {
            for (String pattern : info.getPatternValues()) {
                if (!pattern.startsWith(ApiPaths.V1) || variables(pattern).stream()
                        .noneMatch(ProjectAccess.variables()::contains)) {
                    continue;
                }
                for (RequestMethod method : info.getMethodsCondition().getMethods()) {
                    operations.add(new Operation(method.asHttpMethod(), pattern,
                            handler.getMethodAnnotation(Allowed.class).value()));
                }
            }
        });
        return operations;
    }

    @Test
    void everyPathVariableHasAnAccessRule() {
        Set<String> all = new TreeSet<>();
        mappings.getHandlerMethods().keySet().forEach(info -> info.getPatternValues().stream()
                .filter(pattern -> pattern.startsWith(ApiPaths.V1)).forEach(pattern -> all.addAll(variables(pattern))));
        all.removeAll(ProjectAccess.variables());
        assertThat(all).isEqualTo(new TreeSet<>(NOT_A_PROJECT_PART));
    }

    @Test
    void aStrangerGetsTheAnswerOfAnUnknownIdFromEveryOperation() throws Exception {
        List<Operation> operations = projectOperations();
        assertThat(operations).hasSizeGreaterThanOrEqualTo(24);
        for (Operation operation : operations) {
            // the role comes first: 403 for every id, so it does not tell whether the project exists
            boolean administratorsOnly = Collections.disjoint(operation.action().roles(), Set.of(ENGINEER));
            mvc.perform(call(operation, ids).with(as(stranger, ENGINEER)))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).as(operation.toString())
                            .isEqualTo(administratorsOnly ? 403 : 404))
                    .andExpect(jsonPath("$.code").value(administratorsOnly ? "FORBIDDEN" : "NOT_FOUND"));
        }
        assertThat(fixtures.admin().queryForObject("SELECT status FROM verification_run WHERE id = ?", String.class,
                ids.get("verificationId"))).as("nothing was cancelled").isEqualTo("QUEUED");
    }

    /** Spring converts these spellings to the same number, so they must not pass the check either. */
    @Test
    void anotherSpellingOfTheIdDoesNotOpenTheProject() throws Exception {
        for (String id : List.of("+" + project, "0" + project, "0x" + Long.toHexString(project), " " + project)) {
            int status = mvc.perform(get("/api/v1/projects/{id}", id).with(as(stranger, ENGINEER))).andReturn()
                    .getResponse().getStatus();
            assertThat(status).as("id '" + id + "'").isBetween(400, 499);
        }
    }

    @Test
    void ownerAndAdministratorReadEverythingAndAMemberAllButWhatOnlyTheOwnerManages() throws Exception {
        for (Operation operation : projectOperations()) {
            if (operation.method() != HttpMethod.GET || operation.path().endsWith("/stream")
                    || operation.path().endsWith("/verifications/{verificationId}/result")) {
                continue; // a stream stays open; the verification has no result yet
            }
            for (RequestPostProcessor person : List.of(as(owner, ENGINEER),
                    as(administrator, PlatformRole.ADMINISTRATOR))) {
                mvc.perform(call(operation, ids).with(person)).andExpect(result -> assertThat(
                        result.getResponse().getStatus()).as(operation.toString()).isEqualTo(200));
            }
            int forMember = operation.action() == Action.MANAGE_PROJECT ? 403 : 200;
            mvc.perform(call(operation, ids).with(as(member, ENGINEER))).andExpect(result -> assertThat(
                    result.getResponse().getStatus()).as("member: " + operation).isEqualTo(forMember));
        }
    }

    @Test
    void theListHoldsOnlyTheOwnProjects() throws Exception {
        mvc.perform(get("/api/v1/projects").with(as(stranger, ENGINEER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/projects").with(as(owner, ENGINEER)))
                .andExpect(jsonPath("$[*].id", contains((int) project)))
                .andExpect(jsonPath("$[0].canManage").value(true));
        mvc.perform(get("/api/v1/projects").with(as(member, ENGINEER)))
                .andExpect(jsonPath("$[*].id", contains((int) project)))
                .andExpect(jsonPath("$[0].canManage").value(false));
        mvc.perform(get("/api/v1/projects").with(as(administrator, PlatformRole.ADMINISTRATOR)))
                .andExpect(jsonPath("$[*].id", hasItem((int) project)))
                .andExpect(jsonPath("$[*].canManage", not(hasItem(false))));
    }

    // ---------------------------------------------------------------- members

    @Test
    void theOwnerAddsAndRemovesAPerson() throws Exception {
        String email = email(stranger);
        for (int i = 0; i < 2; i++) { // again: nothing changes
            mvc.perform(add(email.toUpperCase(java.util.Locale.ROOT)).with(as(owner, ENGINEER)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.userId").value(stranger))
                    .andExpect(jsonPath("$.email").value("o***@example.org"))
                    .andExpect(jsonPath("$.owner").value(false));
        }
        mvc.perform(get(members()).with(as(stranger, ENGINEER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].userId", contains((int) owner, (int) member, (int) stranger)))
                .andExpect(jsonPath("$[*].owner", contains(true, false, false)))
                .andExpect(jsonPath("$[2].email").value(email))
                .andExpect(jsonPath("$[0].displayName").value("O. O."));

        mvc.perform(remove(stranger).with(as(owner, ENGINEER))).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/projects/" + project).with(as(stranger, ENGINEER))).andExpect(status().isNotFound());
        mvc.perform(remove(stranger).with(as(owner, ENGINEER))).andExpect(status().isNotFound());
    }

    @Test
    void aMemberSeesButDoesNotChangeTheMembers() throws Exception {
        mvc.perform(add(email(stranger)).with(as(member, ENGINEER))).andExpect(status().isForbidden());
        mvc.perform(remove(member).with(as(member, ENGINEER))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/projects/" + project).with(as(stranger, ENGINEER))).andExpect(status().isNotFound());
    }

    @Test
    void anAdministratorManagesTheMembersOfEveryProject() throws Exception {
        mvc.perform(add(email(stranger)).with(as(administrator, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isCreated());
        mvc.perform(remove(stranger).with(as(administrator, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isNoContent());
    }

    @Test
    void theOwnerStaysTheOwner() throws Exception {
        mvc.perform(add(email(owner)).with(as(owner, ENGINEER))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.owner").value(true));
        mvc.perform(get(members()).with(as(owner, ENGINEER))).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(remove(owner).with(as(owner, ENGINEER))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/projects/" + project).with(as(owner, ENGINEER))).andExpect(status().isOk());
    }

    @Test
    void onlyAnActiveAccountCanBeAdded() throws Exception {
        long gone = TestAccounts.outsider("Gina Gone", PlatformRole.DEVELOPER);
        fixtures.admin().update("UPDATE user_account SET is_active = false WHERE id = ?", gone);
        for (String email : List.of(email(gone), "nobody-" + UUID.randomUUID() + "@example.org", "no e-mail")) {
            mvc.perform(add(email).with(as(owner, ENGINEER)))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
        }
    }

    // ---------------------------------------------------------------- agent keys

    @Test
    void agentKeysFollowTheMembership() throws Exception {
        mvc.perform(createKey().with(as(stranger, ENGINEER)))
                .andExpect(status().is(422)).andExpect(jsonPath("$.fieldErrors[0].field").value("projectId"));
        String key = JsonPath.read(mvc.perform(createKey().with(as(member, ENGINEER)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.agentKey");
        mvc.perform(mcp(key)).andExpect(status().isOk());

        mvc.perform(remove(member).with(as(owner, ENGINEER))).andExpect(status().isNoContent());
        mvc.perform(mcp(key)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private String members() {
        return "/api/v1/projects/" + project + "/members";
    }

    private MockHttpServletRequestBuilder add(String email) {
        return post(members()).with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}");
    }

    private MockHttpServletRequestBuilder remove(long userId) {
        return delete(members() + "/" + userId).with(SignedIn.csrfToken());
    }

    private MockHttpServletRequestBuilder createKey() {
        return post("/api/v1/profile/agent-keys").with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"agent\",\"projectId\":" + project + ",\"scope\":\"READ\"}");
    }

    private static MockHttpServletRequestBuilder mcp(String key) {
        return post("/api/v1/mcp").header("Authorization", "Bearer " + key).contentType(MediaType.APPLICATION_JSON)
                .content("{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/list\",\"params\":{}}");
    }

    private String email(long userId) {
        return fixtures.admin().queryForObject("SELECT email FROM user_account WHERE id = ?", String.class, userId);
    }

    private static RequestPostProcessor as(long userId, PlatformRole... roles) {
        return SignedIn.as(userId, roles);
    }

    private static MockHttpServletRequestBuilder call(Operation operation, Map<String, Long> ids) {
        String path = VARIABLE.matcher(operation.path()).replaceAll(match -> String.valueOf(
                ids.getOrDefault(match.group(1), 1L)));
        MockHttpServletRequestBuilder request = request(operation.method(), path);
        if (path.contains("/version-")) {
            request.param("before", "1.0").param("after", "2.0"); // required by the comparisons of two versions
        }
        if (path.endsWith("/live/queries")) {
            request.param("endpoint", "GET /owners"); // required; an endpoint without runs is an empty answer
        }
        if (operation.method() != HttpMethod.GET) {
            // the parts of an upload are the only body that is not JSON
            boolean part = operation.path().endsWith("/snapshot-uploads/{uploadId}");
            request.with(SignedIn.csrfToken()).content("{}")
                    .contentType(part ? MediaType.APPLICATION_OCTET_STREAM : MediaType.APPLICATION_JSON);
        }
        return request;
    }

    private static Set<String> variables(String pattern) {
        Set<String> names = new TreeSet<>();
        Matcher matcher = VARIABLE.matcher(pattern);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }
}
