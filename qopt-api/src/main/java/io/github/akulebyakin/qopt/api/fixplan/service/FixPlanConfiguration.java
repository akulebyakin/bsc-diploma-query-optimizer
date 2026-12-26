package io.github.akulebyakin.qopt.api.fixplan.service;

import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

import io.github.akulebyakin.qopt.api.fixplan.persistence.PullRequestRows;
import io.github.akulebyakin.qopt.api.project.service.ProjectAccess;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.SecretCipher;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The parts of the fix plan that talk to GitHub (ADR 0092). */
@Configuration(proxyBeanMethods = false)
public class FixPlanConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    GitHubClient gitHubClient(@Value("${qopt.github.api-url:https://api.github.com}") String api, JsonMapper json) {
        return new GitHubClient(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .proxy(ProxySelector.getDefault()).followRedirects(HttpClient.Redirect.NEVER).build(), api, json);
    }

    /** The token is encrypted with the secret of the assistant's keys, for a purpose of its own. */
    @Bean
    RepositoryService repositoryService(PullRequestRows rows, GitHubClient github, ProjectAccess access,
            CurrentUser currentUser, @Value("${qopt.assistant.settings-secret:}") String secret,
            @Value("${qopt.security.oidc.client-secret:}") String clientSecret) {
        return new RepositoryService(rows, github, new SecretCipher(secret.isBlank() ? clientSecret : secret,
                SecretCipher.REPOSITORY_TOKENS), access, currentUser);
    }

    @Bean
    PullRequestService pullRequestService(PullRequestRows rows, FixPlanService plan, RepositoryService repositories,
            GitHubClient github, CurrentUser currentUser, Clock clock) {
        return new PullRequestService(rows, plan, repositories, github, currentUser, clock);
    }
}
