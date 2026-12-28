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
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.api.fixplan.service.GitHubException.Kind;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The calls of the GitHub REST API that "Create pull request" (ADR 0092, ADR 0102) and links to the code
 * (ADR 0106) need. The hosts come from the
 * deployment and redirects are not followed, so a token is sent nowhere else. No call is repeated here.
 */
public class GitHubClient {

    /** The workflow that changes the code, in the default branch of the connected repository. */
    public static final String WORKFLOW = "qopt-fix.yml";

    /** Where GitHub looks for {@link #WORKFLOW}. */
    public static final String WORKFLOW_FILE = ".github/workflows/" + WORKFLOW;

    private static final int PAGE = 100;
    /** Pages read of one list: more repositories than this are not offered. */
    private static final int MAX_PAGES = 10;
    /** GitHub's one-time codes; checked because a code becomes a part of an address. */
    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_-]{1,255}");
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    /** @param mayWrite the owner of the token may push to the repository */
    public record Repository(String fullName, String defaultBranch, boolean mayWrite) {
    }

    /** A new GitHub App as GitHub describes it once. */
    public record App(long id, String slug, String clientId, String clientSecret, String privateKey) {

        @Override
        public String toString() {
            return "App[id=" + id + ", slug=" + slug + "]";
        }
    }

    /** A token with its end; never printed. */
    public record Token(String value, Instant expiresAt) {

        @Override
        public String toString() {
            return "Token[expiresAt=" + expiresAt + "]";
        }
    }

    /** A repository that a person can choose. */
    public record Choice(String fullName, boolean isPrivate) {
    }

    /** A file of a branch. */
    public record Content(String sha, String text) {
    }

    /** @param url page of the run for people */
    public record Run(long id, String url) {
    }

    /** @param mergedAt null when it is not merged */
    public record Pull(int number, String url, boolean open, Instant mergedAt, String commit) {
    }

    private final HttpClient http;
    private final String api;
    private final String web;
    private final JsonMapper json;

    /** @param web address of GitHub for people, where a sign-in code is exchanged */
    public GitHubClient(HttpClient http, String api, String web, JsonMapper json) {
        this.http = http;
        this.api = withoutSlash(api);
        this.web = withoutSlash(web);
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

    /** Exchanges the code of the App manifest flow for the App with its keys. */
    public App createApp(String code) {
        JsonNode app = send(null, api + "/app-manifests/" + checked(code) + "/conversions",
                HttpRequest.newBuilder().POST(HttpRequest.BodyPublishers.noBody()));
        return new App(app.path("id").asLong(), app.path("slug").asString(""), app.path("client_id").asString(""),
                app.path("client_secret").asString(""), app.path("pem").asString(""));
    }

    /** Exchanges the code of a sign-in for a token that acts for this person, within what the App may do. */
    public Token userToken(String clientId, String clientSecret, String code, Instant now) {
        JsonNode answer = send(null, web + "/login/oauth/access_token", body("POST",
                Map.of("client_id", clientId, "client_secret", clientSecret, "code", checked(code))));
        String token = answer.path("access_token").asString("");
        if (token.isEmpty()) {
            // GitHub answers 200 with the name of the error
            throw new GitHubException(Kind.NO_ACCESS, "no user token: " + answer.path("error").asString("?"), null);
        }
        return new Token(token, now.plusSeconds(answer.path("expires_in").asLong(Duration.ofHours(8).toSeconds())));
    }

    /** The repositories that the App was installed for and that the person may push to. */
    public List<Choice> choices(String userToken) {
        List<Choice> result = new ArrayList<>();
        for (JsonNode installation : all(userToken, "/user/installations", "installations")) {
            for (JsonNode repository : all(userToken,
                    "/user/installations/" + installation.path("id").asLong() + "/repositories", "repositories")) {
                if (repository.path("permissions").path("push").asBoolean()) {
                    result.add(new Choice(repository.path("full_name").asString(""),
                            repository.path("private").asBoolean()));
                }
            }
        }
        return result;
    }

    /** The installation of the App that covers a repository. */
    public long installation(String appToken, String repository) {
        return get(appToken, "/repos/" + repository + "/installation").path("id").asLong();
    }

    /** A token of the App for one repository; GitHub ends it after an hour. */
    public Token installationToken(String appToken, long installationId, String repository) {
        JsonNode answer = post(appToken, "/app/installations/" + installationId + "/access_tokens",
                Map.of("repositories", List.of(repository.substring(repository.indexOf('/') + 1))));
        return new Token(answer.path("token").asString(""), Instant.parse(answer.path("expires_at").asString("")));
    }

    /**
     * Null when the branch has no such file. GitHub gives no text of a file above 1 MB.
     *
     * @param branch a branch or a commit
     */
    public Content content(String token, String repository, String branch, String path) {
        try {
            JsonNode file = get(token, "/repos/" + repository + "/contents/" + encodedPath(path) + "?ref="
                    + encoded(branch));
            return new Content(file.path("sha").asString(""), new String(
                    Base64.getMimeDecoder().decode(file.path("content").asString("")), StandardCharsets.UTF_8));
        } catch (GitHubException e) {
            if (e.kind() == Kind.NOT_FOUND) {
                return null;
            }
            throw e;
        }
    }

    /** Creates a branch from the newest commit of another one. */
    public void createBranch(String token, String repository, String baseBranch, String branch) {
        post(token, "/repos/" + repository + "/git/refs",
                Map.of("ref", "refs/heads/" + branch, "sha", commitOf(token, repository, baseBranch)));
    }

    /** The newest commit of a branch. */
    public String commitOf(String token, String repository, String branch) {
        return get(token, "/repos/" + repository + "/git/ref/heads/" + encodedPath(branch)).path("object").path("sha")
                .asString("");
    }

    /** Paths of all files of a commit; empty when the repository is too large for GitHub to list all of them. */
    public List<String> files(String token, String repository, String commit) {
        JsonNode answer = get(token, "/repos/" + repository + "/git/trees/" + commit + "?recursive=1");
        List<String> result = new ArrayList<>();
        if (!answer.path("truncated").asBoolean()) {
            for (JsonNode entry : answer.path("tree")) {
                if ("blob".equals(entry.path("type").asString(""))) {
                    result.add(entry.path("path").asString(""));
                }
            }
        }
        return result;
    }

    /**
     * Page of a file for people.
     *
     * @param line null for the whole file
     */
    public String fileUrl(String repository, String commit, String path, Integer line) {
        return web + "/" + repository + "/blob/" + commit + "/" + encodedPath(path) + (line == null ? "" : "#L" + line);
    }

    /** @param replacedSha the file that is replaced, null for a new one */
    public void commit(String token, String repository, String branch, String path, String text, String message,
            String replacedSha) {
        Map<String, Object> body = new HashMap<>(Map.of("message", message, "branch", branch, "content",
                Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8))));
        if (replacedSha != null) {
            body.put("sha", replacedSha);
        }
        send(token, api + "/repos/" + repository + "/contents/" + path, body("PUT", body));
    }

    public void close(String token, String repository, int number) {
        send(token, api + "/repos/" + repository + "/pulls/" + number, body("PATCH", Map.of("state", "closed")));
    }

    public Pull pull(String token, String repository, int number) {
        return pull(get(token, "/repos/" + repository + "/pulls/" + number));
    }

    /** The workflow runs of a commit together: one failed run is enough for {@code FAILED}. */
    public PullRequestChecks checks(String token, String repository, String commit) {
        JsonNode runs = get(token, "/repos/" + repository + "/actions/runs?per_page=100&head_sha="
                + encoded(commit)).path("workflow_runs");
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
        return send(token, api + path, HttpRequest.newBuilder().GET());
    }

    /** Every item of a list that GitHub gives in pages. */
    private List<JsonNode> all(String token, String path, String field) {
        List<JsonNode> result = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonNode items = get(token, path + "?per_page=" + PAGE + "&page=" + page).path(field);
            items.forEach(result::add);
            if (items.size() < PAGE) {
                break;
            }
        }
        return result;
    }

    private JsonNode post(String token, String path, Map<String, Object> body) {
        return send(token, api + path, body("POST", body));
    }

    private HttpRequest.Builder body(String method, Map<String, Object> body) {
        return HttpRequest.newBuilder().header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
    }

    /** @param token null for the two exchanges of a one-time code */
    private JsonNode send(String token, String address, HttpRequest.Builder request) {
        URI uri = URI.create(address);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        // "code" of a manifest is part of the path and is as good as a password until it is used
        String path = uri.getPath().replaceFirst("^/app-manifests/.*", "/app-manifests");
        HttpResponse<String> response;
        try {
            response = http.send(request.uri(uri).timeout(TIMEOUT)
                    .header("Accept", token == null ? "application/json" : "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28").header("User-Agent", "qopt").build(),
                    HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new GitHubException(Kind.UNAVAILABLE, "no answer: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GitHubException(Kind.UNAVAILABLE, "interrupted", e);
        }
        int status = response.statusCode();
        if (status / 100 != 2) {
            throw new GitHubException(kind(response), "HTTP " + status + " for " + path, null);
        }
        try {
            return json.readTree(response.body());
        } catch (JacksonException e) {
            throw new GitHubException(Kind.UNAVAILABLE, "the answer is not JSON", e);
        }
    }

    private static String checked(String code) {
        if (code == null || !CODE.matcher(code).matches()) {
            throw new GitHubException(Kind.REFUSED, "not a code of GitHub", null);
        }
        return code;
    }

    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String encodedPath(String path) {
        return encoded(path).replace("+", "%20").replace("%2F", "/");
    }

    private static String withoutSlash(String address) {
        return address.endsWith("/") ? address.substring(0, address.length() - 1) : address;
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
