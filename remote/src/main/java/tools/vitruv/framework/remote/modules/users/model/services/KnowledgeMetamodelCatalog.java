package tools.vitruv.framework.remote.modules.users.model.services;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.vitruv.framework.remote.coreapi.queries.EcorePackageInfo;
import tools.vitruv.framework.remote.coreapi.queries.MetamodelQueries;

/**
 * Individual metamodels a user can claim knowledge of. Names are the lower-cased package names
 * of the providers' Ecore models ({@link MetamodelQueries}), not the provider folders (for example
 * {@code amalthea} and {@code ascet}, not {@code AmaltheaAscet}).
 */
@Service
@RequiredArgsConstructor
public class KnowledgeMetamodelCatalog {

  private final MetamodelQueries metamodelQueries;

  /**
   * A metamodel in the catalog.
   *
   * @param name the lower-case package name
   * @param label the name with its first letter capitalized
   */
  public record KnowledgeMetamodel(String name, String label) {}

  /** Lists the metamodels of all installed providers, without duplicates. */
  public List<KnowledgeMetamodel> listAvailable() {
    LinkedHashMap<String, KnowledgeMetamodel> byName = new LinkedHashMap<>();
    for (EcorePackageInfo ecorePackage : metamodelQueries.installedEcorePackages()) {
      String name = catalogName(ecorePackage);
      byName.putIfAbsent(name, new KnowledgeMetamodel(name, labelFor(name)));
    }
    return new ArrayList<>(byName.values());
  }

  /** Returns the package names of the given provider's ecore models, or an empty list if none. */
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
        .map(KnowledgeMetamodel::name)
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
