package io.github.akulebyakin.qopt.api.assistant.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;

import io.github.akulebyakin.qopt.api.assistant.persistence.UsageCounters;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

/**
 * Per-user limits (ADR 0046): {@code requestsPerMinute} messages in a fixed minute window and {@code dailyTokenBudget}
 * tokens per UTC day, both in Redis so that every API instance counts together. A refusal is 429 with
 * {@code retryAfterSeconds}, which the error handler also sends as {@code Retry-After}.
 */
public class UsageLimits {

    /** Problem member that the error handler turns into the {@code Retry-After} header. */
    public static final String RETRY_AFTER = "retryAfterSeconds";

    private final UsageCounters counters;
    private final AssistantProperties properties;
    private final Clock clock;

    public UsageLimits(UsageCounters counters, AssistantProperties properties, Clock clock) {
        this.counters = counters;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Counts the message and refuses it when a limit is reached.
     *
     * @throws ApiException {@code ASSISTANT_RATE_LIMITED} or {@code ASSISTANT_BUDGET_EXCEEDED}
     */
    public void admit(long userId) {
        Instant now = clock.instant();
        long epochSecond = now.getEpochSecond();
        long minute = epochSecond / 60;
        long used = counters.tokensUsed(userId, day(now));
        if (used >= properties.dailyTokenBudget()) {
            long toMidnight = Duration.between(now, LocalDate.ofInstant(now, ZoneOffset.UTC).plusDays(1)
                    .atStartOfDay(ZoneOffset.UTC).toInstant()).toSeconds();
            throw new ApiException(ErrorCode.ASSISTANT_BUDGET_EXCEEDED, "daily token budget spent",
                    Map.of(RETRY_AFTER, Math.max(1, toMidnight)));
        }
        if (counters.countMessage(userId, minute) > properties.requestsPerMinute()) {
            throw new ApiException(ErrorCode.ASSISTANT_RATE_LIMITED, "too many messages this minute",
                    Map.of(RETRY_AFTER, Math.max(1, 60 - epochSecond % 60)));
        }
    }

    public void spend(long userId, long tokens) {
        if (tokens > 0) {
            counters.addTokens(userId, day(clock.instant()), tokens);
        }
    }

    static String day(Instant instant) {
        return LocalDate.ofInstant(instant, ZoneOffset.UTC).toString();
    }
}
