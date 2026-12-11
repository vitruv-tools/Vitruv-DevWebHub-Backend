package tools.vitruv.framework.remote.modules.users.model.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.vitruv.framework.remote.coreapi.queries.EcorePackageInfo;
import tools.vitruv.framework.remote.coreapi.queries.MetamodelQueries;
import tools.vitruv.framework.remote.identityapi.KnowledgeMetamodelRef;

class KnowledgeMetamodelCatalogTest {

  // As MetamodelQueries returns them: ordered by provider, then file; names as written.
  private static final List<EcorePackageInfo> PACKAGES =
      List.of(
          new EcorePackageInfo("AmaltheaAscet", "Amalthea", "http://amalthea"),
          new EcorePackageInfo("AmaltheaAscet", "ascet", "http://ascet"),
          new EcorePackageInfo("AmaltheaAscet", "amalthea", "http://amalthea-copy"),
          new EcorePackageInfo("SystemRootVsum", "model", "http://model"),
          new EcorePackageInfo("SystemRootVsum", "ascet", null));

  private final KnowledgeMetamodelCatalog catalog =
      new KnowledgeMetamodelCatalog(new StubMetamodelQueries());

  private static final class StubMetamodelQueries implements MetamodelQueries {

    @Override
    public List<EcorePackageInfo> installedEcorePackages() {
      return PACKAGES;
    }

    @Override
    public List<EcorePackageInfo> ecorePackagesOf(String provider) {
      return PACKAGES.stream().filter(p -> p.provider().equals(provider)).toList();
    }

    @Override
    public List<String> list() {
      throw new UnsupportedOperationException();
    }

    @Override
    public String ecoreModels(String name) {
      throw new UnsupportedOperationException();
    }
  }

  @Test
  void listsIndividualPackagesNotProviderFolders() {
    assertEquals(
        List.of(
            new KnowledgeMetamodelRef("amalthea", "Amalthea"),
            new KnowledgeMetamodelRef("ascet", "Ascet"),
            new KnowledgeMetamodelRef("model", "Model")),
        catalog.listAvailable());
  }

  @Test
  void listsThePackagesOfOneProvider() {
    assertEquals(List.of("amalthea", "ascet"), catalog.packageNamesForProvider("AmaltheaAscet"));
    assertEquals(List.of("model", "ascet"), catalog.packageNamesForProvider("SystemRootVsum"));
    assertEquals(List.of(), catalog.packageNamesForProvider("Unknown"));
    assertEquals(List.of(), catalog.packageNamesForProvider(" "));
    assertEquals(List.of(), catalog.packageNamesForProvider(null));
  }

  @Test
  void findsTheCanonicalName() {
    assertEquals("amalthea", catalog.canonicalName(" AMALTHEA "));
    assertNull(catalog.canonicalName("AmaltheaAscet"));
    assertNull(catalog.canonicalName(""));
    assertNull(catalog.canonicalName(null));
  }

  @Test
  void capitalizesLabels() {
    assertEquals("Amalthea", KnowledgeMetamodelCatalog.labelFor("amalthea"));
    assertEquals("", KnowledgeMetamodelCatalog.labelFor(""));
    assertNull(KnowledgeMetamodelCatalog.labelFor(null));
  }
}
