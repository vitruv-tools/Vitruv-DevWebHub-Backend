package tools.vitruv.framework.remote.coreapi.queries;

import java.util.List;

/**
 * Reads the metamodels the installed VSUM providers declare, without loading them. Each {@code
 * .ecore} file in a provider's {@code ecore-models} folder contributes its first {@code
 * ecore:EPackage} element with a non-blank {@code name}; files without one are left out.
 */
public interface MetamodelQueries {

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
