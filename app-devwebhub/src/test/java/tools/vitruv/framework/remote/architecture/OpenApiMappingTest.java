package tools.vitruv.framework.remote.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.yaml.snakeyaml.Yaml;

/**
 * Checks that {@code VitruviusServer-openapi.yaml} documents exactly the endpoints of the REST
 * controllers: every request mapping has a path and method in the file, and the file has no path
 * or method without a mapping. Also checks that the file, which declares OpenAPI 3.1, has no
 * {@code nullable}, which only OpenAPI 3.0 knows.
 */
class OpenApiMappingTest {
  private static final String BASE_PACKAGE = "tools.vitruv.framework.remote";
  private static final Path OPENAPI_FILE = Path.of("..", "VitruviusServer-openapi.yaml");
  private static final Set<String> HTTP_METHODS =
      Set.of("get", "put", "post", "delete", "patch", "head", "options", "trace");

  @Test
  void openApiFileDocumentsExactlyTheControllerMappings() throws Exception {
    Set<String> mapped = controllerMappings(contextPath());
    Set<String> documented = openApiOperations();

    Set<String> undocumented = new TreeSet<>(mapped);
    undocumented.removeAll(documented);
    Set<String> unmapped = new TreeSet<>(documented);
    unmapped.removeAll(mapped);

    assertThat(undocumented).as("mappings missing in %s", OPENAPI_FILE).isEmpty();
    assertThat(unmapped).as("operations in %s without a mapping", OPENAPI_FILE).isEmpty();
  }

  @Test
  void openApiFileDeclaresNullValuesAsOpenApi31Does() throws Exception {
    Set<String> nullable = new TreeSet<>();
    try (Reader reader = Files.newBufferedReader(OPENAPI_FILE)) {
      collectKey(new Yaml().load(reader), "nullable", "", nullable);
    }

    assertThat(nullable).as("nullable, which OpenAPI 3.1 ignores, in %s", OPENAPI_FILE).isEmpty();
  }

  private static void collectKey(Object value, String key, String at, Set<String> found) {
    if (value instanceof Map<?, ?> map) {
      map.forEach(
          (name, child) -> {
            if (key.equals(name)) {
              found.add(at);
            }
            collectKey(child, key, at + "/" + name, found);
          });
    } else if (value instanceof List<?> list) {
      for (int i = 0; i < list.size(); i++) {
        collectKey(list.get(i), key, at + "/" + i, found);
      }
    }
  }

  private static String contextPath() throws IOException {
    try (InputStream in =
        OpenApiMappingTest.class.getClassLoader().getResourceAsStream("application.yaml")) {
      Map<String, Object> config = new Yaml().load(in);
      Map<String, Object> server = child(config, "server");
      Map<String, Object> servlet = child(server, "servlet");
      Object path = servlet.get("context-path");
      return path == null ? "" : path.toString();
    }
  }

  private static Set<String> controllerMappings(String contextPath) throws ClassNotFoundException {
    var scanner = new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
    Set<String> mappings = new TreeSet<>();
    for (BeanDefinition definition : scanner.findCandidateComponents(BASE_PACKAGE)) {
      Class<?> controller = Class.forName(definition.getBeanClassName());
      RequestMapping classMapping =
          AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
      String[] prefixes = classMapping == null ? new String[] {""} : paths(classMapping);
      for (Method method : controller.getDeclaredMethods()) {
        RequestMapping mapping =
            AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
        if (mapping == null) {
          continue;
        }
        for (String prefix : prefixes) {
          for (String path : paths(mapping)) {
            if (mapping.method().length == 0) {
              // A mapping without a method accepts all methods; the file cannot match it.
              mappings.add("ANY " + contextPath + prefix + path);
            }
            for (RequestMethod requestMethod : mapping.method()) {
              mappings.add(requestMethod.name() + " " + contextPath + prefix + path);
            }
          }
        }
      }
    }
    return mappings;
  }

  private static String[] paths(RequestMapping mapping) {
    return mapping.path().length == 0 ? new String[] {""} : mapping.path();
  }

  private static Set<String> openApiOperations() throws IOException {
    try (Reader reader = Files.newBufferedReader(OPENAPI_FILE)) {
      Map<String, Object> document = new Yaml().load(reader);
      Set<String> operations = new TreeSet<>();
      child(document, "paths")
          .forEach(
              (path, item) ->
                  asMap(item).keySet().stream()
                      .filter(HTTP_METHODS::contains)
                      .forEach(method -> operations.add(method.toUpperCase() + " " + path)));
      return operations;
    }
  }

  private static Map<String, Object> child(Map<String, Object> map, String key) {
    return asMap(map.get(key));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> asMap(Object value) {
    return value == null ? Map.of() : (Map<String, Object>) value;
  }
}
