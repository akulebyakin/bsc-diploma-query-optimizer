package io.github.akulebyakin.qopt.api.fixplan.service;

import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

import io.github.akulebyakin.qopt.api.fixplan.persistence.GitHubAppRows;
import io.github.akulebyakin.qopt.api.fixplan.persistence.PullRequestRows;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.project.service.ProjectAccess;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.SecretCipher;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The parts of the fix plan that talk to GitHub (ADR 0092, ADR 0102). */
@Configuration(proxyBeanMethods = false)
public class FixPlanConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    GitHubClient gitHubClient(@Value("${qopt.github.api-url:https://api.github.com}") String api,
            @Value("${qopt.github.web-url:https://github.com}") String web, JsonMapper json) {
        return new GitHubClient(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .proxy(ProxySelector.getDefault()).followRedirects(HttpClient.Redirect.NEVER).build(), api, web, json);
    }

    @Bean
    GitHubApp gitHubApp(GitHubAppRows rows, GitHubClient github, JsonMapper json, CurrentUser currentUser,
            Clock clock, @Value("${qopt.github.web-url:https://github.com}") String web,
            @Value("${qopt.assistant.settings-secret:}") String secret,
            @Value("${qopt.security.oidc.client-secret:}") String clientSecret) {
        return new GitHubApp(rows, github, cipher(secret, clientSecret, SecretCipher.GITHUB_APP), json,
                currentUser, clock, web);
    }

    /** The token is encrypted with the secret of the assistant's keys, for a purpose of its own. */
    @Bean
    RepositoryService repositoryService(PullRequestRows rows, GitHubClient github, GitHubApp app, ProjectAccess access,
            CurrentUser currentUser, @Value("${qopt.assistant.settings-secret:}") String secret,
            @Value("${qopt.security.oidc.client-secret:}") String clientSecret) {
        return new RepositoryService(rows, github, app,
                cipher(secret, clientSecret, SecretCipher.REPOSITORY_TOKENS), access, currentUser);
    }

    private static SecretCipher cipher(String secret, String clientSecret, String purpose) {
        return new SecretCipher(secret.isBlank() ? clientSecret : secret, purpose);
    }

    @Bean
    PullRequestService pullRequestService(PullRequestRows rows, FixPlanService plan, RepositoryService repositories,
            GitHubClient github, CurrentUser currentUser, Clock clock) {
        return new PullRequestService(rows, plan, repositories, github, currentUser, clock);
    }

    @Bean
    CodeLinkService codeLinkService(ProblemService problems, PullRequestRows rows, RepositoryService repositories,
            GitHubClient github, Clock clock) {
        return new CodeLinkService(problems, rows, repositories, github, clock);
    }
}
