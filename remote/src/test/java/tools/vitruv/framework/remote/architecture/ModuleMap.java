package tools.vitruv.framework.remote.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * The logical modules of spec 006 (data-model.md, module map) as class sets, until each module is
 * its own Maven module. Names are relative to {@link #BASE_PACKAGE}; a package ending in {@code
 * ..} includes its sub-packages. A class belongs to the module of its top-level class; a test
 * class {@code XTest} belongs to the module of class {@code X}, and the {@code @IntegrationTest}
 * suites belong to the assembly.
 */
enum ModuleMap {
  PLATFORM_COMMONS(
      "platform-commons",
      Set.of("common", "common.apm", "common.entities", "common.utils.."),
      Set.of("config.GlobalExceptionHandler")),
  CORE_API("core-api", Set.of("coreapi.."), Set.of()),
  IDENTITY_API("identity-api", Set.of("identityapi.."), Set.of()),
  INCONSISTENCY_HUB_API(
      "inconsistency-hub-api",
      Set.of("hubapi.."),
      Set.of(
          "modules.vsums.model.entities.OpenInconsistencyState",
          "modules.vsums.usecases.dtos.OpenInconsistencyResponse")),
  VSUM_CORE(
      "vsum-core",
      Set.of(
          "modules.vsums.async",
          "modules.vsums.model.manager",
          "modules.vsums.model.services",
          "modules.vsums.model.wrapper",
          "modules.vsums.queries",
          "modules.vsums.usecases.strategies",
          "modules.vsums.usecasesimpls"),
      Set.of(
          "config.PropagationExecutorConfig",
          "config.PropagationProperties",
          "config.VsumProperties",
          "modules.vsums.model.entities.ViewUpdate",
          "modules.vsums.model.entities.ViewUpdateRepo",
          "modules.vsums.model.entities.VsumInfo",
          "modules.vsums.model.entities.VsumInfoRepo",
          "modules.vsums.usecases.PropagationTaskUseCases",
          "modules.vsums.usecases.PropagationTaskUseCasesParkingTest",
          "modules.vsums.usecases.ViewUseCases",
          "modules.vsums.usecases.VsumInfoUseCases",
          "modules.vsums.usecases.VsumUseCases")),
  IDENTITY(
      "identity",
      Set.of(
          "modules.users.controller",
          "modules.users.model.entities",
          "modules.users.usecases.."),
      Set.of(
          "modules.users.model.services.KnowledgeMetamodelCatalog",
          "modules.users.model.services.UserDirectoryImpl")),
  FEATURE_INCONSISTENCY_HUB(
      "feature-inconsistency-hub",
      Set.of(),
      Set.of(
          "modules.users.model.services.MentionKind",
          "modules.users.model.services.MentionService",
          "modules.vsums.controller.InconsistencyController",
          "modules.vsums.model.entities.InconsistencyComment",
          "modules.vsums.model.entities.InconsistencyCommentMention",
          "modules.vsums.model.entities.InconsistencyCommentMentionRepo",
          "modules.vsums.model.entities.InconsistencyCommentRepo",
          "modules.vsums.model.entities.OpenInconsistency",
          "modules.vsums.model.entities.OpenInconsistencyRepo",
          "modules.vsums.usecases.InconsistencyItemsImpl",
          "modules.vsums.usecases.InconsistencyModelSnapshotEnricher",
          "modules.vsums.usecases.InconsistencyParkingHandler",
          "modules.vsums.usecases.InconsistencyPropagationGuard",
          "modules.vsums.usecases.InconsistencyPropagationListener",
          "modules.vsums.usecases.InconsistencyUseCases",
          "modules.vsums.usecases.InconsistencyVisualizationUseCases",
          "modules.vsums.usecases.dtos.CommentMentionResponse",
          "modules.vsums.usecases.dtos.CreateInconsistencyCommentRequest",
          "modules.vsums.usecases.dtos.InconsistencyCommentResponse",
          "modules.vsums.usecases.dtos.InconsistencyContextResponse",
          "modules.vsums.usecases.dtos.InconsistencyModelSnapshotResponse",
          "modules.vsums.usecases.dtos.RecordInconsistencyResolutionRequest",
          "modules.vsums.usecases.dtos.ViewUpdateSummaryResponse")),
  FEATURE_EDITOR(
      "feature-editor",
      Set.of(),
      Set.of(
          "modules.vsums.controller.MetamodelController",
          "modules.vsums.controller.PropagationTaskController",
          "modules.vsums.controller.ViewController",
          "modules.vsums.controller.VsumController",
          "modules.vsums.usecases.dtos.CreateVsumRequestBody",
          "modules.vsums.usecases.dtos.OpenViewRequestBody",
          "modules.vsums.usecases.dtos.PropagationTaskStatusResponse",
          "modules.vsums.usecases.dtos.StartAsyncUpdateResponse",
          "modules.vsums.usecases.dtos.UpdateVsumInfoRequestBody",
          "modules.vsums.usecases.dtos.VsumInfoResponseBody")),
  /** The assembly; it may depend on every module. */
  REMOTE(
      "remote",
      Set.of("architecture", "helper"),
      Set.of(
          "VitruviusServerApplication",
          "config.CorsConfig",
          "config.JacksonConfig",
          "config.PropertiesConfig",
          // Checks the Hub's snapshot of a blocked commit across modules (spec 006 T038).
          "modules.vsums.async.AsyncPropagationCommitSnapshotTest",
          // Builds the Hub's use cases over mocked core services (spec 006 T040).
          "modules.vsums.usecases.InconsistencyHubReadEdgeCasesTest",
          // Checks the park endpoint over the mocked core and Hub (spec 006 PR 6.1).
          "modules.vsums.controller.PropagationTaskControllerParkTest",
          // Shared setup of the @IntegrationTest suites in the same package.
          "modules.vsums.controller.SystemRootInteractionPropagationTestSupport"));

  static final String BASE_PACKAGE = "tools.vitruv.framework.remote";
  private static final String INTEGRATION_TEST = BASE_PACKAGE + ".helper.IntegrationTest";

  private final String moduleName;
  private final Set<String> packages;
  private final Set<String> classes;

  ModuleMap(String moduleName, Set<String> packages, Set<String> classes) {
    this.moduleName = moduleName;
    this.packages = packages;
    this.classes = classes;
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
    if (!topLevel.getName().startsWith(BASE_PACKAGE + ".")) {
      return false;
    }
    if (topLevel.isAnnotatedWith(INTEGRATION_TEST)) {
      return this == REMOTE;
    }
    String name = topLevel.getName().substring(BASE_PACKAGE.length()).replaceFirst("^\\.", "");
    // A class listed by name belongs to the listing module, even inside another module's package.
    if (Arrays.stream(values()).anyMatch(module -> module.lists(name))) {
      return lists(name);
    }
    String packageName = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : "";
    return packages.stream().anyMatch(pattern -> inPackage(packageName, pattern));
  }

  private boolean lists(String name) {
    return classes.contains(name) || classes.contains(name.replaceFirst("Tests?$", ""));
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

  private static boolean inPackage(String packageName, String pattern) {
    if (pattern.endsWith("..")) {
      String parent = pattern.substring(0, pattern.length() - 2);
      return packageName.equals(parent) || packageName.startsWith(parent + ".");
    }
    return packageName.equals(pattern);
  }

  @Override
  public String toString() {
    return moduleName;
  }
}
