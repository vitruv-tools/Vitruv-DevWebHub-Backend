package tools.vitruv.framework.remote.coreapi.queries;

import java.util.List;

/**
 * Reads the installed VSUM providers and the metamodels they declare. For the packages, each
 * {@code .ecore} file in a provider's {@code ecore-models} folder contributes its first {@code
 * ecore:EPackage} element with a non-blank {@code name}; files without one are left out.
 */
public interface MetamodelQueries {

  /** Returns the metamodel names of the loaded VSUM providers, in no defined order. */
  List<String> list();

  /**
   * Returns the {@code .ecore} files of a provider folder as a JSON array, ordered by file name;
   * each file is its XML tree converted to JSON.
   *
   * @param name the name of the provider folder
   * @throws IllegalStateException if the provider has no {@code ecore-models} folder
   */
  String ecoreModels(String name);

  /** Returns the packages of all providers, ordered by provider folder name, then by file name. */
  List<EcorePackageInfo> installedEcorePackages();

  /**
   * Returns the packages of one provider, ordered by file name, or an empty list if the provider
   * is blank, unknown or has no {@code ecore-models} folder.
   *
   * @param provider the name of the provider folder
   */
  List<EcorePackageInfo> ecorePackagesOf(String provider);
}
