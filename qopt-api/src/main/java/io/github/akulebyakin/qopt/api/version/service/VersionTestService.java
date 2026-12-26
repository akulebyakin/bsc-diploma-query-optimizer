package io.github.akulebyakin.qopt.api.version.service;

import java.util.Comparator;
import java.util.List;

import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.version.persistence.VersionTestReads;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Reads the results of version tests, which ran outside the platform (ADR 0093). */
@Service
public class VersionTestService {

    /** Newest pairs of versions in the list. */
    static final int NEWEST_PAIRS = 100;

    private static final Comparator<VersionTests.Test> WORSE_FIRST = Comparator
            .comparing((VersionTests.Test t) -> !"DIFFERENT_RESULT".equals(t.outcome()))
            .thenComparing(t -> t.report().time().ratio(), Comparator.reverseOrder())
            .thenComparing(VersionTests.Test::measure);

    private final VersionTestReads reads;
    private final ProjectService projects;
    private final JsonMapper json;

    public VersionTestService(VersionTestReads reads, ProjectService projects, JsonMapper json) {
        this.reads = reads;
        this.projects = projects;
        this.json = json;
    }

    /**
     * Pairs of versions with tests, the last tested first.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public List<VersionTests.Pair> pairs(long projectId) {
        projects.requireExists(projectId);
        return reads.pairs(projectId, NEWEST_PAIRS).stream()
                .map(p -> new VersionTests.Pair(p.before(), p.after(), p.scenarios(), p.lastTestedAt())).toList();
    }

    /**
     * The tests of two versions; versions that were not tested give no tests.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public VersionTests tests(long projectId, String before, String after) {
        projects.requireExists(projectId);
        List<VersionTests.Test> tests = reads.tests(projectId, before, after).stream()
                .map(t -> new VersionTests.Test(t.scenario(), t.measure(), t.outcome(), t.testedAt(),
                        json.readValue(t.report(), VersionTests.Report.class)))
                .sorted(WORSE_FIRST).toList();
        return new VersionTests(before, after, tests,
                tests.isEmpty() ? List.of() : reads.notTested(projectId, before, after));
    }
}
