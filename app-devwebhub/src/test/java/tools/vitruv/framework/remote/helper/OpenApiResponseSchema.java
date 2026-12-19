package tools.vitruv.framework.remote.helper;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.yaml.snakeyaml.Yaml;

/**
 * Checks a response or request body against the {@code application/json} schema that {@code
 * VitruviusServer-openapi.yaml} declares for an operation. Supports {@code $ref}, {@code oneOf},
 * {@code type} (a name or, as in OpenAPI 3.1, a name and {@code "null"}), {@code enum}, {@code
 * properties}, {@code required}, {@code items}, {@code maxItems}, {@code format} ({@code uuid},
 * {@code date-time}) and {@code additionalProperties: true}; a schema with any other keyword, such
 * as the OpenAPI 3.0 {@code nullable}, or an unresolvable {@code $ref}, throws instead of passing
 * unchecked. An object schema with neither {@code properties} nor {@code additionalProperties:
 * true} must be empty, because generated clients type it so.
 */
public final class OpenApiResponseSchema {
  private static final Path OPENAPI_FILE = Path.of("..", "VitruviusServer-openapi.yaml");
  private static final String SCHEMA_PREFIX = "#/components/schemas/";
  private static final Set<String> KEYWORDS =
      Set.of(
          "$ref",
          "oneOf",
          "type",
          "enum",
          "properties",
          "required",
          "items",
          "maxItems",
          "format",
          "additionalProperties",
          "description");
  private static final Set<String> ONE_OF_SIBLINGS = Set.of("oneOf", "description");
  private static final ObjectMapper JSON =
      new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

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
    Map<String, Object> responses = child(child(operation, "responses"), status);
    return bodyViolations(document, responses, method + " " + path + " " + status, body);
  }

  /**
   * Returns how the body violates the declared schema of the operation's request body, or an empty
   * list if it matches.
   *
   * @param method the HTTP method, e.g. {@code post}
   * @param path the path as written in the file, e.g. {@code /api/v1/tasks/{taskId}/interaction}
   * @param body the request body as a client sends it
   */
  public static List<String> requestViolations(String method, String path, String body) {
    Map<String, Object> document = load();
    Map<String, Object> operation = child(child(child(document, "paths"), path), method);
    return bodyViolations(
        document, child(operation, "requestBody"), method + " " + path + " request", body);
  }

  private static List<String> bodyViolations(
      Map<String, Object> document, Map<String, Object> declared, String label, String body) {
    Map<String, Object> content = child(child(declared, "content"), "application/json");
    if (!content.containsKey("schema")) {
      throw new IllegalArgumentException("No application/json schema for " + label);
    }
    List<String> violations = new ArrayList<>();
    try {
      JsonNode node = JSON.readTree(body);
      if (node.isMissingNode()) {
        violations.add("$: body is empty");
      } else {
        check(document, child(content, "schema"), node, "$", violations);
      }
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
    requireSupported(schema, at);
    Object ref = schema.get("$ref");
    if (ref != null) {
      check(document, resolve(document, ref.toString(), at), node, at, violations);
      return;
    }
    if (schema.containsKey("oneOf")) {
      checkOneOf(document, schema, node, at, violations);
      return;
    }
    Object declared = schema.get("type");
    if (declared == null) {
      return;
    }
    List<?> types = declared instanceof List<?> names ? names : List.of(declared);
    List<?> values = list(schema.get("enum"));
    if (node.isNull() && types.contains("null")) {
      if (!values.isEmpty() && !values.contains(null)) {
        violations.add(at + ": null is not one of " + values);
      }
      return;
    }
    List<?> nonNull = types.stream().filter(name -> !"null".equals(name)).toList();
    if (nonNull.isEmpty()) {
      expect(node.isNull(), "null", node, at, violations);
      return;
    }
    if (nonNull.size() > 1) {
      throw new IllegalArgumentException(at + ": unsupported type " + declared);
    }
    String type = nonNull.get(0).toString();
    switch (type) {
      case "object" -> checkObject(document, schema, node, at, violations);
      case "array" -> checkArray(document, schema, node, at, violations);
      case "string" -> checkString(schema, node, at, violations);
      case "integer" -> expect(node.isIntegralNumber(), "an integer", node, at, violations);
      case "number" -> expect(node.isNumber(), "a number", node, at, violations);
      case "boolean" -> expect(node.isBoolean(), "a boolean", node, at, violations);
      default -> throw new IllegalArgumentException(at + ": unsupported type " + type);
    }
    if (!values.isEmpty()
        && values.stream().noneMatch(value -> String.valueOf(value).equals(node.asText()))) {
      violations.add(at + ": " + node + " is not one of " + values);
    }
  }

  private static void requireSupported(Map<String, Object> schema, String at) {
    for (String keyword : schema.keySet()) {
      if (!KEYWORDS.contains(keyword)) {
        throw new IllegalArgumentException(
            at
                + ": unsupported schema keyword "
                + keyword
                + ("nullable".equals(keyword) ? " (OpenAPI 3.0; 3.1 ignores it)" : ""));
      }
    }
    Object additional = schema.get("additionalProperties");
    if (additional != null && !Boolean.TRUE.equals(additional)) {
      throw new IllegalArgumentException(at + ": unsupported additionalProperties " + additional);
    }
    if (schema.containsKey("oneOf") && !ONE_OF_SIBLINGS.containsAll(schema.keySet())) {
      throw new IllegalArgumentException(at + ": oneOf with sibling keywords is unsupported");
    }
  }

  private static Map<String, Object> resolve(Map<String, Object> document, String ref, String at) {
    Map<String, Object> target =
        ref.startsWith(SCHEMA_PREFIX)
            ? child(
                child(child(document, "components"), "schemas"),
                ref.substring(SCHEMA_PREFIX.length()))
            : Map.of();
    if (target.isEmpty()) {
      throw new IllegalArgumentException(at + ": unresolvable $ref " + ref);
    }
    return target;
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
    if (!schema.containsKey("properties")
        && !Boolean.TRUE.equals(schema.get("additionalProperties"))
        && !node.isEmpty()) {
      List<String> names = new ArrayList<>();
      node.fieldNames().forEachRemaining(names::add);
      violations.add(at + ": declares no properties but has " + names);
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
    Object format = schema.get("format");
    if (format == null) {
      return;
    }
    switch (format.toString()) {
      case "uuid" -> {
        try {
          UUID.fromString(node.asText());
        } catch (IllegalArgumentException e) {
          violations.add(at + ": is not a UUID: " + node.asText());
        }
      }
      case "date-time" -> {
        try {
          OffsetDateTime.parse(node.asText());
        } catch (DateTimeParseException e) {
          violations.add(at + ": is not a date-time: " + node.asText());
        }
      }
      default -> throw new IllegalArgumentException(at + ": unsupported format " + format);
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
