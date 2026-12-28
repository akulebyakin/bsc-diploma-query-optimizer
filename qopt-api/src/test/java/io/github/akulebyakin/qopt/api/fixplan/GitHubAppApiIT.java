package io.github.akulebyakin.qopt.api.fixplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.util.Base64;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.GitHubStub;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.SessionCookie;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Connecting a repository through the GitHub App (ADR 0102) against a stub of GitHub. */
class GitHubAppApiIT extends AbstractApiIT {

    static final ProblemFixtures FIXTURES = new ProblemFixtures();
    static final String REPOSITORY = "/api/v1/projects/{projectId}/repository";
    static final String REPO = "/repos/shop/app";
    static final String FILE = REPO + "/contents/.github/workflows/qopt-fix.yml";
    static final KeyPair KEYS = GitHubStub.newKeys();

    final SessionCookie session = new SessionCookie();
    long admin;
    long developer;
    long project;

    @BeforeEach
    void data() {
        GitHubStub.reset();
        FIXTURES.jdbc().update("DELETE FROM github_app");
        admin = FIXTURES.user("Ada Admin", "ADMINISTRATOR");
        developer = FIXTURES.user("Dev Eloper", "DEVELOPER");
        project = FIXTURES.project("DONE").id();
        FIXTURES.jdbc().update("INSERT INTO project_member (project_id, user_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                project, developer);
        GitHubStub.registerApp(KEYS);
        repo("main", true);
    }

    @AfterEach
    void noApp() {
        FIXTURES.jdbc().update("DELETE FROM repository_connection WHERE project_id = ?", project);
        FIXTURES.jdbc().update("DELETE FROM github_app");
    }

    @Test
    void oneWayThroughGitHubCreatesTheAppAndLeadsToTheRepositories() throws Exception {
        repository().andExpect(jsonPath("$.appRegistered").value(false));
        String install = register();
        assertThat(install).startsWith(GitHubStub.url() + "/apps/query-optimizer-test/installations/new?state=");
        byte[] stored = FIXTURES.jdbc().queryForObject("SELECT private_key_encrypted FROM github_app", byte[].class);
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("PRIVATE KEY");

        choices().andExpect(jsonPath("$.signedIn").value(false));
        GitHubStub.installed("shop/app");
        back("code2", GitHubStub.state(install), "install").andExpect(header().string("Location", settings("")));
        choices().andExpect(jsonPath("$.signedIn").value(true)).andExpect(jsonPath("$.repositories.length()").value(1))
                .andExpect(jsonPath("$.repositories[0].repository").value("shop/app"))
                .andExpect(jsonPath("$.repositories[0].privateRepository").value(true))
                .andExpect(content().string(not(containsString("ghu_person"))));
        connect("shop/app").andExpect(status().isOk()).andExpect(jsonPath("$.repository").value("shop/app"))
                .andExpect(jsonPath("$.workflowFound").value(false));
        theAppSignedItsRequest();
    }

    @Test
    void signingInWithoutARepositoryLeadsToTheChoiceInGitHub() throws Exception {
        register();
        String url = signIn();
        assertThat(url).startsWith(GitHubStub.url() + "/login/oauth/authorize?client_id=Iv1.test&state=");
        back("code2", GitHubStub.state(url), null)
                .andExpect(header().string("Location", startsWith(GitHubStub.url() + "/apps/")));
        GitHubStub.installed("shop/app");
        back("code3", GitHubStub.state(signIn()), null).andExpect(header().string("Location", settings("")));
    }

    @Test
    void anAnswerNobodyAskedForIsNotTaken() throws Exception {
        back("code1", "x", null).andExpect(header().string("Location", "/"));
        register();
        int before = GitHubStub.requests().size();
        signIn();
        back("code2", "another", null).andExpect(header().string("Location", settings("?github=failed")));
        signIn();
        // GitHub left the state out: the code is dropped and the sign-in starts again
        back("code2", null, "install")
                .andExpect(header().string("Location", startsWith(GitHubStub.url() + "/login/oauth/authorize")));
        back(null, GitHubStub.state(signIn()), null)
                .andExpect(header().string("Location", settings("?github=failed")));
        back("../x", GitHubStub.state(signIn()), null)
                .andExpect(header().string("Location", settings("?github=failed")));
        assertThat(GitHubStub.requests()).hasSize(before);
        GitHubStub.answer("POST /login/oauth/access_token", 200, "{\"error\":\"bad_verification_code\"}");
        back("code2", GitHubStub.state(signIn()), null)
                .andExpect(header().string("Location", settings("?github=failed")));
        choices().andExpect(jsonPath("$.signedIn").value(false));
    }

    @Test
    void onlyARepositoryOfTheAppThatThePersonMayWriteToIsConnected() throws Exception {
        connect("shop/app").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("token"));
        signedIn();
        repo("main", false);
        connect("shop/app").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("repository"));
        GitHubStub.answer("GET /repos/other/public", 200, """
                {"full_name":"other/public","default_branch":"main","permissions":{"push":true}}""");
        connect("other/public").andExpect(status().isUnprocessableContent());
        repository().andExpect(jsonPath("$.repository").value(nullValue()));
        mvc.perform(post(REPOSITORY + "/github-sign-in", project).with(SignedIn.as(developer, PlatformRole.DEVELOPER)).with(SignedIn.csrfToken()))
                .andExpect(status().isForbidden());
        mvc.perform(get(REPOSITORY + "/choices", project).with(SignedIn.as(developer, PlatformRole.DEVELOPER))).andExpect(status().isForbidden());
    }

    @Test
    void theWorkflowArrivesAsAPullRequestForTheChosenRunner() throws Exception {
        signedIn();
        connect("shop/app");
        workflow("self-hosted, x").andExpect(status().isUnprocessableContent());
        workflow("self-hosted\",\"linux").andExpect(status().isUnprocessableContent());

        GitHubStub.workflowPull("shop/app", 3);
        workflow("self-hosted\",\"linux").andExpect(status().isOk())
                .andExpect(jsonPath("$.workflowPullRequestUrl").value("https://github.com/shop/app/pull/3"))
                .andExpect(jsonPath("$.workflowFound").value(false));
        assertThat(committed()).contains("runs-on: [self-hosted, linux]", "allowed_bots: \"query-optimizer-test\"")
                .doesNotContain("QOPT_");
        assertThat(GitHubStub.requests()).filteredOn(r -> r.path().startsWith(REPO + "/pulls"))
                .allMatch(r -> "ghs_app".equals(r.token()));

        // another runner replaces the open pull request
        GitHubStub.workflowPull("shop/app", 4);
        workflow("ubuntu-latest").andExpect(jsonPath("$.workflowPullRequestUrl").value(containsString("/pull/4")));
        assertThat(committed()).contains("runs-on: ubuntu-latest");
        assertThat(GitHubStub.requests()).anyMatch(r -> "PATCH".equals(r.method()) && r.path().endsWith("/pulls/3"));

        // merged: found on the next look
        GitHubStub.answer("GET " + REPO + "/pulls/4", 200, "{\"number\":4,\"state\":\"closed\"}");
        GitHubStub.answer("GET " + REPO + "/actions/workflows/qopt-fix.yml", 200, "{}");
        file(committed());
        repository().andExpect(jsonPath("$.workflowFound").value(true))
                .andExpect(jsonPath("$.workflowPullRequestUrl").value(nullValue()));
        int before = GitHubStub.requests().size();
        workflow("ubuntu-latest").andExpect(status().isOk());
        assertThat(GitHubStub.requests().subList(before, GitHubStub.requests().size()))
                .allMatch(r -> "GET".equals(r.method()));
    }

    @Test
    void aWorkflowThatRefusesTheAppCountsAsMissing() throws Exception {
        signedIn();
        GitHubStub.answer("GET " + REPO + "/actions/workflows/qopt-fix.yml", 200, "{}");
        file("name: qopt fix\n");
        connect("shop/app").andExpect(jsonPath("$.workflowFound").value(false));
        GitHubStub.workflowPull("shop/app", 3);
        workflow("ubuntu-latest").andExpect(status().isOk());
        assertThat(GitHubStub.requests())
                .anyMatch(r -> "PUT".equals(r.method()) && r.body().contains("\"sha\":\"f11e\""));
        GitHubStub.answer("POST " + REPO + "/git/refs", 403, "{}");
        workflow("ubuntu-latest").andExpect(status().isUnprocessableContent());
        GitHubStub.answer("POST " + REPO + "/git/refs", 502, "");
        workflow("ubuntu-latest").andExpect(status().isServiceUnavailable());
    }

    private static void repo(String branch, boolean mayWrite) {
        GitHubStub.answer("GET " + REPO, 200, "{\"full_name\":\"shop/app\",\"default_branch\":\"" + branch
                + "\",\"permissions\":{\"push\":" + mayWrite + "}}");
    }

    private static void file(String text) {
        GitHubStub.answer("GET " + FILE, 200, "{\"sha\":\"f11e\",\"content\":\""
                + Base64.getMimeEncoder(60, new byte[] {'\n'}).encodeToString(text.getBytes(StandardCharsets.UTF_8))
                        .replace("\n", "\\n") + "\"}");
    }

    private static String committed() {
        String body = GitHubStub.requests().stream().filter(r -> "PUT".equals(r.method())).toList().getLast().body();
        return new String(Base64.getDecoder().decode(body.replaceFirst("(?s).*\"content\":\"([^\"]+)\".*", "$1")),
                StandardCharsets.UTF_8);
    }

    /** The App signs in with a JSON Web Token that its public key confirms. */
    private static void theAppSignedItsRequest() throws Exception {
        String token = GitHubStub.requests().stream().filter(r -> r.path().equals(REPO + "/installation")).findFirst()
                .orElseThrow().token();
        String[] parts = token.split("\\.");
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initVerify(KEYS.getPublic());
        signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.UTF_8));
        assertThat(signature.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
        assertThat(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8))
                .contains("\"iss\":\"77\"");
    }

    private void signedIn() throws Exception {
        String install = register();
        GitHubStub.installed("shop/app");
        back("code2", GitHubStub.state(install), "install");
    }

    /** Creates the App; the address that the browser is sent on to. */
    private String register() throws Exception {
        MvcResult manifest = mvc.perform(asAdmin(post(REPOSITORY + "/github-app", project)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.manifest").value(containsString("/api/v1/github/callback")))
                .andDo(session::keep).andReturn();
        return back("code1", GitHubStub.state(manifest), null).andReturn().getResponse().getHeader("Location");
    }

    private String signIn() throws Exception {
        String body = mvc.perform(asAdmin(post(REPOSITORY + "/github-sign-in", project))).andExpect(status().isOk())
                .andDo(session::keep).andReturn().getResponse().getContentAsString();
        return body.replaceFirst("(?s).*\"url\":\"([^\"]+)\".*", "$1");
    }

    private ResultActions back(String code, String state, String setupAction) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/v1/github/callback");
        if (code != null) {
            request.param("code", code);
        }
        if (state != null) {
            request.param("state", state);
        }
        if (setupAction != null) {
            request.param("setup_action", setupAction);
        }
        return mvc.perform(asAdmin(request)).andExpect(status().isFound()).andDo(session::keep);
    }

    private String settings(String query) {
        return "/projects/" + project + "/settings/repository" + query;
    }

    private ResultActions choices() throws Exception {
        return mvc.perform(asAdmin(get(REPOSITORY + "/choices", project))).andExpect(status().isOk());
    }

    private ResultActions connect(String repository) throws Exception {
        return mvc.perform(asAdmin(put(REPOSITORY, project)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"repository\":\"" + repository + "\"}"));
    }

    private ResultActions workflow(String labels) throws Exception {
        return mvc.perform(asAdmin(post(REPOSITORY + "/workflow", project)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"runnerLabels\":[\"" + labels + "\"]}"));
    }

    private ResultActions repository() throws Exception {
        return mvc.perform(get(REPOSITORY, project).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk());
    }

    private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request.with(session).with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)).with(SignedIn.csrfToken());
    }
}
