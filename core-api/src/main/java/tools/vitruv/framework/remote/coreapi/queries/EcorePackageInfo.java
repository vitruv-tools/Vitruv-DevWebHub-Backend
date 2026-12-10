package tools.vitruv.framework.remote.coreapi.queries;

/**
 * An Ecore package that an installed VSUM provider declares.
 *
 * @param provider the name of the provider folder
 * @param packageName the package's {@code name} attribute as written in the file, trimmed
 * @param nsUri the package's {@code nsURI} attribute as written, or null if the attribute is
 *     missing
 */
public record EcorePackageInfo(String provider, String packageName, String nsUri) {}
