package io.github.akulebyakin.qopt.api.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.security.OpenToGuests;
import io.github.akulebyakin.qopt.api.security.Action;
import jakarta.persistence.Entity;

import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Architecture rules of {@code docs/backend/architecture.md} section 4, checked on the production classes of
 * {@code qopt-api}. Packages are by feature ({@code role}, {@code project}, ...), each layered into {@code web},
 * {@code service} and {@code persistence}.
 */
@AnalyzeClasses(packages = "io.github.akulebyakin.qopt.api", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    static final String ROOT = "io.github.akulebyakin.qopt.api";
    static final Pattern FEATURE_LAYER = Pattern.compile(Pattern.quote(ROOT) + "\\.([a-z]+)\\.(web|service|persistence)(\\..*)?");

    /** {@code web} uses {@code service} but is used by nobody; {@code persistence} is used only by {@code service}. */
    @ArchTest
    static final ArchRule layers = layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("Web").definedBy(ROOT + ".(*).web..")
            .layer("Service").definedBy(ROOT + ".(*).service..")
            .layer("Persistence").definedBy(ROOT + ".(*).persistence..")
            .whereLayer("Web").mayNotBeAccessedByAnyLayer()
            .whereLayer("Service").mayOnlyBeAccessedByLayers("Web")
            // entity associations cross features (a snapshot belongs to a project), hence persistence -> persistence
            .whereLayer("Persistence").mayOnlyBeAccessedByLayers("Service", "Persistence");

    /**
     * {@code web} depends only on {@code service}, its DTOs and the shared API types (Jackson annotations included, for
     * optional members that are left out instead of sent as null), never on configuration; from the
     * security package only the access annotations ({@link Allowed}, {@link OpenToGuests}) and the matrix
     * ({@link Action}).
     */
    @ArchTest
    static final ArchRule webDependsOnlyOnServiceAndDto = classes().that().resideInAPackage(ROOT + ".*.web..")
            .should().onlyDependOnClassesThat(JavaClass.Predicates.resideInAnyPackage(
                    ROOT + ".*.web..", ROOT + ".*.service..", ROOT + ".error..", ROOT,
                    "io.github.akulebyakin.qopt.commons..", "java..", "jakarta..", "org.springframework..",
                    "io.swagger.v3.oas.annotations..", "com.fasterxml.jackson.annotation..")
                    .or(JavaClass.Predicates.belongToAnyOf(Allowed.class, OpenToGuests.class, Action.class)));

    /**
     * Every request handler states who may call it (ADR 0019): {@link Allowed} with an operation of the role matrix,
     * or {@link OpenToGuests}.
     */
    @ArchTest
    static final ArchRule everyHandlerDeclaresItsAccess = methods().that().areDeclaredInClassesThat()
            .areAnnotatedWith(RestController.class)
            .and().arePublic()
            .and().areMetaAnnotatedWith(RequestMapping.class)
            .should(declareAccess());

    /** {@code persistence} depends on nothing above it. */
    @ArchTest
    static final ArchRule persistenceKnowsNoUpperLayer = noClasses().that().resideInAPackage(ROOT + ".*.persistence..")
            .should().dependOnClassesThat().resideInAnyPackage(ROOT + ".*.web..", ROOT + ".*.service..",
                    ROOT + ".config..", ROOT + ".security..", ROOT + ".error..");

    /** A feature's {@code web} and {@code service} never use another feature's {@code persistence}. */
    @ArchTest
    static final ArchRule featuresUseOnlyTheirOwnPersistence = classes().that().resideInAnyPackage(
                    ROOT + ".*.web..", ROOT + ".*.service..")
            .should(useOnlyTheirOwnFeaturesPersistence());

    /** Entity classes never appear in controller signatures (parameters, return types, type arguments). */
    @ArchTest
    static final ArchRule noEntityInControllerSignatures = methods().that().areDeclaredInClassesThat()
            .areAnnotatedWith(RestController.class)
            .should(notMentionEntitiesInTheirSignature());

    /** Entities live in {@code persistence} packages only. */
    @ArchTest
    static final ArchRule entitiesLiveInPersistence = classes().that().areAnnotatedWith(Entity.class)
            .should().resideInAPackage(ROOT + ".*.persistence..");

    /** DTOs are records (ADR 0021). */
    @ArchTest
    static final ArchRule dtosAreRecords = classes().that().resideInAPackage(ROOT + ".*.web.dto..")
            .should(beRecords());

    /** Configuration comes in through {@code @ConfigurationProperties}; only config and security read the environment. */
    @ArchTest
    static final ArchRule onlyConfigAndSecurityReadTheEnvironment = noClasses().that()
            .resideOutsideOfPackages(ROOT + ".config..", ROOT + ".security..")
            .should().dependOnClassesThat().areAssignableTo(Environment.class);

    static ArchCondition<JavaClass> useOnlyTheirOwnFeaturesPersistence() {
        return new ArchCondition<>("use only the persistence package of their own feature") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                String feature = featureOf(item.getPackageName());
                for (Dependency dependency : item.getDirectDependenciesFromSelf()) {
                    Matcher target = FEATURE_LAYER.matcher(dependency.getTargetClass().getPackageName());
                    if (target.matches() && target.group(2).equals("persistence") && !target.group(1).equals(feature)) {
                        events.add(SimpleConditionEvent.violated(item, dependency.getDescription()));
                    }
                }
            }
        };
    }

    static ArchCondition<JavaMethod> notMentionEntitiesInTheirSignature() {
        return new ArchCondition<>("not mention entity classes in their signature") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                method.getReturnType().getAllInvolvedRawTypes().forEach(type -> report(method, type, events));
                method.getParameterTypes().forEach(parameter ->
                        parameter.getAllInvolvedRawTypes().forEach(type -> report(method, type, events)));
            }

            private void report(JavaMethod method, JavaClass type, ConditionEvents events) {
                if (type.isAnnotatedWith(Entity.class)) {
                    events.add(SimpleConditionEvent.violated(method,
                            method.getFullName() + " uses entity " + type.getName()));
                }
            }
        };
    }

    static ArchCondition<JavaMethod> declareAccess() {
        return new ArchCondition<>("be annotated with @Allowed or @OpenToGuests") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                if (!method.isAnnotatedWith(Allowed.class) && !method.isAnnotatedWith(OpenToGuests.class)) {
                    events.add(SimpleConditionEvent.violated(method,
                            method.getFullName() + " declares neither @Allowed nor @OpenToGuests"));
                }
            }
        };
    }

    static ArchCondition<JavaClass> beRecords() {
        return new ArchCondition<>("be records") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                boolean record = item.getRawSuperclass().map(s -> s.isEquivalentTo(Record.class)).orElse(false);
                if (!record) {
                    events.add(SimpleConditionEvent.violated(item, item.getName() + " is not a record"));
                }
            }
        };
    }

    static String featureOf(String packageName) {
        Matcher matcher = FEATURE_LAYER.matcher(packageName);
        return matcher.matches() ? matcher.group(1) : "";
    }
}
