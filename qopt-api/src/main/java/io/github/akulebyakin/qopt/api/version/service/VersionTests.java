package io.github.akulebyakin.qopt.api.version.service;

import io.github.akulebyakin.qopt.api.version.persistence.VersionTestReads.StoredTest;

import java.util.List;

/**
 * What the tests of two versions under equal conditions say (operation {@code getVersionTests}, ADR 0091).
 *
 * @param tests     the newest test of each scenario: another result first, then the slower ones
 * @param notTested names of recorded work that uses a changed query and was not tested
 */
public record VersionTests(String before, String after, List<StoredTest> tests, List<String> notTested) {
}
