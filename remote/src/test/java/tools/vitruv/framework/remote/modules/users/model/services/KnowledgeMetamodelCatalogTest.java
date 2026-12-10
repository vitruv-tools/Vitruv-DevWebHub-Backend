package tools.vitruv.framework.remote.modules.users.model.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.vitruv.framework.remote.modules.users.model.services.KnowledgeMetamodelCatalog.KnowledgeMetamodel;

class KnowledgeMetamodelCatalogTest {

  @Test
  void readsPackageNameFromEcore() {
    String xml =
        """
        <ecore:EPackage name="amalthea" nsURI="http://example">
        </ecore:EPackage>
        """;
    assertEquals("amalthea", KnowledgeMetamodelCatalog.readPackageName(xml));
    assertEquals("Amalthea", KnowledgeMetamodelCatalog.labelFor("amalthea"));
    assertNull(KnowledgeMetamodelCatalog.readPackageName("<not-a-package/>"));
  }

  @Test
  void listsIndividualPackagesNotProviderFolders(@TempDir Path providers) throws Exception {
    writeEcore(providers, "AmaltheaAscet", "amalthea.ecore", "amalthea");
    writeEcore(providers, "AmaltheaAscet", "ascet.ecore", "ascet");
    writeEcore(providers, "SystemRootVsum", "model.ecore", "model");

    KnowledgeMetamodelCatalog catalog = new KnowledgeMetamodelCatalog(null);
    List<KnowledgeMetamodel> found = catalog.listAvailable(providers);

    assertEquals(
        List.of("amalthea", "ascet", "model"),
        found.stream().map(KnowledgeMetamodel::name).toList());
    assertEquals("Ascet", found.get(1).label());
  }

  @Test
  void scansTheTestProviders() {
    List<KnowledgeMetamodel> found =
        new KnowledgeMetamodelCatalog(null).listAvailable(testProviders());

    // Both providers declare model and model2; each name is listed once.
    assertEquals(
        List.of(
            new KnowledgeMetamodel("model", "Model"), new KnowledgeMetamodel("model2", "Model2")),
        found);
  }

  @Test
  void skipsFoldersAndFilesWithoutPackagesAndLowersNames(@TempDir Path providers)
      throws Exception {
    writeEcore(providers, "B", "b.ecore", "Beta");
    writeEcore(providers, "A", "z.ecore", "zeta");
    writeEcore(providers, "A", "a.ecore", "alpha");
    Files.createDirectories(providers.resolve("NoModels"));
    Path ecoreDir = providers.resolve("A").resolve("ecore-models");
    Files.writeString(ecoreDir.resolve("notes.txt"), "<ecore:EPackage name=\"notes\"/>");
    Files.writeString(ecoreDir.resolve("empty.ecore"), "<ecore:EPackage nsURI=\"http://x\"/>");
    Files.writeString(providers.resolve("file.ecore"), "<ecore:EPackage name=\"stray\"/>");

    List<KnowledgeMetamodel> found = new KnowledgeMetamodelCatalog(null).listAvailable(providers);

    assertEquals(
        List.of("alpha", "zeta", "beta"), found.stream().map(KnowledgeMetamodel::name).toList());
  }

  @Test
  void rereadsAProviderWhenAnEcoreFileChanges(@TempDir Path providers) throws Exception {
    writeEcore(providers, "A", "a.ecore", "alpha");
    KnowledgeMetamodelCatalog catalog = new KnowledgeMetamodelCatalog(null);
    assertEquals(List.of("alpha"), names(catalog.listAvailable(providers)));

    writeEcore(providers, "A", "b.ecore", "beta");

    assertEquals(List.of("alpha", "beta"), names(catalog.listAvailable(providers)));
  }

  private static List<String> names(List<KnowledgeMetamodel> metamodels) {
    return metamodels.stream().map(KnowledgeMetamodel::name).toList();
  }

  private static Path testProviders() {
    Path fromModule = Path.of("src/test/resources/vsum-providers");
    return Files.isDirectory(fromModule)
        ? fromModule
        : Path.of("remote/src/test/resources/vsum-providers");
  }

  private static void writeEcore(Path providers, String provider, String file, String packageName)
      throws Exception {
    Path dir = providers.resolve(provider).resolve("ecore-models");
    Files.createDirectories(dir);
    Files.writeString(
        dir.resolve(file), "<ecore:EPackage name=\"" + packageName + "\"></ecore:EPackage>");
  }
}
