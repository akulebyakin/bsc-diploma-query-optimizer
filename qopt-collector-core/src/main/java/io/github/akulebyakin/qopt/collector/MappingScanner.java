package io.github.akulebyakin.qopt.collector;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationKind;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.EntityMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.Fetch;
import io.github.akulebyakin.qopt.protocol.MappingReport.IdGeneration;
import io.github.akulebyakin.qopt.protocol.Protocol;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.PluralAttribute;
import jakarta.persistence.metamodel.SingularAttribute;
import jakarta.persistence.metamodel.Type;

/**
 * Reads the mapping of a JPA {@link EntityManagerFactory} into a {@link MappingReport} (ADR 0064). The JPA metamodel
 * gives entities and associations; the effective table names, id generators and fetch timing come from Hibernate's
 * runtime model, read by reflection so that one class serves Hibernate 6 and 7 without a compile dependency. Where
 * Hibernate is absent or a method is missing, the JPA annotations and defaults are used instead.
 *
 * <p>Fail-open (NFR6): {@link #scan} never throws; an attribute it cannot read is left out.
 */
public final class MappingScanner {

    private static final String SESSION_FACTORY = "org.hibernate.engine.spi.SessionFactoryImplementor";
    private static final int MAX_SETTING_LENGTH = 100;

    private MappingScanner() {
    }

    /**
     * The report of one or more entity manager factories of the application, or empty if none could be read.
     *
     * @param factories  the application's factories
     * @param appName    application name
     * @param openInView true if the web layer keeps the persistence context open while the view renders
     */
    public static Optional<MappingReport> scan(List<EntityManagerFactory> factories, String appName,
                                               boolean openInView) {
        try {
            Map<String, String> settings = new LinkedHashMap<>();
            List<EntityMapping> entities = new ArrayList<>();
            List<AssociationMapping> associations = new ArrayList<>();
            for (EntityManagerFactory emf : factories) {
                scanFactory(emf, settings, entities, associations);
            }
            if (entities.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new MappingReport(Protocol.VERSION, CollectorConfig.nameOrDefault(appName),
                    Collector.VERSION, System.currentTimeMillis(), ormVersion(), openInView, settings, entities,
                    associations));
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            CollectorDiagnostics.internalError(t);
            return Optional.empty();
        }
    }

    private static void scanFactory(EntityManagerFactory emf, Map<String, String> settings,
                                    List<EntityMapping> entities, List<AssociationMapping> associations) {
        Map<String, Object> properties = emf.getProperties();
        for (String key : MappingReport.SETTINGS) {
            Object value = properties.get(key);
            if (value != null && !settings.containsKey(key)) {
                String text = value.toString().trim();
                settings.put(key, text.length() > MAX_SETTING_LENGTH ? text.substring(0, MAX_SETTING_LENGTH) : text);
            }
        }
        Object metamodel = hibernateMetamodel(emf);
        for (EntityType<?> type : emf.getMetamodel().getEntities()) {
            Class<?> javaType = type.getJavaType();
            Object persister = metamodel == null ? null
                    : call(metamodel, "getEntityDescriptor", new Class<?>[] {Class.class}, javaType);
            entities.add(entity(type, persister));
            for (Attribute<?, ?> attribute : type.getDeclaredAttributes()) {
                try {
                    association(type, attribute, persister, metamodel).ifPresent(associations::add);
                } catch (RuntimeException e) {
                    CollectorDiagnostics.debug("qopt mapping: attribute skipped (" + e.getClass().getName() + ")");
                }
            }
        }
    }

    private static EntityMapping entity(EntityType<?> type, Object persister) {
        Class<?> javaType = type.getJavaType();
        String table = tableOf(persister, javaType, type.getName());
        IdGeneration generation = null;
        String sequence = null;
        int allocationSize = 0;
        Object generator = persister == null ? null
                : Optional.ofNullable(call(persister, "getGenerator"))
                        .orElseGet(() -> call(persister, "getIdentifierGenerator"));
        if (generator != null) {
            String name = generator.getClass().getName();
            if (name.endsWith("IdentityGenerator")) {
                generation = IdGeneration.IDENTITY;
            } else if (name.endsWith("SequenceStyleGenerator")) {
                Object structure = call(generator, "getDatabaseStructure");
                boolean physicalSequence = structure != null
                        && Boolean.TRUE.equals(call(structure, "isPhysicalSequence"));
                generation = structure == null || physicalSequence ? IdGeneration.SEQUENCE : IdGeneration.TABLE;
                Object physicalName = structure == null ? null : call(structure, "getPhysicalName");
                sequence = physicalName != null ? physicalName.toString()
                        : structure == null ? null : (String) call(structure, "getName");
                Object optimizer = call(generator, "getOptimizer");
                Object increment = optimizer == null ? null : call(optimizer, "getIncrementSize");
                allocationSize = increment instanceof Integer i ? i : 0;
            } else if (name.endsWith("TableGenerator")) {
                generation = IdGeneration.TABLE;
            } else if (name.contains("Uuid") || name.contains("UUID")) {
                generation = IdGeneration.UUID;
            } else if (name.endsWith(".Assigned")) {
                generation = IdGeneration.ASSIGNED;
            } else {
                generation = IdGeneration.OTHER;
            }
        }
        if (generation == null) {
            AnnotatedElement id = idMember(type);
            GeneratedValue generated = id == null ? null : id.getAnnotation(GeneratedValue.class);
            if (generated == null) {
                generation = IdGeneration.ASSIGNED;
            } else if (generated.strategy() == GenerationType.IDENTITY) {
                generation = IdGeneration.IDENTITY;
            } else if (generated.strategy() == GenerationType.TABLE) {
                generation = IdGeneration.TABLE;
            } else if (generated.strategy() == GenerationType.UUID) {
                generation = IdGeneration.UUID;
            } else {
                generation = IdGeneration.SEQUENCE;
                SequenceGenerator sg = id.getAnnotation(SequenceGenerator.class);
                if (sg == null) {
                    sg = javaType.getAnnotation(SequenceGenerator.class);
                }
                allocationSize = sg == null ? 50 : sg.allocationSize();
                sequence = sg == null || sg.sequenceName().isEmpty() ? null : sg.sequenceName();
            }
        }
        Object batch = persister == null ? null : call(persister, "getBatchSize");
        return new EntityMapping(type.getName(), javaType.getName(), table, generation, sequence, allocationSize,
                batch instanceof Integer b && b > 1 ? b : 0);
    }

    private static Optional<AssociationMapping> association(EntityType<?> owner, Attribute<?, ?> attribute,
                                                            Object persister, Object metamodel) {
        AssociationKind kind = switch (attribute.getPersistentAttributeType()) {
            case MANY_TO_ONE -> AssociationKind.MANY_TO_ONE;
            case ONE_TO_ONE -> AssociationKind.ONE_TO_ONE;
            case ONE_TO_MANY -> AssociationKind.ONE_TO_MANY;
            case MANY_TO_MANY -> AssociationKind.MANY_TO_MANY;
            case ELEMENT_COLLECTION -> AssociationKind.ELEMENT_COLLECTION;
            default -> null;
        };
        if (kind == null) {
            return Optional.empty();
        }
        Fetch fetch = hibernateFetch(persister, attribute.getName())
                .orElseGet(() -> annotationFetch(attribute.getJavaMember(), kind));
        Type<?> target = attribute instanceof PluralAttribute<?, ?, ?> plural ? plural.getElementType()
                : ((SingularAttribute<?, ?>) attribute).getType();
        String targetTable = target instanceof EntityType<?> entity
                ? tableOf(metamodel == null ? null : call(metamodel, "getEntityDescriptor",
                        new Class<?>[] {Class.class}, entity.getJavaType()), entity.getJavaType(), entity.getName())
                : null;
        Object mapping = persister == null ? null
                : call(persister, "findAttributeMapping", new Class<?>[] {String.class}, attribute.getName());
        String joinTable = null;
        int batchSize = 0;
        if (attribute instanceof PluralAttribute<?, ?, ?>) {
            String role = owner.getJavaType().getName() + "." + attribute.getName();
            Object collection = metamodel == null ? null
                    : call(metamodel, "getCollectionDescriptor", new Class<?>[] {String.class}, role);
            Object table = collection == null ? null : call(collection, "getTableName");
            String collectionTable = table == null ? null : table.toString();
            if (kind == AssociationKind.ELEMENT_COLLECTION) {
                targetTable = collectionTable;
            } else if (collectionTable != null && !collectionTable.equals(targetTable)) {
                joinTable = collectionTable;
            }
            Object batch = collection == null ? null : call(collection, "getBatchSize");
            batchSize = batch instanceof Integer b && b > 1 ? b : 0;
        }
        if (targetTable == null) {
            return Optional.empty();
        }
        return Optional.of(new AssociationMapping(owner.getName(), attribute.getName(), kind, fetch, targetTable,
                joinTable, batchSize, mappedBy(attribute.getJavaMember()),
                annotationFetch(attribute.getJavaMember(), kind), keyColumn(mapping)));
    }

    /**
     * The column that a separate query for the association compares: the foreign key where the loaded rows hold it,
     * otherwise the key that this entity's foreign key points to.
     */
    private static String keyColumn(Object mapping) {
        Object key = call(mapping, "getKeyDescriptor"); // a collection
        boolean here = false;
        if (key == null) {
            key = call(mapping, "getForeignKeyDescriptor");
            Object side = call(mapping, "getSideNature");
            if (side == null) {
                return null;
            }
            here = "KEY".equals(side.toString());
        }
        Object part = call(key, here ? "getTargetPart" : "getKeyPart");
        if (!Integer.valueOf(1).equals(call(part, "getJdbcTypeCount"))) {
            return null;
        }
        Object column = call(call(part, "getSelectable", new Class<?>[] {int.class}, 0), "getSelectionExpression");
        return column == null || column.toString().isBlank() ? null : column.toString();
    }

    private static String mappedBy(Member member) {
        if (!(member instanceof AnnotatedElement element)) {
            return null;
        }
        OneToOne oneToOne = element.getAnnotation(OneToOne.class);
        OneToMany oneToMany = element.getAnnotation(OneToMany.class);
        ManyToMany manyToMany = element.getAnnotation(ManyToMany.class);
        String name = oneToOne != null ? oneToOne.mappedBy() : oneToMany != null ? oneToMany.mappedBy()
                : manyToMany != null ? manyToMany.mappedBy() : "";
        return name.isEmpty() ? null : name;
    }

    /** Effective fetch timing from Hibernate's attribute mapping ({@code IMMEDIATE} or {@code DELAYED}). */
    private static Optional<Fetch> hibernateFetch(Object persister, String attribute) {
        if (persister == null) {
            return Optional.empty();
        }
        Object mapping = call(persister, "findAttributeMapping", new Class<?>[] {String.class}, attribute);
        Object options = mapping == null ? null : call(mapping, "getMappedFetchOptions");
        Object timing = options == null ? null : call(options, "getTiming");
        if (timing == null) {
            return Optional.empty();
        }
        return Optional.of("IMMEDIATE".equals(timing.toString()) ? Fetch.EAGER : Fetch.LAZY);
    }

    /** JPA defaults: to-one associations are EAGER, to-many and element collections LAZY. */
    static Fetch annotationFetch(Member member, AssociationKind kind) {
        FetchType declared = null;
        if (member instanceof AnnotatedElement element) {
            ManyToOne manyToOne = element.getAnnotation(ManyToOne.class);
            OneToOne oneToOne = element.getAnnotation(OneToOne.class);
            OneToMany oneToMany = element.getAnnotation(OneToMany.class);
            ManyToMany manyToMany = element.getAnnotation(ManyToMany.class);
            ElementCollection elements = element.getAnnotation(ElementCollection.class);
            if (manyToOne != null) {
                declared = manyToOne.fetch();
            } else if (oneToOne != null) {
                declared = oneToOne.fetch();
            } else if (oneToMany != null) {
                declared = oneToMany.fetch();
            } else if (manyToMany != null) {
                declared = manyToMany.fetch();
            } else if (elements != null) {
                declared = elements.fetch();
            }
        }
        if (declared == null) {
            declared = kind == AssociationKind.MANY_TO_ONE || kind == AssociationKind.ONE_TO_ONE
                    ? FetchType.EAGER : FetchType.LAZY;
        }
        return declared == FetchType.EAGER ? Fetch.EAGER : Fetch.LAZY;
    }

    private static String tableOf(Object persister, Class<?> javaType, String entityName) {
        Object table = persister == null ? null : call(persister, "getTableName");
        if (table != null) {
            return table.toString();
        }
        Table annotation = javaType.getAnnotation(Table.class);
        return annotation != null && !annotation.name().isEmpty() ? annotation.name() : entityName;
    }

    private static AnnotatedElement idMember(ManagedType<?> type) {
        for (Attribute<?, ?> attribute : type.getAttributes()) {
            if (attribute.getJavaMember() instanceof AnnotatedElement element && element.isAnnotationPresent(Id.class)) {
                return element;
            }
        }
        return null;
    }

    private static Object hibernateMetamodel(EntityManagerFactory emf) {
        try {
            Class<?> sessionFactory = Class.forName(SESSION_FACTORY, false, emf.getClass().getClassLoader());
            Object sf = emf.unwrap(sessionFactory);
            return call(sf, "getMappingMetamodel");
        } catch (ClassNotFoundException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static String ormVersion() {
        try {
            Class<?> version = Class.forName("org.hibernate.Version");
            Object v = version.getMethod("getVersionString").invoke(null);
            return v == null ? null : "Hibernate " + v;
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    private static Object call(Object target, String method) {
        return call(target, method, new Class<?>[0]);
    }

    /** Calls a public method by name; null if it does not exist or fails. */
    static Object call(Object target, String method, Class<?>[] types, Object... args) {
        if (target == null) {
            return null;
        }
        try {
            Method m = target.getClass().getMethod(method, types);
            return m.invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }
}
