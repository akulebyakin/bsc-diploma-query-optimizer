package io.github.akulebyakin.qopt.api.suggestion.persistence;

/**
 * One element of {@code orm_fix_recommendation.orm_changes} (structure in docs/database/data-dictionary.md): the kind
 * of change, the entity association it targets and a code snippet.
 */
public record OrmChange(String type, String target, String snippet) {
}
