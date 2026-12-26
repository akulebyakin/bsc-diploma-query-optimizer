package io.github.akulebyakin.qopt.api.version.service;

import java.util.Comparator;
import java.util.List;

import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.version.persistence.VersionTestReads;
import io.github.akulebyakin.qopt.api.version.persistence.VersionTestReads.StoredTest;
import io.github.akulebyakin.qopt.api.version.persistence.VersionTestReads.TestedPair;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the results of version tests, which ran outside the platform (ADR 0091). */
@Service
public class VersionTestService {

    /** Newest pairs of versions in the list. */
    static final int NEWEST_PAIRS = 100;

    private static final Comparator<StoredTest> WORSE_FIRST = Comparator
            .comparing((StoredTest t) -> !"DIFFERENT_RESULT".equals(t.outcome()))
            .thenComparing(t -> t.report().time().ratio(), Comparator.reverseOrder())
            .thenComparing(StoredTest::measure);

    private final VersionTestReads reads;
    private final ProjectService projects;

    public VersionTestService(VersionTestReads reads, ProjectService projects) {
        this.reads = reads;
        this.projects = projects;
    }

    /**
     * Pairs of versions with tests, the last tested first.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public List<TestedPair> pairs(long projectId) {
        projects.requireExists(projectId);
        return reads.pairs(projectId, NEWEST_PAIRS);
    }

    /**
     * The tests of two versions; versions that were not tested give no tests.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public VersionTests tests(long projectId, String before, String after) {
        projects.requireExists(projectId);
        List<StoredTest> tests = reads.tests(projectId, before, after).stream().sorted(WORSE_FIRST).toList();
        return new VersionTests(before, after, tests,
                tests.isEmpty() ? List.of() : reads.notTested(projectId, before, after));
    }
}
