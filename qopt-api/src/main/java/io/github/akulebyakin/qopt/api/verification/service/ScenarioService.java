package io.github.akulebyakin.qopt.api.verification.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.verification.persistence.ScenarioVersionEntity;
import io.github.akulebyakin.qopt.api.verification.persistence.ScenarioVersionRepository;
import io.github.akulebyakin.qopt.api.verification.persistence.ScenarioVersionRow;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.verification.persistence.SuggestionFacts;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationRunRepository;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.scenario.Scenario;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stored scenario versions of a suggestion (ADR 0026 stage 2, ADR 0042): list them with the draft to edit, and store
 * a new version after the document passed {@link ScenarioRules}. Versions are never changed.
 */
@Service
public class ScenarioService {

    private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {
    };

    private final ScenarioVersionRepository versions;
    private final VerificationRunRepository runs;
    private final CurrentUser currentUser;
    private final JsonMapper json;

    public ScenarioService(ScenarioVersionRepository versions, VerificationRunRepository runs,
            CurrentUser currentUser, JsonMapper json) {
        this.versions = versions;
        this.runs = runs;
        this.currentUser = currentUser;
        this.json = json;
    }

    /** Versions of the suggestion, newest first, and the scenario of its newest finished verification. */
    @Transactional(readOnly = true)
    public ScenarioListView list(long suggestionId) {
        suggestion(suggestionId);
        List<ScenarioVersionView> items = versions.findBySuggestion(suggestionId).stream()
                .map(ScenarioService::view).toList();
        List<Object[]> latest = versions.findLatestRunScenario(suggestionId);
        if (latest.isEmpty()) {
            return new ScenarioListView(null, null, items);
        }
        Object[] row = latest.getFirst();
        return new ScenarioListView(json.readValue((String) row[1], OBJECT), ((Number) row[0]).longValue(), items);
    }

    /**
     * Stores the document as the next version of the suggestion's scenario.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown suggestion, {@code SUGGESTION_MERGED} for a merged
     *                      duplicate, {@code INVALID_SCENARIO} for a document that fails the schema or whose change is
     *                      not the suggestion's
     */
    @Transactional
    public ScenarioVersionView create(long suggestionId, String name, Map<String, Object> document) {
        SuggestionFacts suggestion = suggestion(suggestionId);
        if (suggestion.mergedIntoId() != null) {
            throw new ApiException(ErrorCode.SUGGESTION_MERGED,
                    "suggestion " + suggestionId + " was merged into suggestion " + suggestion.mergedIntoId());
        }
        String text = json.writeValueAsString(document);
        Scenario scenario = ScenarioRules.read(text);
        ScenarioRules.requireSameChange(scenario, suggestion.kind(), suggestion.change(), suggestion.beforeSql());
        int next = versions.findLastVersion(suggestionId) + 1;
        try {
            ScenarioVersionEntity saved = versions.saveAndFlush(new ScenarioVersionEntity(suggestion.projectId(),
                    suggestionId, next, name == null || name.isBlank() ? null : name.strip(), document,
                    scenario.sha256(), currentUser.id().orElse(null)));
            return view(versions.findRow(saved.getId()).orElseThrow());
        } catch (DataIntegrityViolationException e) {
            // two users stored a version of the same suggestion at the same moment (unique version number)
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "another version was stored at the same time; retry");
        }
    }

    /**
     * The stored version, which must belong to the suggestion; used when a verification is started from it.
     *
     * @return empty when there is no such version of this suggestion
     */
    @Transactional(readOnly = true)
    public Optional<ScenarioVersionView> find(long suggestionId, long versionId) {
        return versions.findRow(versionId).filter(v -> v.recommendationId() == suggestionId)
                .map(ScenarioService::view);
    }

    private SuggestionFacts suggestion(long suggestionId) {
        return runs.findSuggestion(suggestionId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "unknown suggestion"));
    }

    static ScenarioVersionView view(ScenarioVersionRow r) {
        return new ScenarioVersionView(r.id(), r.recommendationId(), r.version(), r.name(), r.document(),
                r.documentSha256(), r.createdAt(), r.createdBy());
    }
}
