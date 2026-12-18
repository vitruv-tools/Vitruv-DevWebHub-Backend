package tools.vitruv.framework.remote.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * The modules of spec 006 (data-model.md, module map). Each module is one direct sub-package of
 * {@link #BASE_PACKAGE}, the convention of Spring Modulith; the assembly has the base package and
 * the packages of its configuration and test support. A class belongs to the module of its
 * top-level class. Tests belong to the module of their package, except those that span modules:
 * the {@code @IntegrationTest} suites and {@link #ASSEMBLY_TESTS} belong to the assembly.
 */
enum ModuleMap {
  PLATFORM_COMMONS("platform-commons", ".platformcommons.."),
  CORE_API("core-api", ".coreapi.."),
  IDENTITY_API("identity-api", ".identityapi.."),
  INCONSISTENCY_HUB_API("inconsistency-hub-api", ".hubapi.."),
  VSUM_CORE("vsum-core", ".vsumcore.."),
  IDENTITY("identity", ".identity.."),
  FEATURE_INCONSISTENCY_HUB("feature-inconsistency-hub", ".hub.."),
  FEATURE_EDITOR("feature-editor", ".editor.."),
  /** The assembly; it may depend on every module. */
  REMOTE("remote", "", ".architecture", ".config", ".helper");

  static final String BASE_PACKAGE = "tools.vitruv.framework.remote";
  private static final String INTEGRATION_TEST = BASE_PACKAGE + ".helper.IntegrationTest";

  /** Test code in a module's package that uses several modules but is not an integration test. */
  private static final Set<String> ASSEMBLY_TESTS =
      Set.of(
          // Checks the Hub's snapshot of a blocked commit across modules (spec 006 T038).
          BASE_PACKAGE + ".vsumcore.async.AsyncPropagationCommitSnapshotTest",
          // Builds the Hub's use cases over mocked core services (spec 006 T040).
          BASE_PACKAGE + ".hub.usecases.InconsistencyHubReadEdgeCasesTest",
          // Shared setup of the @IntegrationTest suites in the same package.
          BASE_PACKAGE + ".editor.controller.SystemRootInteractionPropagationTestSupport");

  private final String moduleName;
  private final DescribedPredicate<JavaClass> inPackages;

  /** The packages are ArchUnit package identifiers relative to {@link #BASE_PACKAGE}. */
  ModuleMap(String moduleName, String... packages) {
    this.moduleName = moduleName;
    this.inPackages =
        JavaClass.Predicates.resideInAnyPackage(
            Arrays.stream(packages).map(name -> BASE_PACKAGE + name).toArray(String[]::new));
  }

  String moduleName() {
    return moduleName;
  }

  /** The classes of this module. */
  DescribedPredicate<JavaClass> classes() {
    return DescribedPredicate.describe("belong to module " + moduleName, this::contains);
  }

  boolean contains(JavaClass javaClass) {
    JavaClass topLevel = topLevel(javaClass);
    if (topLevel.isAnnotatedWith(INTEGRATION_TEST)
        || ASSEMBLY_TESTS.contains(topLevel.getName())) {
      return this == REMOTE;
    }
    return inPackages.test(topLevel);
  }

  /** All modules that contain the class; a mapped class has exactly one. */
  static List<ModuleMap> modulesOf(JavaClass javaClass) {
    return Arrays.stream(values()).filter(module -> module.contains(javaClass)).toList();
  }

  /** The top-level class of a nested, anonymous or array class. */
  static JavaClass topLevel(JavaClass javaClass) {
    JavaClass current = javaClass.getBaseComponentType();
    while (current.getEnclosingClass().isPresent()) {
      current = current.getEnclosingClass().get();
    }
    return current;
  }

  @Override
  public String toString() {
    return moduleName;
  }
}
