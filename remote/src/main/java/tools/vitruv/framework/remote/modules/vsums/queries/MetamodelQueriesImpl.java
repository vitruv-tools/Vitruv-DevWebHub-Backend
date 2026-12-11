package tools.vitruv.framework.remote.modules.vsums.queries;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.vitruv.framework.remote.config.VsumProperties;
import tools.vitruv.framework.remote.coreapi.queries.EcorePackageInfo;
import tools.vitruv.framework.remote.coreapi.queries.MetamodelQueries;
import tools.vitruv.framework.remote.modules.vsums.model.manager.VsumProviderManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.EcoreModelLoader;

/**
 * Lists the providers through {@link VsumProviderManager} and loads Ecore models through {@link
 * EcoreModelLoader}. Scans {@code <vsumProvidersDir>/<provider>/ecore-models/*.ecore} for the root
 * package of each file. A provider's packages are cached until an {@code .ecore} file in its
 * folder is added, removed, or changes size or last-modified time.
 */
@Service
@RequiredArgsConstructor
public class MetamodelQueriesImpl implements MetamodelQueries {

  private static final Pattern PACKAGE_NAME =
      Pattern.compile("<ecore:EPackage\\b[^>]*\\sname=\"([^\"]+)\"");
  private static final Pattern NS_URI = Pattern.compile("\\snsURI=\"([^\"]*)\"");

  private final VsumProperties vsumProperties;
  private final VsumProviderManager vsumProviderManager;
  private final EcoreModelLoader ecoreModelLoader;
  private final ConcurrentHashMap<Path, CachedPackages> packageCache = new ConcurrentHashMap<>();

  private record CachedPackages(long stamp, List<EcorePackageInfo> packages) {}

  /**
   * {@inheritDoc}
   *
   * <p>Loads the providers again on each call.
   */
  @Override
  public List<String> list() {
    return List.of(vsumProviderManager.getMetamodelNames());
  }

  @Override
  public String ecoreModels(String name) {
    return ecoreModelLoader.loadEcoreModels(name);
  }

  @Override
  public List<EcorePackageInfo> installedEcorePackages() {
    Path providersDir = Path.of(vsumProperties.vsumProvidersDir());
    if (!Files.isDirectory(providersDir)) {
      return List.of();
    }
    List<EcorePackageInfo> packages = new ArrayList<>();
    try (Stream<Path> providers = Files.list(providersDir)) {
      providers
          .filter(Files::isDirectory)
          .sorted(Comparator.comparing(path -> path.getFileName().toString()))
          .forEach(
              provider ->
                  packages.addAll(cachedPackages(provider.getFileName().toString(), provider)));
    } catch (IOException e) {
      return List.of();
    }
    return List.copyOf(packages);
  }

  /**
   * {@inheritDoc}
   *
   * <p>The name is resolved against the providers folder by the file system, so its case
   * sensitivity applies.
   */
  @Override
  public List<EcorePackageInfo> ecorePackagesOf(String provider) {
    if (provider == null || provider.isBlank()) {
      return List.of();
    }
    return cachedPackages(provider, Path.of(vsumProperties.vsumProvidersDir()).resolve(provider));
  }

  /**
   * Reads the first {@code ecore:EPackage} element with a {@code name} attribute.
   *
   * @return the package, or null if there is none or its name is blank
   */
  static EcorePackageInfo readPackage(String provider, String xml) {
    Matcher name = PACKAGE_NAME.matcher(xml);
    if (!name.find()) {
      return null;
    }
    String packageName = name.group(1).trim();
    if (packageName.isBlank()) {
      return null;
    }
    int tagEnd = xml.indexOf('>', name.end());
    String tag = xml.substring(name.start(), tagEnd < 0 ? xml.length() : tagEnd);
    Matcher nsUri = NS_URI.matcher(tag);
    return new EcorePackageInfo(provider, packageName, nsUri.find() ? nsUri.group(1) : null);
  }

  private List<EcorePackageInfo> cachedPackages(String provider, Path providerDir) {
    Path ecoreDir = providerDir.resolve("ecore-models").toAbsolutePath().normalize();
    long stamp = directoryStamp(ecoreDir);
    CachedPackages cached = packageCache.get(ecoreDir);
    if (cached != null && stamp != -1L && cached.stamp() == stamp) {
      return cached.packages();
    }
    List<EcorePackageInfo> packages = readPackages(provider, ecoreDir);
    if (stamp != -1L) {
      packageCache.put(ecoreDir, new CachedPackages(stamp, packages));
    }
    return packages;
  }

  /** Changes when an ecore file is added, removed, or rewritten, which refreshes the cache. */
  private static long directoryStamp(Path ecoreDir) {
    if (!Files.isDirectory(ecoreDir)) {
      return 0L;
    }
    long stamp = 17L;
    try {
      for (Path file : ecoreFiles(ecoreDir)) {
        stamp = stamp * 31 + file.getFileName().toString().hashCode();
        stamp = stamp * 31 + Files.getLastModifiedTime(file).toMillis();
        stamp = stamp * 31 + Files.size(file);
      }
      return stamp;
    } catch (IOException e) {
      return -1L;
    }
  }

  private static List<EcorePackageInfo> readPackages(String provider, Path ecoreDir) {
    if (!Files.isDirectory(ecoreDir)) {
      return List.of();
    }
    try {
      List<EcorePackageInfo> packages = new ArrayList<>();
      for (Path file : ecoreFiles(ecoreDir)) {
        EcorePackageInfo ecorePackage = readPackageFromFile(provider, file);
        if (ecorePackage != null) {
          packages.add(ecorePackage);
        }
      }
      return List.copyOf(packages);
    } catch (IOException e) {
      return List.of();
    }
  }

  private static List<Path> ecoreFiles(Path ecoreDir) throws IOException {
    try (Stream<Path> files = Files.list(ecoreDir)) {
      return files
          .filter(Files::isRegularFile)
          .filter(path -> path.getFileName().toString().endsWith(".ecore"))
          .sorted(Comparator.comparing(path -> path.getFileName().toString()))
          .toList();
    }
  }

  private static EcorePackageInfo readPackageFromFile(String provider, Path ecoreFile) {
    try {
      return readPackage(provider, Files.readString(ecoreFile));
    } catch (IOException e) {
      return null;
    }
  }
}
