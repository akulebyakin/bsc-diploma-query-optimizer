package io.github.akulebyakin.qopt.api.fixplan.service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import io.github.akulebyakin.qopt.api.fixplan.service.GitHubException.Kind;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The calls of the GitHub REST API that "Create pull request" needs (ADR 0092). The host comes from the deployment
 * and redirects are not followed, so the token is sent nowhere else. No call is repeated here.
 */
public class GitHubClient {

    /** The workflow that changes the code, in the default branch of the connected repository. */
    public static final String WORKFLOW = "qopt-fix.yml";

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    /** @param mayWrite the owner of the token may push to the repository */
    public record Repository(String fullName, String defaultBranch, boolean mayWrite) {
    }

    /** @param url page of the run for people */
    public record Run(long id, String url) {
    }

    /** @param mergedAt null when it is not merged */
    public record Pull(int number, String url, boolean open, Instant mergedAt, String commit) {
    }

    private final HttpClient http;
    private final String api;
    private final JsonMapper json;

    public GitHubClient(HttpClient http, String api, JsonMapper json) {
        this.http = http;
        this.api = api.endsWith("/") ? api.substring(0, api.length() - 1) : api;
        this.json = json;
    }

    public Repository repository(String token, String repository) {
        JsonNode answer = get(token, "/repos/" + repository);
        return new Repository(answer.path("full_name").asString(repository),
                answer.path("default_branch").asString("main"), answer.path("permissions").path("push").asBoolean());
    }

    /** True when the default branch has the workflow. */
    public boolean hasWorkflow(String token, String repository) {
        try {
            get(token, "/repos/" + repository + "/actions/workflows/" + WORKFLOW);
            return true;
        } catch (GitHubException e) {
            if (e.kind() == Kind.NOT_FOUND) {
                return false;
            }
            throw e;
        }
    }

    /** Starts the workflow, which changes the code and pushes it to a new branch. */
    public Run start(String token, String repository, String baseBranch, String branch, String instructions) {
        JsonNode answer = post(token, "/repos/" + repository + "/actions/workflows/" + WORKFLOW + "/dispatches",
                Map.of("ref", baseBranch, "return_run_details", true,
                        "inputs", Map.of("branch", branch, "instructions", instructions)));
        if (!answer.path("workflow_run_id").isIntegralNumber()) {
            throw new GitHubException(Kind.UNAVAILABLE, "GitHub did not name the started run", null);
        }
        return new Run(answer.path("workflow_run_id").asLong(), answer.path("html_url").asString(null));
    }

    /** Null while the run goes on, then whether it succeeded. */
    public Boolean runSucceeded(String token, String repository, long runId) {
        JsonNode run = get(token, "/repos/" + repository + "/actions/runs/" + runId);
        return "completed".equals(run.path("status").asString(""))
                ? "success".equals(run.path("conclusion").asString("")) : null;
    }

    public Pull open(String token, String repository, String baseBranch, String branch, String title, String body) {
        return pull(post(token, "/repos/" + repository + "/pulls",
                Map.of("title", title, "head", branch, "base", baseBranch, "body", body)));
    }

    public Pull pull(String token, String repository, int number) {
        return pull(get(token, "/repos/" + repository + "/pulls/" + number));
    }

    /** The workflow runs of a commit together: one failed run is enough for {@code FAILED}. */
    public PullRequestChecks checks(String token, String repository, String commit) {
        JsonNode runs = get(token, "/repos/" + repository + "/actions/runs?per_page=100&head_sha="
                + URLEncoder.encode(commit, StandardCharsets.UTF_8)).path("workflow_runs");
        PullRequestChecks result = PullRequestChecks.NONE;
        for (JsonNode run : runs) {
            String conclusion = run.path("conclusion").asString("");
            if (!"completed".equals(run.path("status").asString(""))) {
                result = PullRequestChecks.RUNNING;
            } else if (!"success".equals(conclusion) && !"skipped".equals(conclusion)
                    && !"neutral".equals(conclusion)) {
                return PullRequestChecks.FAILED;
            } else if (result == PullRequestChecks.NONE) {
                result = PullRequestChecks.PASSED;
            }
        }
        return result;
    }

    private static Pull pull(JsonNode pull) {
        String mergedAt = pull.path("merged_at").asString(null);
        return new Pull(pull.path("number").asInt(), pull.path("html_url").asString(null),
                "open".equals(pull.path("state").asString("")), mergedAt == null ? null : Instant.parse(mergedAt),
                pull.path("head").path("sha").asString(""));
    }

    private JsonNode get(String token, String path) {
        return send(token, path, HttpRequest.newBuilder().GET());
    }

    private JsonNode post(String token, String path, Map<String, Object> body) {
        return send(token, path, HttpRequest.newBuilder().header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))));
    }

    private JsonNode send(String token, String path, HttpRequest.Builder request) {
        HttpResponse<String> response;
        try {
            response = http.send(request.uri(URI.create(api + path)).timeout(TIMEOUT)
                    .header("Accept", "application/vnd.github+json").header("X-GitHub-Api-Version", "2022-11-28")
                    .header("User-Agent", "qopt").header("Authorization", "Bearer " + token).build(),
                    HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new GitHubException(Kind.UNAVAILABLE, "no answer: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GitHubException(Kind.UNAVAILABLE, "interrupted", e);
        }
        int status = response.statusCode();
        if (status / 100 != 2) {
            throw new GitHubException(kind(response), "HTTP " + status + " for " + path.replaceAll("\\?.*", ""), null);
        }
        try {
            return json.readTree(response.body());
        } catch (JacksonException e) {
            throw new GitHubException(Kind.UNAVAILABLE, "the answer is not JSON", e);
        }
    }

    private static Kind kind(HttpResponse<String> response) {
        int status = response.statusCode();
        boolean limited = status == 429 || status == 403
                && (response.headers().firstValue("retry-after").isPresent()
                || response.headers().firstValue("x-ratelimit-remaining").filter("0"::equals).isPresent());
        if (limited || status >= 500) {
            return Kind.UNAVAILABLE;
        }
        return switch (status) {
            case 401, 403 -> Kind.NO_ACCESS;
            case 404 -> Kind.NOT_FOUND;
            default -> Kind.REFUSED;
        };
    }
}
