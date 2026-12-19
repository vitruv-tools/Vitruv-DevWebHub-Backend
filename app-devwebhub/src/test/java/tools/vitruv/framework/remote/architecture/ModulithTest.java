package tools.vitruv.framework.remote.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;
import tools.vitruv.framework.remote.VitruviusServerApplication;

/**
 * Spring Modulith's check of the module rules (spec 006 T085, contracts/module-rules.md). Each
 * direct sub-package of {@link ModuleMap#BASE_PACKAGE} is a module; its {@code package-info.java}
 * declares the modules it may use ({@code @ApplicationModule(allowedDependencies = …)}), and the
 * sub-packages other modules may use are {@code @NamedInterface}s. {@code verify()} rejects cycles
 * between modules, access to another module's internal packages and dependencies on modules not
 * declared. It checks the main classes of all Maven modules on this classpath, but no test classes.
 */
class ModulithTest {

  static final ApplicationModules MODULES = ApplicationModules.of(VitruviusServerApplication.class);

  @Test
  void modulesKeepTheirRules() {
    MODULES.verify();
  }

  /**
   * A new direct sub-package becomes a module that may use every module; add it here, to {@link
   * ModuleMap} and to docs/modules.md, with its allowed dependencies.
   */
  @Test
  void modulesAreTheKnownOnes() {
    assertThat(MODULES.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
        .containsExactlyInAnyOrder(
            "platformcommons",
            "coreapi",
            "identityapi",
            "hubapi",
            "vsumcore",
            "identity",
            "hub",
            "editor",
            // the configuration of the assembly app-devwebhub; it declares no allowed dependencies
            "config");
  }
}
