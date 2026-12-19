package tools.vitruv.framework.remote.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.docs.Documenter;
import org.springframework.modulith.docs.Documenter.Options;

/**
 * Writes the module diagrams (PlantUML, C4 style) to docs/modules of the repository (spec 006
 * T088): the dependencies between modules and one diagram per module. Documenter first deletes
 * the folder. Commit the diagrams when they change.
 */
class ModuleDiagramsTest {

  @Test
  void writeModuleDiagrams() {
    Path output = repositoryRoot().resolve("docs/modules");
    new Documenter(ModulithTest.MODULES, Options.defaults().withOutputFolder(output.toString()))
        .writeModulesAsPlantUml()
        .writeIndividualModulesAsPlantUml();

    assertThat(output.resolve("components.puml")).exists();
  }

  /**
   * The repository: the working directory (Maven runs the tests in {@code app-devwebhub}) or its
   * parent, whichever holds both docs/modules.md and app-devwebhub/pom.xml.
   */
  private static Path repositoryRoot() {
    Path workingDirectory = Path.of("").toAbsolutePath();
    for (Path candidate : new Path[] {workingDirectory, workingDirectory.getParent()}) {
      if (candidate != null
          && Files.exists(candidate.resolve("docs/modules.md"))
          && Files.exists(candidate.resolve("app-devwebhub/pom.xml"))) {
        return candidate;
      }
    }
    throw new IllegalStateException(
        "not in the repository or its module app-devwebhub: " + workingDirectory);
  }
}
