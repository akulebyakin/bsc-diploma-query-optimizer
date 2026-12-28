package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.api.fixplan.persistence.PullRequestRows;
import io.github.akulebyakin.qopt.api.fixplan.persistence.RepositoryConnection;
import io.github.akulebyakin.qopt.api.problem.service.CodeLocation;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The place of a problem in the connected repository (ADR 0106). The recorded class names the file, and the file
 * itself decides how exact the link is: a place that is not found there gets no link instead of a guessed one.
 */
public class CodeLinkService {

    /** What a link opens: the recorded line, the beginning of the method, or only the file. */
    public enum Target { LINE, METHOD, FILE }

    /**
     * @param line   recorded line; null when unknown
     * @param url    address in GitHub; null without a repository, a found file or an answer of GitHub
     * @param target what {@code url} opens; null without it
     */
    public record CodePlace(Integer line, String url, Target target) {
    }

    private record Link(String url, Target target) {

        static final Link NONE = new Link(null, null);
    }

    private record Key(String repository, String branch, CodeLocation location) {
    }

    private record Known(Link link, Instant until) {
    }

    private static final Logger log = LoggerFactory.getLogger(CodeLinkService.class);

    /** Many open pages ask GitHub no more often than one. */
    private static final Duration KEPT = Duration.ofMinutes(5);
    private static final int MAX_KEPT = 1000;
    /** Method of a lambda body; the name inside is the method that contains it. */
    private static final Pattern LAMBDA = Pattern.compile("lambda\\$(.+)\\$\\d+");
    private static final Pattern NUMBERED = Pattern.compile("(\\$\\d+)+$");

    private final ProblemService problems;
    private final PullRequestRows rows;
    private final RepositoryService repositories;
    private final GitHubClient github;
    private final Clock clock;
    private final Map<Key, Known> known = new ConcurrentHashMap<>();

    public CodeLinkService(ProblemService problems, PullRequestRows rows, RepositoryService repositories,
            GitHubClient github, Clock clock) {
        this.problems = problems;
        this.rows = rows;
        this.repositories = repositories;
        this.github = github;
        this.clock = clock;
    }

    /**
     * The place of a problem; GitHub that does not answer only costs the link.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} when the problem does not exist
     */
    public CodePlace place(long problemId) {
        CodeLocation location = problems.codeLocation(problemId);
        if (location.className() == null) {
            return new CodePlace(null, null, null);
        }
        Link link = rows.connection(location.projectId()).map(c -> link(c, location)).orElse(Link.NONE);
        return new CodePlace(location.line(), link.url(), link.target());
    }

    private Link link(RepositoryConnection connection, CodeLocation location) {
        Key key = new Key(connection.repository(), connection.baseBranch(), location);
        Known before = known.get(key);
        if (before != null && before.until().isAfter(clock.instant())) {
            return before.link();
        }
        try {
            Link link = repositories.token(connection).map(token -> find(token, connection, location))
                    .orElse(Link.NONE);
            if (known.size() >= MAX_KEPT) {
                known.clear();
            }
            known.put(key, new Known(link, clock.instant().plus(KEPT)));
            return link;
        } catch (GitHubException e) {
            log.info("No link to the code of project {}: {}", connection.projectId(), e.getMessage());
            return Link.NONE;
        }
    }

    private Link find(String token, RepositoryConnection connection, CodeLocation location) {
        String repository = connection.repository();
        // the commit, not the branch: a later push does not move the line of a link that somebody has sent
        String commit = github.commitOf(token, repository, connection.baseBranch());
        String type = NUMBERED.matcher(location.className()).replaceFirst("");
        String file = type.replaceFirst("\\$.*", "").replace('.', '/');
        List<String> paths = github.files(token, repository, commit).stream()
                .filter(p -> isFile(p, file + ".java") || isFile(p, file + ".kt")).toList();
        if (paths.size() != 1) {
            // two files of the same class: nobody knows which one ran
            return Link.NONE;
        }
        String path = paths.getFirst();
        GitHubClient.Content content = path.endsWith(".java") ? github.content(token, repository, commit, path) : null;
        List<JavaMethods.Lines> methods = content == null || location.methodName() == null ? List.of()
                : JavaMethods.find(content.text(), sourceName(location.methodName(), type));
        Integer line = location.line();
        if (line != null && methods.stream().anyMatch(m -> m.contain(line))) {
            return new Link(github.fileUrl(repository, commit, path, line), Target.LINE);
        }
        if (methods.size() == 1) {
            return new Link(github.fileUrl(repository, commit, path, methods.getFirst().first()), Target.METHOD);
        }
        return new Link(github.fileUrl(repository, commit, path, null), Target.FILE);
    }

    private static boolean isFile(String path, String file) {
        return path.equals(file) || path.endsWith("/" + file);
    }

    /** The name that stands in the source: of the method around a lambda, and of the class for a constructor. */
    private static String sourceName(String method, String type) {
        Matcher lambda = LAMBDA.matcher(method);
        String name = lambda.matches() ? lambda.group(1) : method;
        return "<init>".equals(name) || "new".equals(name)
                ? type.substring(Math.max(type.lastIndexOf('.'), type.lastIndexOf('$')) + 1) : name;
    }
}
