package tools.vitruv.framework.remote.helper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.yaml.snakeyaml.Yaml;

/**
 * Checks a response body against the {@code application/json} schema that {@code
 * VitruviusServer-openapi.yaml} declares for an operation. Supports the keywords the file uses:
 * {@code $ref}, {@code oneOf}, {@code type}, {@code nullable}, {@code properties}, {@code
 * required}, {@code items}, {@code maxItems} and {@code format: uuid}.
 */
public final class OpenApiResponseSchema {
  private static final Path OPENAPI_FILE = Path.of("..", "VitruviusServer-openapi.yaml");
  private static final String SCHEMA_PREFIX = "#/components/schemas/";
  private static final ObjectMapper JSON = new ObjectMapper();

  private OpenApiResponseSchema() {}

  /**
   * Returns how the body violates the declared schema of the operation's response, or an empty
   * list if it matches.
   *
   * @param method the HTTP method, e.g. {@code post}
   * @param path the path as written in the file, e.g. {@code /api/v1/views}
   * @param status the response status, e.g. {@code 200}
   * @param body the response body as sent by the server
   */
  public static List<String> violations(String method, String path, String status, String body) {
    Map<String, Object> document = load();
    Map<String, Object> operation = child(child(child(document, "paths"), path), method);
    Map<String, Object> content =
        child(child(child(child(operation, "responses"), status), "content"), "application/json");
    if (!content.containsKey("schema")) {
      throw new IllegalArgumentException(
          "No application/json schema for " + method + " " + path + " " + status);
    }
    List<String> violations = new ArrayList<>();
    try {
      check(document, child(content, "schema"), JSON.readTree(body), "$", violations);
    } catch (IOException e) {
      violations.add("$: body is not JSON: " + e.getMessage());
    }
    return violations;
  }

  private static void check(
      Map<String, Object> document,
      Map<String, Object> schema,
      JsonNode node,
      String at,
      List<String> violations) {
    Object ref = schema.get("$ref");
    if (ref != null) {
      String name = ref.toString().substring(SCHEMA_PREFIX.length());
      Map<String, Object> target = child(child(child(document, "components"), "schemas"), name);
      check(document, target, node, at, violations);
      return;
    }
    if (schema.containsKey("oneOf")) {
      checkOneOf(document, schema, node, at, violations);
      return;
    }
    if (node.isNull() && Boolean.TRUE.equals(schema.get("nullable"))) {
      return;
    }
    Object type = schema.get("type");
    if (type == null) {
      return;
    }
    switch (type.toString()) {
      case "object" -> checkObject(document, schema, node, at, violations);
      case "array" -> checkArray(document, schema, node, at, violations);
      case "string" -> checkString(schema, node, at, violations);
      case "integer" -> expect(node.isIntegralNumber(), "an integer", node, at, violations);
      case "number" -> expect(node.isNumber(), "a number", node, at, violations);
      case "boolean" -> expect(node.isBoolean(), "a boolean", node, at, violations);
      default -> violations.add(at + ": unsupported type " + type);
    }
  }

  private static void checkOneOf(
      Map<String, Object> document,
      Map<String, Object> schema,
      JsonNode node,
      String at,
      List<String> violations) {
    long matching =
        list(schema.get("oneOf")).stream()
            .filter(
                alternative -> {
                  List<String> own = new ArrayList<>();
                  check(document, asMap(alternative), node, at, own);
                  return own.isEmpty();
                })
            .count();
    if (matching != 1) {
      violations.add(at + ": matches " + matching + " alternatives of oneOf instead of one");
    }
  }

  private static void checkObject(
      Map<String, Object> document,
      Map<String, Object> schema,
      JsonNode node,
      String at,
      List<String> violations) {
    if (!expect(node.isObject(), "an object", node, at, violations)) {
      return;
    }
    for (Object required : list(schema.get("required"))) {
      if (!node.has(required.toString())) {
        violations.add(at + ": misses the required property " + required);
      }
    }
    child(schema, "properties")
        .forEach(
            (name, property) -> {
              if (node.has(name)) {
                check(document, asMap(property), node.get(name), at + "." + name, violations);
              }
            });
  }

  private static void checkArray(
      Map<String, Object> document,
      Map<String, Object> schema,
      JsonNode node,
      String at,
      List<String> violations) {
    if (!expect(node.isArray(), "an array", node, at, violations)) {
      return;
    }
    Object maxItems = schema.get("maxItems");
    if (maxItems != null && node.size() > ((Number) maxItems).intValue()) {
      violations.add(at + ": has more than " + maxItems + " items");
    }
    Map<String, Object> items = child(schema, "items");
    for (int i = 0; i < node.size(); i++) {
      check(document, items, node.get(i), at + "[" + i + "]", violations);
    }
  }

  private static void checkString(
      Map<String, Object> schema, JsonNode node, String at, List<String> violations) {
    if (!expect(node.isTextual(), "a string", node, at, violations)) {
      return;
    }
    if ("uuid".equals(schema.get("format"))) {
      try {
        UUID.fromString(node.asText());
      } catch (IllegalArgumentException e) {
        violations.add(at + ": is not a UUID: " + node.asText());
      }
    }
  }

  private static boolean expect(
      boolean holds, String expected, JsonNode node, String at, List<String> violations) {
    if (!holds) {
      violations.add(at + ": expected " + expected + " but was " + node.getNodeType());
    }
    return holds;
  }

  private static Map<String, Object> load() {
    try (Reader reader = Files.newBufferedReader(OPENAPI_FILE)) {
      return new Yaml().load(reader);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Map<String, Object> child(Map<String, Object> map, String key) {
    return asMap(map.get(key));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> asMap(Object value) {
    return value == null ? Map.of() : (Map<String, Object>) value;
  }

  private static List<?> list(Object value) {
    return value == null ? List.of() : (List<?>) value;
  }
}
