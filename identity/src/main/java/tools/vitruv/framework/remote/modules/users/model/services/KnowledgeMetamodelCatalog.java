package tools.vitruv.framework.remote.modules.users.model.services;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.vitruv.framework.remote.coreapi.queries.EcorePackageInfo;
import tools.vitruv.framework.remote.coreapi.queries.MetamodelQueries;
import tools.vitruv.framework.remote.identityapi.KnowledgeCatalog;
import tools.vitruv.framework.remote.identityapi.KnowledgeMetamodelRef;

/**
 * Individual metamodels a user can claim knowledge of. Names are the lower-cased package names
 * of the providers' Ecore models ({@link MetamodelQueries}), not the provider folders (for example
 * {@code amalthea} and {@code ascet}, not {@code AmaltheaAscet}).
 */
@Service
@RequiredArgsConstructor
public class KnowledgeMetamodelCatalog implements KnowledgeCatalog {

  private final MetamodelQueries metamodelQueries;

  /** Lists the metamodels of all installed providers, without duplicates. */
  @Override
  public List<KnowledgeMetamodelRef> listAvailable() {
    LinkedHashMap<String, KnowledgeMetamodelRef> byName = new LinkedHashMap<>();
    for (EcorePackageInfo ecorePackage : metamodelQueries.installedEcorePackages()) {
      String name = catalogName(ecorePackage);
      byName.putIfAbsent(name, new KnowledgeMetamodelRef(name, labelFor(name)));
    }
    return new ArrayList<>(byName.values());
  }

  /** Returns the package names of the given provider's ecore models, or an empty list if none. */
  @Override
  public List<String> packageNamesForProvider(String providerName) {
    if (providerName == null || providerName.isBlank()) {
      return List.of();
    }
    return metamodelQueries.ecorePackagesOf(providerName).stream()
        .map(KnowledgeMetamodelCatalog::catalogName)
        .distinct()
        .toList();
  }

  /** Canonical catalog name for a requested name, or null when it is not a known package. */
  public String canonicalName(String requested) {
    if (requested == null || requested.isBlank()) {
      return null;
    }
    String normalized = requested.trim().toLowerCase(Locale.ROOT);
    return listAvailable().stream()
        .map(KnowledgeMetamodelRef::name)
        .filter(name -> name.equals(normalized))
        .findFirst()
        .orElse(null);
  }

  static String labelFor(String name) {
    if (name == null || name.isEmpty()) {
      return name;
    }
    return Character.toUpperCase(name.charAt(0)) + name.substring(1);
  }

  private static String catalogName(EcorePackageInfo ecorePackage) {
    return ecorePackage.packageName().toLowerCase(Locale.ROOT);
  }
}
