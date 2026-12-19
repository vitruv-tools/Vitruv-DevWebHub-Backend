package tools.vitruv.framework.remote.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static tools.vitruv.framework.remote.architecture.ModuleMap.APP_DEVWEBHUB;
import static tools.vitruv.framework.remote.architecture.ModuleMap.BASE_PACKAGE;
import static tools.vitruv.framework.remote.architecture.ModuleMap.CORE_API;
import static tools.vitruv.framework.remote.architecture.ModuleMap.PLATFORM_COMMONS;
import static tools.vitruv.framework.remote.architecture.ModuleMap.modulesOf;
import static tools.vitruv.framework.remote.architecture.ModuleMap.topLevel;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.domain.PackageMatchers;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * The module rules of spec 006 (contracts/module-rules.md) that Spring Modulith does not check;
 * every violation fails the build. {@link ModulithTest} checks the allowed dependencies between
 * modules (FR-002, FR-005, FR-006), access to other modules' internals (FR-004) and cycles
 * (SC-003), for main classes only; the dependencies of test classes are no longer checked.
 *
 * <p>The rules here check test classes like main classes; the {@code @IntegrationTest} suites
 * belong to the assembly. They see the main classes of all modules but only the test classes of
 * {@code app-devwebhub}: the test classes of the other modules are not on this classpath.
 */
@AnalyzeClasses(packages = BASE_PACKAGE)
class ModuleRulesTest {

  static final String[] FORBIDDEN_IN_CORE_API = {
    "org.eclipse.emf..",
    "tools.vitruv.change..",
    "tools.vitruv.framework.views..",
    "tools.vitruv.framework.vsum..",
    BASE_PACKAGE + ".vsumcore.model.wrapper.."
  };

  // FR-002: every class belongs to exactly one module.
  @ArchTest
  static final ArchRule everyClassBelongsToExactlyOneModule =
      classes()
          .that()
          .resideInAPackage(BASE_PACKAGE + "..")
          .should(belongToExactlyOneModule())
          .as("every class belongs to exactly one module");

  // FR-003
  @ArchTest
  static final ArchRule coreApiExposesNoFrameworkTypes =
      classes()
          .that(CORE_API.classes())
          .should(exposeNoTypesFrom(FORBIDDEN_IN_CORE_API))
          .as(
              "core-api exposes no EMF, Vitruv change, views, vsum or wrapper types"
                  + " in public signatures");

  // FR-010
  @ArchTest
  static final ArchRule entitiesOnlyAccessedByOwningModule =
      classes()
          .that(not(APP_DEVWEBHUB.classes()))
          .and()
          .resideInAPackage(BASE_PACKAGE + "..")
          .should(accessEntitiesOnlyOfTheirOwnModule())
          .as("entities and repositories are accessed only from their owning module");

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
}
