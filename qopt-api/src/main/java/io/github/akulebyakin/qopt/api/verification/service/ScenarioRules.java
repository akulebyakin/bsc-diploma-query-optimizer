package io.github.akulebyakin.qopt.api.verification.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.scenario.InvalidScenarioException;
import io.github.akulebyakin.qopt.scenario.Scenario;
import io.github.akulebyakin.qopt.scenario.ScenarioReader;

/**
 * What a stored scenario may be (ADR 0042): a valid document of schema version 1 (the reader of the headless runner,
 * ADR 0026) whose change is the suggestion's. The API compares what it knows (kind, index DDL, replayed or child
 * statement); the worker compares the whole change again when it runs the version, because the parent statement and
 * parent key of an N+1 fix are derived from the recorded workload at that time.
 */
public final class ScenarioRules {

    /** Problem property with the list of messages of a refused document. */
    public static final String ERRORS = "scenarioErrors";

    private ScenarioRules() {
    }

    /**
     * Reads the document.
     *
     * @throws ApiException {@code INVALID_SCENARIO} with the schema's or the engine's messages
     */
    public static Scenario read(String document) {
        try {
            return ScenarioReader.read(document);
        } catch (InvalidScenarioException e) {
            throw invalid(e.problems());
        }
    }

    /**
     * Checks that the scenario's change is the suggestion's.
     *
     * @param ddl       the suggestion's index DDL; ignored for other kinds
     * @param beforeSql the suggestion's statement: the replayed statement of an index, the child statement of an N+1
     * @throws ApiException {@code INVALID_SCENARIO} naming every difference
     */
    public static void requireSameChange(Scenario scenario, RecommendationKind kind, String ddl, String beforeSql) {
        List<String> problems = new ArrayList<>();
        if (kind != RecommendationKind.CREATE_INDEX && kind != RecommendationKind.N_PLUS_ONE_FIX) {
            throw invalid(List.of("the verification job replays index and N+1 suggestions only; this suggestion is "
                    + kind));
        }
        if (!kind.name().equals(scenario.kind())) {
            throw invalid(List.of("change.kind is " + scenario.kind() + " but the suggestion is " + kind));
        }
        if (scenario.index() != null) {
            if (!scenario.index().ddl().equals(ddl)) {
                problems.add("change.ddl differs from the suggestion's index: " + ddl);
            }
            for (FocusedStatement statement : scenario.index().statements()) {
                if (!statement.sql().equals(beforeSql)) {
                    problems.add("change.statements: every statement must be the suggestion's statement: " + beforeSql);
                    break;
                }
            }
        } else if (!scenario.nPlusOne().childSql().equals(beforeSql)) {
            problems.add("change.childSql differs from the suggestion's repeated statement: " + beforeSql);
        }
        if (!problems.isEmpty()) {
            throw invalid(problems);
        }
    }

    static ApiException invalid(List<String> problems) {
        return new ApiException(ErrorCode.INVALID_SCENARIO, "the scenario is not valid for this suggestion",
                Map.of(ERRORS, List.copyOf(problems)));
    }
}
