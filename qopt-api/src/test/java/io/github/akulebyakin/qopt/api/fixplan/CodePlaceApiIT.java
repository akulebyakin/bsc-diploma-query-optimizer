package io.github.akulebyakin.qopt.api.fixplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.GitHubStub;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Operation {@code getCodePlace} (ADR 0106) against a stub of GitHub; the fixture records OwnerController:42. */
class CodePlaceApiIT extends AbstractApiIT {

    private static final ProblemFixtures FIXTURES = new ProblemFixtures();
    private static final String FILE = "app one/src/main/java/org/example/owner/OwnerController.java";
    private static final String PAGE = "/blob/ba5e/app%20one/src/main/java/org/example/owner/OwnerController.java";

    /** Its own repository in every test, because the service keeps its answers. */
    private String repository;
    private long owner;
    private Project project;
    private long problem;

    @BeforeEach
    void data() {
        GitHubStub.reset();
        owner = FIXTURES.user("Olga Owner", "TECH_LEAD");
        project = FIXTURES.project("DONE");
        FIXTURES.jdbc().update("UPDATE project SET created_by_user_id = ? WHERE id = ?", owner, project.id());
        problem = FIXTURES.nPlusOneProblem(project, "select v.id from visits v where v.pet_id = ?", 30, 0.6, 3);
        repository = "shop/app" + project.id();
        GitHubStub.answer("GET /repos/" + repository, 200, "{\"full_name\":\"" + repository
                + "\",\"default_branch\":\"main\",\"permissions\":{\"push\":true}}");
        GitHubStub.answer("GET /repos/" + repository + "/actions/workflows/qopt-fix.yml", 200, "{\"id\":1}");
    }

    @Test
    void theRecordedLineIsLinkedWhenItIsInsideTheMethodAndGitHubIsAskedOnce() throws Exception {
        connect();
        GitHubStub.source(repository, FILE, "\n".repeat(39) + "String showOwner(int id) {\n\n\n}\n");
        place().andExpect(jsonPath("$.line").value(42)).andExpect(jsonPath("$.target").value("LINE"))
                .andExpect(jsonPath("$.url").value(page() + "#L42"));
        int before = GitHubStub.requests().size();
        place().andExpect(jsonPath("$.target").value("LINE"));
        assertThat(GitHubStub.requests()).hasSize(before);
    }

    @Test
    void movedCodeOpensAtTheBeginningOfTheMethod() throws Exception {
        connect();
        GitHubStub.source(repository, FILE, "class OwnerController {\n\nString showOwner(int id) {\n}\n}\n");
        place().andExpect(jsonPath("$.line").value(42)).andExpect(jsonPath("$.target").value("METHOD"))
                .andExpect(jsonPath("$.url").value(page() + "#L3"));
    }

    @Test
    void aMethodThatIsGoneLeavesTheFile() throws Exception {
        connect();
        GitHubStub.source(repository, FILE, "class OwnerController {\n}\n");
        place().andExpect(jsonPath("$.target").value("FILE")).andExpect(jsonPath("$.url").value(page()));
    }

    @Test
    void nothingIsLinkedWithoutARepositoryOrTheFile() throws Exception {
        none();
        assertThat(GitHubStub.requests()).isEmpty();
        connect();
        GitHubStub.source(repository, "src/main/java/org/other/OwnerController.java", "class OwnerController {\n}\n");
        none();
    }

    @Test
    void twoFilesOfTheSameClassAreNotGuessed() throws Exception {
        connect();
        GitHubStub.source(repository, FILE, "class OwnerController {\n}\n");
        GitHubStub.answer("GET /repos/" + repository + "/git/trees/ba5e", 200, "{\"truncated\":false,\"tree\":["
                + "{\"path\":\"" + FILE + "\",\"type\":\"blob\"},"
                + "{\"path\":\"copy/org/example/owner/OwnerController.java\",\"type\":\"blob\"}]}");
        none();
    }

    @Test
    void aFailureOfGitHubCostsOnlyTheLinkAndIsNotKept() throws Exception {
        connect();
        GitHubStub.answer("GET /repos/" + repository + "/git/ref/heads/main", 502, "");
        none();
        GitHubStub.source(repository, FILE, "class OwnerController {\n}\n");
        place().andExpect(jsonPath("$.target").value("FILE"));
    }

    @Test
    void aProblemOfASettingHasNoPlace() throws Exception {
        connect();
        GitHubStub.source(repository, FILE, "\n".repeat(39) + "String showOwner(int id) {\n\n\n}\n");
        problem = FIXTURES.problem(project, "OPEN_SESSION_IN_VIEW", "select o.id from owners o", 30, 0.6);
        place().andExpect(jsonPath("$.line").value(nullValue())).andExpect(jsonPath("$.url").value(nullValue()));
    }

    @Test
    void anUnknownProblemIsNotFound() throws Exception {
        mvc.perform(get("/api/v1/problems/999999999/code-place").with(SignedIn.as(owner, PlatformRole.TECH_LEAD)))
                .andExpect(status().isNotFound());
    }

    private void none() throws Exception {
        place().andExpect(jsonPath("$.line").value(42)).andExpect(jsonPath("$.url").value(nullValue()))
                .andExpect(jsonPath("$.target").doesNotExist());
    }

    private String page() {
        return GitHubStub.url() + "/" + repository + PAGE;
    }

    private ResultActions place() throws Exception {
        return mvc.perform(get("/api/v1/problems/{id}/code-place", problem)
                .with(SignedIn.as(owner, PlatformRole.TECH_LEAD))).andExpect(status().isOk());
    }

    private void connect() throws Exception {
        mvc.perform(put("/api/v1/projects/{id}/repository", project.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"repository\":\"" + repository + "\",\"token\":\"github_pat_test0123456789\"}")
                .with(SignedIn.as(owner, PlatformRole.TECH_LEAD)).with(SignedIn.csrfToken()))
                .andExpect(status().isOk());
    }
}
