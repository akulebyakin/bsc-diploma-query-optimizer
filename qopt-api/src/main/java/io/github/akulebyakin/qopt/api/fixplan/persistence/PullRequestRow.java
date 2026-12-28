package io.github.akulebyakin.qopt.api.fixplan.persistence;

import java.time.Instant;
import java.util.List;

/**
 * A row of {@code fix_pull_request} with its fixes (V42, ADR 0092). Status, failure and checks are the names of the
 * enums of the service.
 */
public record PullRequestRow(long id, String repository, String baseBranch, String branch, String status,
        String failure, String checks, Long runId, Integer number, String url, Instant startedAt, Long startedBy,
        String startedByName, Instant finishedAt, List<Long> fixIds) {

    public PullRequestRow {
        fixIds = List.copyOf(fixIds);
    }
}
