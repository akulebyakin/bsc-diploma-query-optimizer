package io.github.akulebyakin.qopt.protocol;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The data access configuration of the application, read once after start (ADR 0064): selected Hibernate settings
 * and the mapping of entities and associations. It carries names and settings only, never data or credentials: the
 * collector sends only the keys of {@link #SETTINGS}.
 *
 * @param protocolVersion   {@link Protocol#VERSION} of the sender
 * @param appName           name of the target application
 * @param collectorVersion  version of the collector
 * @param sentAtEpochMillis time the report was sent, epoch milliseconds
 * @param ormVersion        version of the ORM (e.g. {@code Hibernate 6.6.18.Final}), null if unknown
 * @param openInView        true if the web layer keeps the persistence context open while the view renders
 *                          (Spring's {@code OpenEntityManagerInViewInterceptor} is registered)
 * @param settings          values of the keys of {@link #SETTINGS} that are set; a key that is not set is absent
 * @param entities          mapped entities
 * @param associations      associations and element collections of the entities
 */
public record MappingReport(
        int protocolVersion,
        String appName,
        String collectorVersion,
        long sentAtEpochMillis,
        String ormVersion,
        boolean openInView,
        Map<String, String> settings,
        List<EntityMapping> entities,
        List<AssociationMapping> associations) {

    /** The only settings a report may carry. */
    public static final List<String> SETTINGS = List.of(
            "hibernate.jdbc.batch_size",
            "hibernate.order_inserts",
            "hibernate.order_updates",
            "hibernate.default_batch_fetch_size",
            "hibernate.query.fail_on_pagination_over_collection_fetch",
            "hibernate.query.in_clause_parameter_padding");

    public MappingReport {
        Objects.requireNonNull(appName, "appName");
        Objects.requireNonNull(collectorVersion, "collectorVersion");
        settings = Map.copyOf(settings);
        entities = List.copyOf(entities);
        associations = List.copyOf(associations);
    }

    /** How the identifier of new rows is generated. */
    public enum IdGeneration {
        /** identity or serial column: the row must be inserted to learn its id */
        IDENTITY,
        /** database sequence */
        SEQUENCE,
        /** table-based generator */
        TABLE,
        /** UUID generated in the application */
        UUID,
        /** set by the application */
        ASSIGNED,
        /** any other generator */
        OTHER
    }

    /** Kind of an association, as in the JPA metamodel. */
    public enum AssociationKind {
        MANY_TO_ONE, ONE_TO_ONE, ONE_TO_MANY, MANY_TO_MANY, ELEMENT_COLLECTION
    }

    /** When the associated rows are loaded. */
    public enum Fetch {
        /** with the owner (JPA {@code FetchType.EAGER}) */
        EAGER,
        /** on first access (JPA {@code FetchType.LAZY}) */
        LAZY
    }

    /**
     * One entity.
     *
     * @param name           entity name (simple class name unless renamed)
     * @param className      fully qualified class name
     * @param table          table the entity is stored in, as the ORM names it in SQL
     * @param idGeneration   generator of the identifier
     * @param sequence       sequence name for {@link IdGeneration#SEQUENCE}, else null
     * @param allocationSize ids reserved per sequence call for {@link IdGeneration#SEQUENCE}, else 0
     * @param batchSize      batch size for loading this entity by id ({@code @BatchSize}), 0 if not set
     */
    public record EntityMapping(String name, String className, String table, IdGeneration idGeneration,
                                String sequence, int allocationSize, int batchSize) {

        public EntityMapping {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(table, "table");
            Objects.requireNonNull(idGeneration, "idGeneration");
        }
    }

    /**
     * One association or element collection.
     *
     * @param entity      owning entity name
     * @param attribute   attribute name
     * @param kind        kind of the association
     * @param fetch       when the associated rows are loaded
     * @param targetTable table of the associated rows (of the target entity, or of the element collection)
     * @param joinTable   join table of a many-to-many or unidirectional one-to-many association, else null
     * @param batchSize   batch size for loading the collection or target ({@code @BatchSize}), 0 if not set
     * @param mappedBy    attribute of the target entity that owns the association; null on the owning side
     * @param declaredFetch what the code asks for: it differs from {@code fetch} where the ORM cannot be lazy (ADR 0105)
     * @param keyColumn   column of the loaded table that a separate query for this association compares; null if it
     *                    has several or is unknown
     */
    public record AssociationMapping(String entity, String attribute, AssociationKind kind, Fetch fetch,
                                     String targetTable, String joinTable, int batchSize, String mappedBy,
                                     Fetch declaredFetch, String keyColumn) {

        /** As reported before ADR 0105. */
        public AssociationMapping(String entity, String attribute, AssociationKind kind, Fetch fetch,
                                  String targetTable, String joinTable, int batchSize) {
            this(entity, attribute, kind, fetch, targetTable, joinTable, batchSize, null, null, null);
        }

        public AssociationMapping {
            Objects.requireNonNull(entity, "entity");
            Objects.requireNonNull(attribute, "attribute");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(fetch, "fetch");
            Objects.requireNonNull(targetTable, "targetTable");
        }

        /**
         * True for the side of a one-to-one without the foreign key. The ORM has to ask the database whether there is
         * a row, so it loads it at once and one by one.
         */
        public boolean inverseOneToOne() {
            return kind == AssociationKind.ONE_TO_ONE && mappedBy != null;
        }

        /** True for a to-many association or element collection. */
        public boolean collection() {
            return kind == AssociationKind.ONE_TO_MANY || kind == AssociationKind.MANY_TO_MANY
                    || kind == AssociationKind.ELEMENT_COLLECTION;
        }
    }
}
