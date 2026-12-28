package io.github.akulebyakin.qopt.api.fixplan.web;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.fixplan.service.GitHubClient;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Component;

/**
 * What a browser session remembers of its way through GitHub (ADR 0102): the step it was sent for, so that an answer
 * nobody asked for is not taken, and the person's token, which ends with the session and never reaches the browser.
 */
@Component
public class GitHubSession {

    /** Why the browser was sent to GitHub. */
    public enum Purpose {
        REGISTER, SIGN_IN
    }

    /** One way to GitHub and back. */
    public record Step(Purpose purpose, long projectId, String state) {
    }

    private static final String STEP = "qopt.github.step";
    private static final String TOKEN = "qopt.github.token";
    private static final String TOKEN_END = "qopt.github.token-end";
    private static final int PARTS = 3;

    private final HttpServletRequest request;
    private final Clock clock;

    /** @param request proxy of the current request */
    public GitHubSession(HttpServletRequest request, Clock clock) {
        this.request = request;
        this.clock = clock;
    }

    /** Starts a way to GitHub; an earlier one of this session does not count any more. */
    public String begin(Purpose purpose, long projectId) {
        String state = UUID.randomUUID().toString();
        request.getSession().setAttribute(STEP, purpose + " " + projectId + " " + state);
        return state;
    }

    /** The step that waits for GitHub; asking for it ends it. */
    public Optional<Step> end() {
        Optional<Step> step = attribute(STEP).map(value -> value.split(" ", PARTS))
                .map(parts -> new Step(Purpose.valueOf(parts[0]), Long.parseLong(parts[1]), parts[2]));
        step.ifPresent(s -> request.getSession().removeAttribute(STEP));
        return step;
    }

    public void keep(GitHubClient.Token token) {
        HttpSession session = request.getSession();
        session.setAttribute(TOKEN, token.value());
        session.setAttribute(TOKEN_END, token.expiresAt().toString());
    }

    public void forgetToken() {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(TOKEN);
            session.removeAttribute(TOKEN_END);
        }
    }

    /** The token of the person at GitHub, while it is valid. */
    public Optional<String> userToken() {
        return attribute(TOKEN).filter(t -> attribute(TOKEN_END).map(Instant::parse)
                .filter(end -> end.isAfter(clock.instant())).isPresent());
    }

    private Optional<String> attribute(String name) {
        HttpSession session = request.getSession(false);
        return Optional.ofNullable(session == null ? null : (String) session.getAttribute(name));
    }
}
