package tools.vitruv.framework.remote.vsumcore.queries;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.vitruv.framework.remote.coreapi.queries.EcorePackageInfo;
import tools.vitruv.framework.remote.vsumcore.config.VsumProperties;

class MetamodelQueriesImplTest {

  private static final String MODEL_URI = "http://vitruv.tools/methodologisttemplate/model";
  private static final String MODEL2_URI = "http://vitruv.tools/methodologisttemplate/model2";

  @Test
  void readsTheFirstNamedPackageWithItsNsUri() {
    String xml =
        """
        <ecore:EPackage xmlns:ecore="x" name=" Amalthea " nsURI="http://example">
          <eSubpackages name="inner" nsURI="http://inner"/>
        </ecore:EPackage>
        """;
    assertEquals(
        new EcorePackageInfo("P", "Amalthea", "http://example"),
        MetamodelQueriesImpl.readPackage("P", xml));
    assertEquals(
        new EcorePackageInfo("P", "a", null),
        MetamodelQueriesImpl.readPackage("P", "<ecore:EPackage name=\"a\"/> nsURI=\"http://b\""));
    assertEquals(
        new EcorePackageInfo("P", "a", "http://a"),
        MetamodelQueriesImpl.readPackage("P", "<ecore:EPackage nsURI=\"http://a\" name=\"a\"/>"));
    assertNull(MetamodelQueriesImpl.readPackage("P", "<not-a-package/>"));
    assertNull(MetamodelQueriesImpl.readPackage("P", "<ecore:EPackage name=\" \"/>"));
    assertNull(MetamodelQueriesImpl.readPackage("P", "<ecore:EPackage name=\" \"/>"));
  }

  @Test
  void scansOneTestProvider() {
    MetamodelQueriesImpl queries = queries(testProviders());
    assertEquals(
        List.of(
            new EcorePackageInfo("SystemRootVsum", "model", MODEL_URI),
            new EcorePackageInfo("SystemRootVsum", "model2", MODEL2_URI)),
        queries.ecorePackagesOf("SystemRootVsum"));
    assertEquals(List.of(), queries.ecorePackagesOf("Unknown"));
    assertEquals(List.of(), queries.ecorePackagesOf(" "));
    assertEquals(List.of(), queries.ecorePackagesOf(null));
  }

  @Test
  void scansTheTestProviders() {
    assertEquals(
        List.of(
            new EcorePackageInfo("InteractionDemoVsum", "model", MODEL_URI),
            new EcorePackageInfo("InteractionDemoVsum", "model2", MODEL2_URI),
            new EcorePackageInfo("SystemRootVsum", "model", MODEL_URI),
            new EcorePackageInfo("SystemRootVsum", "model2", MODEL2_URI)),
        queries(testProviders()).installedEcorePackages());
  }

  @Test
  void skipsFoldersAndFilesWithoutPackagesAndKeepsNames(@TempDir Path providers)
      throws Exception {
    writeEcore(providers, "B", "b.ecore", "Beta");
    writeEcore(providers, "A", "z.ecore", "zeta");
    writeEcore(providers, "A", "a.ecore", "alpha");
    Files.createDirectories(providers.resolve("NoModels"));
    Path ecoreDir = providers.resolve("A").resolve("ecore-models");
    Files.writeString(ecoreDir.resolve("notes.txt"), "<ecore:EPackage name=\"notes\"/>");
    Files.writeString(ecoreDir.resolve("empty.ecore"), "<ecore:EPackage nsURI=\"http://x\"/>");
    Files.writeString(providers.resolve("file.ecore"), "<ecore:EPackage name=\"stray\"/>");

    assertEquals(
        List.of(
            new EcorePackageInfo("A", "alpha", "http://alpha"),
            new EcorePackageInfo("A", "zeta", "http://zeta"),
            new EcorePackageInfo("B", "Beta", "http://Beta")),
        queries(providers).installedEcorePackages());
  }

  @Test
  void rereadsAProviderWhenAnEcoreFileChanges(@TempDir Path providers) throws Exception {
    writeEcore(providers, "A", "a.ecore", "alpha");
    MetamodelQueriesImpl queries = queries(providers);
    assertEquals(List.of("alpha"), names(queries.installedEcorePackages()));

    writeEcore(providers, "A", "b.ecore", "beta");
    assertEquals(List.of("alpha", "beta"), names(queries.installedEcorePackages()));

    // Rewritten in place with another length.
    writeEcore(providers, "A", "a.ecore", "alphabet");
    assertEquals(List.of("alphabet", "beta"), names(queries.ecorePackagesOf("A")));
  }

  @Test
  void returnsNothingWithoutAProvidersFolder(@TempDir Path root) {
    assertEquals(List.of(), queries(root.resolve("missing")).installedEcorePackages());
  }

  private static MetamodelQueriesImpl queries(Path providersDir) {
    return new MetamodelQueriesImpl(
        new VsumProperties(providersDir.toString(), null, null, null), null, null);
  }

  private static List<String> names(List<EcorePackageInfo> packages) {
    return packages.stream().map(EcorePackageInfo::packageName).toList();
  }

  private static Path testProviders() {
    Path fromModule = Path.of("src/test/resources/vsum-providers");
    return Files.isDirectory(fromModule)
        ? fromModule
        : Path.of("app-devwebhub/src/test/resources/vsum-providers");
  }

  private static void writeEcore(Path providers, String provider, String file, String packageName)
      throws Exception {
    Path dir = providers.resolve(provider).resolve("ecore-models");
    Files.createDirectories(dir);
    Files.writeString(
        dir.resolve(file),
        "<ecore:EPackage name=\""
            + packageName
            + "\" nsURI=\"http://"
            + packageName
            + "\"></ecore:EPackage>");
  }
}
