package tools.vitruv.framework.remote.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.all;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.freeze.FreezingArchRule.freeze;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toSet;
import static tools.vitruv.framework.remote.architecture.ModuleMap.BASE_PACKAGE;
import static tools.vitruv.framework.remote.architecture.ModuleMap.CORE_API;
import static tools.vitruv.framework.remote.architecture.ModuleMap.FEATURE_EDITOR;
import static tools.vitruv.framework.remote.architecture.ModuleMap.FEATURE_INCONSISTENCY_HUB;
import static tools.vitruv.framework.remote.architecture.ModuleMap.IDENTITY;
import static tools.vitruv.framework.remote.architecture.ModuleMap.IDENTITY_API;
import static tools.vitruv.framework.remote.architecture.ModuleMap.INCONSISTENCY_HUB_API;
import static tools.vitruv.framework.remote.architecture.ModuleMap.PLATFORM_COMMONS;
import static tools.vitruv.framework.remote.architecture.ModuleMap.REMOTE;
import static tools.vitruv.framework.remote.architecture.ModuleMap.VSUM_CORE;
import static tools.vitruv.framework.remote.architecture.ModuleMap.modulesOf;
import static tools.vitruv.framework.remote.architecture.ModuleMap.topLevel;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.domain.PackageMatchers;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.AbstractClassesTransformer;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ClassesTransformer;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The module rules of spec 006 (contracts/module-rules.md). Existing violations are frozen in
 * {@code src/test/resources/archunit_store/}: new violations fail, fixed ones leave the store.
 * Test classes are checked like production classes; the {@code @IntegrationTest} suites belong to
 * the assembly, which may depend on every module.
 */
@AnalyzeClasses(packages = BASE_PACKAGE)
class ModuleRulesTest {

  /**
   * Modules whose rules may find no classes: they get classes in spec 006 steps 5 and 6. A rule of
   * any other module fails if it checks nothing, e.g. because its classes are no longer imported.
   */
  private static final Set<ModuleMap> MODULES_WITHOUT_CLASSES =
      EnumSet.of(IDENTITY_API, INCONSISTENCY_HUB_API);

  /** The allowed dependencies of each module besides itself; the assembly may use all. */
  private static final Map<ModuleMap, Set<ModuleMap>> ALLOWED = new EnumMap<>(ModuleMap.class);

  static {
    ALLOWED.put(PLATFORM_COMMONS, EnumSet.noneOf(ModuleMap.class));
    ALLOWED.put(CORE_API, EnumSet.of(PLATFORM_COMMONS));
    ALLOWED.put(IDENTITY_API, EnumSet.of(PLATFORM_COMMONS));
    ALLOWED.put(INCONSISTENCY_HUB_API, EnumSet.of(PLATFORM_COMMONS));
    ALLOWED.put(VSUM_CORE, EnumSet.of(PLATFORM_COMMONS, CORE_API, IDENTITY_API));
    ALLOWED.put(IDENTITY, EnumSet.of(PLATFORM_COMMONS, CORE_API, IDENTITY_API));
    ALLOWED.put(
        FEATURE_INCONSISTENCY_HUB,
        EnumSet.of(PLATFORM_COMMONS, CORE_API, IDENTITY_API, INCONSISTENCY_HUB_API));
    ALLOWED.put(
        FEATURE_EDITOR,
        EnumSet.of(PLATFORM_COMMONS, CORE_API, IDENTITY_API, INCONSISTENCY_HUB_API));
    ALLOWED.put(REMOTE, EnumSet.allOf(ModuleMap.class));
  }

  static final String[] FORBIDDEN_IN_CORE_API = {
    "org.eclipse.emf..",
    "tools.vitruv.change..",
    "tools.vitruv.framework.views..",
    "tools.vitruv.framework.vsum..",
    BASE_PACKAGE + ".modules.vsums.model.wrapper.."
  };

  private static final Set<String> USER_TYPES =
      Stream.of("AppUser", "AppUserRepo", "UserMetamodel", "UserMetamodelRepo")
          .map(name -> BASE_PACKAGE + ".modules.users.model.entities." + name)
          .collect(toSet());

  // FR-002: every class belongs to exactly one module (not frozen: unmapped classes fail at once).
  @ArchTest
  static final ArchRule everyClassBelongsToExactlyOneModule =
      classes()
          .that()
          .resideInAPackage(BASE_PACKAGE + "..")
          .should(belongToExactlyOneModule())
          .as("every class belongs to exactly one module");

  // FR-002, FR-005, FR-006: allowed dependencies, one rule per source module.
  @ArchTest static final ArchRule platformCommonsDependencies = dependencyRule(PLATFORM_COMMONS);
  @ArchTest static final ArchRule coreApiDependencies = dependencyRule(CORE_API);
  @ArchTest static final ArchRule identityApiDependencies = dependencyRule(IDENTITY_API);

  @ArchTest
  static final ArchRule inconsistencyHubApiDependencies = dependencyRule(INCONSISTENCY_HUB_API);

  @ArchTest static final ArchRule vsumCoreDependencies = dependencyRule(VSUM_CORE);
  @ArchTest static final ArchRule identityDependencies = dependencyRule(IDENTITY);

  @ArchTest
  static final ArchRule inconsistencyHubDependencies = dependencyRule(FEATURE_INCONSISTENCY_HUB);

  @ArchTest static final ArchRule editorDependencies = dependencyRule(FEATURE_EDITOR);

  // FR-003
  @ArchTest
  static final ArchRule coreApiExposesNoFrameworkTypes =
      freeze(
          classes()
              .that(CORE_API.classes())
              .should(exposeNoTypesFrom(FORBIDDEN_IN_CORE_API))
              .as(
                  "core-api exposes no EMF, Vitruv change, views, vsum or wrapper types"
                      + " in public signatures"));

  // FR-004
  @ArchTest
  static final ArchRule onlyIdentityAccessesUserEntities =
      freeze(
          noClasses()
              .that(not(IDENTITY.classes()).and(not(REMOTE.classes())))
              .should()
              .dependOnClassesThat(
                  describe(
                      "are AppUser, AppUserRepo, UserMetamodel or UserMetamodelRepo",
                      javaClass -> USER_TYPES.contains(topLevel(javaClass).getName())))
              .as("only identity accesses AppUser, AppUserRepo, UserMetamodel, UserMetamodelRepo"));

  // FR-010
  @ArchTest
  static final ArchRule entitiesOnlyAccessedByOwningModule =
      freeze(
          classes()
              .that(not(REMOTE.classes()))
              .and()
              .resideInAPackage(BASE_PACKAGE + "..")
              .should(accessEntitiesOnlyOfTheirOwnModule())
              .as("entities and repositories are accessed only from their owning module"));

  // SC-003
  @ArchTest
  static final ArchRule modulesAreFreeOfCycles =
      freeze(all(moduleGraph()).should(beFreeOfCycles()).as("modules are free of cycles"));

  private static ArchRule dependencyRule(ModuleMap source) {
    String allowed =
        ALLOWED.get(source).stream().map(ModuleMap::moduleName).collect(joining(", "));
    return freeze(
        classes()
            .that(source.classes())
            .should(dependOnlyOnAllowedModules(source))
            .as(
                "module %s depends only on %s"
                    .formatted(source.moduleName(), allowed.isEmpty() ? "libraries" : allowed))
            .allowEmptyShould(MODULES_WITHOUT_CLASSES.contains(source)));
  }

  /** The module of the class, or null if it belongs to none or several (a separate rule). */
  private static ModuleMap moduleOf(JavaClass javaClass) {
    List<ModuleMap> modules = modulesOf(javaClass);
    return modules.size() == 1 ? modules.get(0) : null;
  }

  private static String violation(ModuleMap source, ModuleMap target, Dependency dependency) {
    return "%s (%s) -> %s (%s): %s"
        .formatted(
            topLevel(dependency.getOriginClass()).getSimpleName(),
            source,
            topLevel(dependency.getTargetClass()).getSimpleName(),
            target,
            dependency.getDescription());
  }

  private static ArchCondition<JavaClass> belongToExactlyOneModule() {
    return new ArchCondition<>("belong to exactly one module") {
      @Override
      public void check(JavaClass javaClass, ConditionEvents events) {
        List<ModuleMap> modules = modulesOf(javaClass);
        if (modules.size() != 1) {
          events.add(
              SimpleConditionEvent.violated(
                  javaClass,
                  "%s belongs to %s"
                      .formatted(
                          javaClass.getName(),
                          modules.isEmpty() ? "no module" : "modules " + modules)));
        }
      }
    };
  }

  private static ArchCondition<JavaClass> dependOnlyOnAllowedModules(ModuleMap source) {
    return new ArchCondition<>("depend only on allowed modules") {
      @Override
      public void check(JavaClass javaClass, ConditionEvents events) {
        for (Dependency dependency : javaClass.getDirectDependenciesFromSelf()) {
          ModuleMap target = moduleOf(dependency.getTargetClass());
          if (target != null && target != source && !ALLOWED.get(source).contains(target)) {
            events.add(
                SimpleConditionEvent.violated(dependency, violation(source, target, dependency)));
          }
        }
      }
    };
  }

  private static ArchCondition<JavaClass> accessEntitiesOnlyOfTheirOwnModule() {
    return new ArchCondition<>("access entities and repositories only of their own module") {
      @Override
      public void check(JavaClass javaClass, ConditionEvents events) {
        ModuleMap source = moduleOf(javaClass);
        if (source == null) {
          return;
        }
        for (Dependency dependency : javaClass.getDirectDependenciesFromSelf()) {
          JavaClass target = topLevel(dependency.getTargetClass());
          ModuleMap owner = moduleOf(target);
          // platform-commons owns the shared base types, no table.
          if (owner != null
              && owner != source
              && owner != PLATFORM_COMMONS
              && (target.isAnnotatedWith("jakarta.persistence.Entity")
                  || target.isAssignableTo("org.springframework.data.repository.Repository"))) {
            events.add(
                SimpleConditionEvent.violated(dependency, violation(source, owner, dependency)));
          }
        }
      }
    };
  }

  static ArchCondition<JavaClass> exposeNoTypesFrom(String... packages) {
    DescribedPredicate<String> forbidden = PackageMatchers.of(packages);
    return new ArchCondition<>("expose no types from " + String.join(", ", packages)) {
      @Override
      public void check(JavaClass javaClass, ConditionEvents events) {
        List<String> signatures = new ArrayList<>();
        javaClass.getSuperclass().ifPresent(type -> add(signatures, "superclass", type));
        javaClass.getInterfaces().forEach(type -> add(signatures, "interface", type));
        javaClass.getFields().stream()
            .filter(field -> field.getModifiers().contains(JavaModifier.PUBLIC))
            .forEach(field -> add(signatures, field.getFullName(), field.getType()));
        javaClass.getCodeUnits().stream()
            .filter(codeUnit -> codeUnit.getModifiers().contains(JavaModifier.PUBLIC))
            .forEach(
                codeUnit -> {
                  add(signatures, codeUnit.getFullName(), codeUnit.getReturnType());
                  codeUnit
                      .getParameterTypes()
                      .forEach(type -> add(signatures, codeUnit.getFullName(), type));
                  codeUnit
                      .getExceptionTypes()
                      .forEach(type -> add(signatures, codeUnit.getFullName(), type));
                });
        signatures.stream()
            .filter(signature -> forbidden.test(signature.substring(signature.indexOf('|') + 1)))
            .distinct()
            .forEach(
                signature ->
                    events.add(
                        SimpleConditionEvent.violated(
                            javaClass,
                            "%s exposes %s in %s"
                                .formatted(
                                    javaClass.getName(),
                                    signature.substring(signature.indexOf('|') + 1),
                                    signature.substring(0, signature.indexOf('|'))))));
      }

      private void add(List<String> signatures, String member, JavaType type) {
        type.getAllInvolvedRawTypes()
            .forEach(raw -> signatures.add(member + "|" + raw.getPackageName()));
      }
    };
  }

  /** Module-level dependencies of all imported classes. */
  record ModuleGraph(Map<ModuleMap, Set<ModuleMap>> edges) {

    /** The elementary cycles, each starting at its first module in declaration order. */
    List<List<ModuleMap>> cycles() {
      List<List<ModuleMap>> cycles = new ArrayList<>();
      for (ModuleMap start : ModuleMap.values()) {
        collectCycles(start, new ArrayList<>(List.of(start)), cycles);
      }
      return cycles;
    }

    private void collectCycles(
        ModuleMap start, List<ModuleMap> path, List<List<ModuleMap>> cycles) {
      ModuleMap current = path.get(path.size() - 1);
      for (ModuleMap next : edges.getOrDefault(current, Set.of())) {
        if (next == start) {
          cycles.add(List.copyOf(path));
        } else if (next.ordinal() > start.ordinal() && !path.contains(next)) {
          path.add(next);
          collectCycles(start, path, cycles);
          path.remove(path.size() - 1);
        }
      }
    }
  }

  private static ClassesTransformer<ModuleGraph> moduleGraph() {
    return new AbstractClassesTransformer<>("the module dependency graph") {
      @Override
      public Iterable<ModuleGraph> doTransform(JavaClasses classes) {
        Map<ModuleMap, Set<ModuleMap>> edges = new EnumMap<>(ModuleMap.class);
        for (JavaClass javaClass : classes) {
          ModuleMap source = moduleOf(javaClass);
          if (source == null) {
            continue;
          }
          for (Dependency dependency : javaClass.getDirectDependenciesFromSelf()) {
            ModuleMap target = moduleOf(dependency.getTargetClass());
            if (target != null && target != source) {
              edges.computeIfAbsent(source, key -> EnumSet.noneOf(ModuleMap.class)).add(target);
            }
          }
        }
        return List.of(new ModuleGraph(edges));
      }
    };
  }

  private static ArchCondition<ModuleGraph> beFreeOfCycles() {
    return new ArchCondition<>("be free of cycles") {
      @Override
      public void check(ModuleGraph graph, ConditionEvents events) {
        for (List<ModuleMap> cycle : graph.cycles()) {
          String path =
              Stream.concat(cycle.stream(), Stream.of(cycle.get(0)))
                  .map(ModuleMap::moduleName)
                  .collect(joining(" -> "));
          events.add(SimpleConditionEvent.violated(graph, "cycle " + path));
        }
      }
    };
  }
}
