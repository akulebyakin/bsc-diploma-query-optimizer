package io.github.akulebyakin.qopt.commons.suggestion;

/**
 * One element of {@code orm_fix_recommendation.orm_changes}, part of the data contract between the services:
 * qopt-worker writes the array and qopt-api reads it, so both use this record (ADR 0033; structure in
 * docs/database/data-dictionary.md). Before, each service declared its own record, the two drifted apart and every N+1
 * suggestion written by the worker failed to load in qopt-api (defect E2E-1).
 *
 * @param type    kind of change, one of {@link #BATCH_SIZE}, {@link #DEFAULT_BATCH_FETCH_SIZE}, {@link #JOIN_FETCH},
 *                {@link #GROUP_BY_QUERY}, {@link #FIND_ALL_BY_ID}, {@link #ENTITY_GRAPH}
 * @param target  what the change applies to; the worker names the association by table and foreign key, e.g.
 *                {@code pets -> visits.pet_id}, because entity names are not visible in SQL
 * @param snippet code that can be pasted as it is (an annotation, a property line, a JPQL fragment), never prose:
 *                qopt-api shows it as the change and as an added line of the diff
 */
public record OrmChange(String type, String target, String snippet) {

    /** {@code @BatchSize} on the collection of the parent entity. */
    public static final String BATCH_SIZE = "BATCH_SIZE";
    /** Hibernate's global {@code default_batch_fetch_size}. */
    public static final String DEFAULT_BATCH_FETCH_SIZE = "DEFAULT_BATCH_FETCH_SIZE";
    /** {@code JOIN FETCH} of the association in the parent query. */
    public static final String JOIN_FETCH = "JOIN_FETCH";
    /** One {@code GROUP BY} query instead of an aggregate query per parent row (ADR 0071). */
    public static final String GROUP_BY_QUERY = "GROUP_BY_QUERY";
    /** One query for all ids instead of {@code findById} in a loop (ADR 0098); no association is involved. */
    public static final String FIND_ALL_BY_ID = "FIND_ALL_BY_ID";
    /** {@code @EntityGraph} on the repository method that reads the parent (ADR 0105). */
    public static final String ENTITY_GRAPH = "ENTITY_GRAPH";
}
