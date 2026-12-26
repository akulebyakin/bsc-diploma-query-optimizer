package io.github.akulebyakin.qopt.api.fixplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** "Create pull request" (ADR 0092) against a stub of GitHub: connecting, the run, the pull request and its end. */
class PullRequestApiIT extends AbstractApiIT {

    static final ProblemFixtures FIXTURES = new ProblemFixtures();
    static final String PROJECT = "/api/v1/projects/{projectId}";
    static final String PLAN = PROJECT + "/fix-plan";
    static final String REPO = "/repos/shop/app";
    static final String TOKEN = "github_pat_test0123456789";
    static final String PULL = """
            {"number":7,"html_url":"https://github.com/shop/app/pull/7","state":"%s","merged_at":%s,"head":{"sha":"c0ffee"}}""";

    long developer;
    long owner;
    Project project;
    long fix;

    @BeforeEach
    void data() throws Exception {
        GitHubStub.reset();
        developer = FIXTURES.user("Dev Eloper", "DEVELOPER");
        owner = FIXTURES.user("Olga Owner", "TECH_LEAD");
        project = FIXTURES.project("DONE");
        FIXTURES.jdbc().update("UPDATE project SET created_by_user_id = ? WHERE id = ?", owner, project.id());
        FIXTURES.jdbc().update("INSERT INTO project_member (project_id, user_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                project.id(), developer);
        long problem = FIXTURES.nPlusOneProblem(project, "select v.id from visits v where v.pet_id = ?", 30, 0.6, 3);
        send(developer, post(PLAN + "/fixes", project.id()), "{\"problemId\":" + problem + "}")
                .andExpect(status().isOk());
        fix = FIXTURES.jdbc().queryForObject("SELECT id FROM fix_plan_item WHERE problem_id = ?", Long.class, problem);
        GitHubStub.answer("GET " + REPO, 200, """
                {"full_name":"shop/app","default_branch":"main","permissions":{"push":true}}""");
        GitHubStub.answer("GET " + REPO + "/actions/workflows/qopt-fix.yml", 200, "{\"id\":1}");
        GitHubStub.answer("POST " + REPO + "/actions/workflows/qopt-fix.yml/dispatches", 200, """
                {"workflow_run_id":55,"html_url":"https://github.com/shop/app/actions/runs/55"}""");
        run("in_progress", null);
    }

    @Test
    void aChangeGoesFromTheRunToTheMergedPullRequest() throws Exception {
        connect().andExpect(status().isOk()).andExpect(jsonPath("$.repository").value("shop/app"))
                .andExpect(jsonPath("$.workflowFound").value(true));
        create().andExpect(status().isOk()).andExpect(jsonPath("$.repository").value("shop/app"))
                .andExpect(jsonPath("$.pullRequest.status").value("RUNNING"))
                .andExpect(jsonPath("$.pullRequest.url").value("https://github.com/shop/app/actions/runs/55"))
                .andExpect(jsonPath("$.pullRequest.fixIds").value(contains((int) fix)));
        GitHubStub.Request start = GitHubStub.requests().getLast();
        assertThat(start.token()).isEqualTo(TOKEN);
        assertThat(start.body()).contains("\"ref\":\"main\"", "qopt/fix-plan-", "## Fix " + fix, "do not commit or push")
                .doesNotContain("mark_code_changed");
        // a second press starts nothing
        int before = GitHubStub.requests().size();
        create().andExpect(jsonPath("$.pullRequest.status").value("RUNNING"));
        assertThat(GitHubStub.requests()).hasSize(before);

        later().andExpect(jsonPath("$.pullRequest.status").value("RUNNING"));
        run("completed", "success");
        GitHubStub.answer("POST " + REPO + "/pulls", 201, PULL.formatted("open", "null"));
        later().andExpect(jsonPath("$.pullRequest.status").value("OPEN"))
                .andExpect(jsonPath("$.pullRequest.number").value(7))
                .andExpect(jsonPath("$.pullRequest.url").value("https://github.com/shop/app/pull/7"));

        GitHubStub.answer("GET " + REPO + "/pulls/7", 200, PULL.formatted("open", "null"));
        GitHubStub.answer("GET " + REPO + "/actions/runs", 200, """
                {"workflow_runs":[{"status":"completed","conclusion":"success"},{"status":"queued","conclusion":null}]}""");
        later().andExpect(jsonPath("$.pullRequest.checks").value("RUNNING"));
        // many open pages ask GitHub no more often than one
        before = GitHubStub.requests().size();
        plan().andExpect(jsonPath("$.pullRequest.status").value("OPEN"));
        assertThat(GitHubStub.requests()).hasSize(before);

        GitHubStub.answer("GET " + REPO + "/pulls/7", 200, PULL.formatted("closed", "\"2026-12-26T01:02:03Z\""));
        later().andExpect(jsonPath("$.pullRequest.status").value("MERGED"))
                .andExpect(jsonPath("$.fixes[0].codeChangedAt").value("2026-12-26T01:02:03Z"))
                .andExpect(jsonPath("$.fixes[0].step").value("CHECK_LIVE"));
    }

    @Test
    void aFailedRunOrAClosedPullRequestLeavesTheFixInThePlan() throws Exception {
        connect();
        create();
        run("completed", "failure");
        later().andExpect(jsonPath("$.pullRequest.status").value("FAILED"))
                .andExpect(jsonPath("$.pullRequest.failure").value("RUN_FAILED"))
                .andExpect(jsonPath("$.fixes[0].step").value("CANNOT_TEST"));

        run("completed", "success");
        create().andExpect(jsonPath("$.pullRequest.status").value("RUNNING"));
        GitHubStub.answer("POST " + REPO + "/pulls", 422, "{\"message\":\"Validation Failed\"}");
        later().andExpect(jsonPath("$.pullRequest.failure").value("NOT_OPENED"));

        create();
        GitHubStub.answer("POST " + REPO + "/pulls", 201, PULL.formatted("open", "null"));
        later().andExpect(jsonPath("$.pullRequest.status").value("OPEN"));
        GitHubStub.answer("GET " + REPO + "/pulls/7", 502, "");
        later().andExpect(jsonPath("$.pullRequest.status").value("OPEN"));
        GitHubStub.answer("GET " + REPO + "/pulls/7", 200, PULL.formatted("closed", "null"));
        later().andExpect(jsonPath("$.pullRequest.status").value("CLOSED"))
                .andExpect(jsonPath("$.fixes[0].codeChangedAt").value(nullValue()));
    }

    @Test
    void aMissingWorkflowIsNamedAndFoundLater() throws Exception {
        GitHubStub.answer("GET " + REPO + "/actions/workflows/qopt-fix.yml", 404, "{}");
        GitHubStub.answer("POST " + REPO + "/actions/workflows/qopt-fix.yml/dispatches", 404, "{}");
        connect().andExpect(jsonPath("$.workflowFound").value(false));
        create().andExpect(jsonPath("$.pullRequest.failure").value("WORKFLOW_MISSING"))
                .andExpect(jsonPath("$.pullRequest.url").value(nullValue()));
        GitHubStub.answer("GET " + REPO + "/actions/workflows/qopt-fix.yml", 200, "{}");
        repository().andExpect(jsonPath("$.workflowFound").value(true));
    }

    @Test
    void theTokenIsCheckedEncryptedAndNeverReturned() throws Exception {
        send(developer, put(PROJECT + "/repository", project.id()), body("shop/app")).andExpect(status().isForbidden());
        send(owner, put(PROJECT + "/repository", project.id()), body("../app")).andExpect(status().isUnprocessableContent());
        assertThat(GitHubStub.requests()).isEmpty();
        send(owner, put(PROJECT + "/repository", project.id()), body("shop/other"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("repository"));
        GitHubStub.answer("GET " + REPO, 401, "{}");
        connect().andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("token"));
        GitHubStub.answer("GET " + REPO, 500, "");
        connect().andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("GITHUB_UNAVAILABLE"));
        repository().andExpect(jsonPath("$.repository").value(nullValue()))
                .andExpect(jsonPath("$.canBeConnected").value(true));
        create().andExpect(status().isUnprocessableContent());

        data();
        connect().andExpect(content().string(not(containsString(TOKEN))));
        repository().andExpect(content().string(not(containsString(TOKEN))));
        byte[] stored = FIXTURES.jdbc().queryForObject(
                "SELECT token_encrypted FROM repository_connection WHERE project_id = ?", byte[].class, project.id());
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(TOKEN);

        create();
        send(owner, delete(PROJECT + "/repository", project.id()), "").andExpect(status().isNoContent());
        plan().andExpect(jsonPath("$.repository").value(nullValue()))
                .andExpect(jsonPath("$.pullRequest.failure").value("NO_ACCESS"));
        assertThat(FIXTURES.jdbc().queryForObject("SELECT count(*) FROM repository_connection WHERE project_id = ?",
                Integer.class, project.id())).isZero();
    }

    private void run(String status, String conclusion) {
        GitHubStub.answer("GET " + REPO + "/actions/runs/55", 200, "{\"status\":\"" + status + "\",\"conclusion\":"
                + (conclusion == null ? "null" : "\"" + conclusion + "\"") + "}");
    }

    private ResultActions connect() throws Exception {
        return send(owner, put(PROJECT + "/repository", project.id()), body("shop/app"));
    }

    private static String body(String repository) {
        return "{\"repository\":\"" + repository + "\",\"token\":\"" + TOKEN + "\"}";
    }

    private ResultActions create() throws Exception {
        return send(developer, post(PLAN + "/pull-request", project.id()), "{\"fixIds\":[" + fix + "]}");
    }

    private ResultActions repository() throws Exception {
        return mvc.perform(get(PROJECT + "/repository", project.id())
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER)));
    }

    private ResultActions plan() throws Exception {
        return mvc.perform(get(PLAN, project.id()).with(SignedIn.as(developer, PlatformRole.DEVELOPER)));
    }

    /** The plan, read long enough after the last look at GitHub. */
    private ResultActions later() throws Exception {
        FIXTURES.jdbc().update("UPDATE fix_pull_request SET looked_at = now() - interval '1 minute' "
                + "WHERE project_id = ?", project.id());
        return plan().andExpect(status().isOk());
    }

    private ResultActions send(long user, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body)
                .with(SignedIn.as(user, user == owner ? PlatformRole.TECH_LEAD : PlatformRole.DEVELOPER))
                .with(SignedIn.csrfToken()));
    }
}
