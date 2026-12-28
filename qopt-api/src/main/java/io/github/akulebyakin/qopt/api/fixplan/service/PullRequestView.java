package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.api.fixplan.persistence.PullRequestRow;

/**
 * The newest change that was started with "Create pull request" (ADR 0092).
 *
 * @param startedBy masked name; null when the account is gone
 * @param url the pull request, or the workflow run before there is one; null when no run was started
 */
public record PullRequestView(PullRequestStatus status, PullRequestFailure failure, PullRequestChecks checks,
        Integer number, String url, Instant startedAt, String startedBy, List<Long> fixIds) {

    public PullRequestView {
        fixIds = List.copyOf(fixIds);
    }

    static PullRequestView of(PullRequestRow row) {
        return new PullRequestView(PullRequestStatus.valueOf(row.status()),
                row.failure() == null ? null : PullRequestFailure.valueOf(row.failure()),
                PullRequestChecks.valueOf(row.checks()), row.number(), row.url(), row.startedAt(), row.startedByName(),
                row.fixIds());
    }
}
