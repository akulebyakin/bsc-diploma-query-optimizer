package io.github.akulebyakin.qopt.worker.assistant;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the AI assistant ({@code qopt.assistant.*}, ADR 0027 and its amendment of 2026-11-30).
 *
 * @param enabled             off by default; when on, the assistant runs after every analysis of a project
 * @param provider            {@code recorded}: answers read from {@code answers-dir}, the only provider today
 * @param answersDir          folder of recorded answers, one file {@code <prompt sha256>.json} per prompt
 * @param maxProblemsPerRun   budget per project and analysis run: at most this many problems are asked about
 */
@ConfigurationProperties("qopt.assistant")
public record AssistantProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("recorded") String provider,
        String answersDir,
        @DefaultValue("5") int maxProblemsPerRun) {

    public AssistantProperties {
        if (maxProblemsPerRun < 1) {
            throw new IllegalArgumentException("qopt.assistant.max-problems-per-run must be at least 1");
        }
        if (!"recorded".equals(provider)) {
            throw new IllegalArgumentException("qopt.assistant.provider must be recorded (no other provider yet)");
        }
    }
}
