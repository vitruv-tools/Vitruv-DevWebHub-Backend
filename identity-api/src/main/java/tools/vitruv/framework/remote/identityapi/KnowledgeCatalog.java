package tools.vitruv.framework.remote.identityapi;

import java.util.List;

/** The metamodels users can claim knowledge of, implemented by identity. */
public interface KnowledgeCatalog {

  /** The metamodels of all installed providers, without duplicates. */
  List<KnowledgeMetamodelRef> listAvailable();

  /** The catalog names of the given provider's Ecore packages, or an empty list if none. */
  List<String> packageNamesForProvider(String providerName);
}
