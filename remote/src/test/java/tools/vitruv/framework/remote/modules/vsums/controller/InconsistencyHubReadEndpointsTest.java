package tools.vitruv.framework.remote.modules.vsums.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistency;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyState;
import tools.vitruv.framework.remote.modules.vsums.model.entities.ViewUpdate;
import tools.vitruv.framework.remote.modules.vsums.model.entities.ViewUpdateRepo;
import tools.vitruv.framework.remote.modules.vsums.model.manager.ViewManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;

/**
 * Records the Hub's read responses that change their data source in spec 006 PR 4.2: context,
 * model snapshot and view updates. Each response body is compared with a recorded file in
 * {@code hub-read-responses/}. The ids the test knows become fixed placeholders ({@code <item>},
 * {@code <vsum>}, {@code <view>}, {@code <task>}), so a mix-up between them shows; other UUIDs are
 * numbered in order of appearance and timestamps are replaced, with the timestamps that come from
 * stored snapshots checked separately. So the Hub's responses stay byte-identical while their data
 * moves behind core-api (T040, T046).
 *
 * <p>Run with {@code -Dhub.responses.record=true} from the module directory to rewrite the files.
 */
@IntegrationTest
class InconsistencyHubReadEndpointsTest {

  private static final String RECORDED = "hub-read-responses/";
  private static final Path RECORD_TO = Path.of("src/test/resources", RECORDED);
  private static final Pattern UUID_PATTERN =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
  private static final Pattern TIMESTAMP_PATTERN =
      Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
  private static final Pattern STORAGE_PATTERN = Pattern.compile("file:/[^\"#]*/vsum-storage/");
  private static final Pattern LENGTH_PATTERN = Pattern.compile("\"resourceSetLength\":\\d+");

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private OpenInconsistencyRepo openInconsistencyRepo;
  @Autowired private ViewManager viewManager;
  @Autowired private ViewService viewService;
  @Autowired private ViewUpdateRepo viewUpdateRepo;

  private SystemRootInteractionPropagationTestSupport support;
  private final Map<String, String> known = new HashMap<>();

  @BeforeEach
  void setUp() {
    support = new SystemRootInteractionPropagationTestSupport(mvc, objectMapper);
    known.clear();
  }

  @Test
  void viewUpdatesListTheSavedSnapshotsOfTheVsumNewestFirst() throws Exception {
    val vsumId = support.createVsum("Hub read: view updates");
    val viewId = support.openViewWithSystem(vsumId).viewId();
    viewService.saveViewSnapshot(viewManager.getView(viewId));
    viewService.saveViewSnapshot(viewManager.getView(viewId));
    // Give the two snapshots an order that does not depend on how fast they were saved.
    val saved = viewUpdateRepo.findByVsumInfoIdOrderByTimestampDesc(vsumId);
    val older = saved.get(0);
    val newer = saved.get(1);
    older.setTimestamp(Instant.now().minus(Duration.ofHours(1)));
    newer.setTimestamp(Instant.now());
    viewUpdateRepo.saveAll(List.of(older, newer));
    known.put(older.getId().toString(), "<older>");
    known.put(newer.getId().toString(), "<newer>");
    val item = saveItem(vsumId, viewId, OpenInconsistencyState.RESOLVED);

    val body = assertResponse(item, "/view-updates", 200, "view-updates.json");
    // The recorded file replaces lengths, which depend on the platform's line separator, and
    // timestamps; both are compared with the stored snapshots here.
    for (JsonNode update : objectMapper.readTree(body)) {
      ViewUpdate stored = viewUpdateRepo.findById(UUID.fromString(update.get("id").asText())).get();
      assertThat(Instant.parse(update.get("timestamp").asText())).isEqualTo(stored.getTimestamp());
      assertThat(update.get("resourceSetLength").asInt())
          .isEqualTo(stored.getEncodedResourceSet().length());
    }
  }

  @Test
  void modelOfAResolvedItemWithoutStoredSnapshotShowsTheLatestSavedSnapshot() throws Exception {
    val vsumId = support.createVsum("Hub read: latest snapshot");
    val viewId = support.openViewWithSystem(vsumId).viewId();
    viewService.saveViewSnapshot(viewManager.getView(viewId));
    val item = saveItem(vsumId, viewId, OpenInconsistencyState.RESOLVED);

    val body = assertResponse(item, "/model", 200, "model-latest-snapshot.json");
    assertThat(Instant.parse(objectMapper.readTree(body).get("snapshotTimestamp").asText()))
        .isEqualTo(viewUpdateRepo.findFirstByVsumInfoIdOrderByTimestampDesc(vsumId).getTimestamp());
  }

  @Test
  void modelOfAResolvedItemWithoutAnySnapshotShowsTheStillOpenView() throws Exception {
    val vsumId = support.createVsum("Hub read: open view");
    val viewId = support.openViewWithSystem(vsumId).viewId();
    val item = saveItem(vsumId, viewId, OpenInconsistencyState.RESOLVED);

    assertResponse(item, "/model", 200, "model-open-view.json");
  }

  @Test
  void modelOfAnOpenItemShowsItsParkedViewBeforeAnySavedSnapshot() throws Exception {
    val vsumId = support.createVsum("Hub read: parked view");
    val viewId = support.openViewWithSystem(vsumId).viewId();
    viewService.saveViewSnapshot(viewManager.getView(viewId));
    val item = saveItem(vsumId, viewId, OpenInconsistencyState.OPEN);

    assertResponse(item, "/model", 200, "model-open-parked-view.json");
  }

  @Test
  void modelOfAResolvedItemWithNothingToShowIsNotFound() throws Exception {
    val vsumId = support.createVsum("Hub read: nothing to show");
    val item = saveItem(vsumId, UUID.randomUUID(), OpenInconsistencyState.RESOLVED);

    assertResponse(item, "/model", 404, "model-resolved-not-found.json");
  }

  @Test
  void modelOfAnOpenItemWithoutViewOrSnapshotIsNotFound() throws Exception {
    val vsumId = support.createVsum("Hub read: open item without view");
    val item = saveItem(vsumId, null, OpenInconsistencyState.OPEN);

    assertResponse(item, "/model", 404, "model-open-not-found.json");
  }

  @Test
  void contextOfAnOpenItemIsEmptyWithANote() throws Exception {
    val vsumId = support.createVsum("Hub read: open context");
    val item = saveItem(vsumId, null, OpenInconsistencyState.OPEN);

    assertResponse(item, "/context", 200, "context-open.json");
  }

  @Test
  void contextOfAResolvedItemShowsTheElementsAndCorrespondencesOfTheVsum() throws Exception {
    val vsumId = support.createVsum("Hub read: resolved context");
    val item = saveItem(vsumId, null, OpenInconsistencyState.RESOLVED);

    assertResponse(item, "/context", 200, "context-resolved.json", this::canonicalContext);
  }

  @Test
  void contextOfAResolvedItemOfAnUnknownVsumIsEmptyWithANote() throws Exception {
    val item = saveItem(UUID.randomUUID(), null, OpenInconsistencyState.RESOLVED);

    assertResponse(item, "/context", 200, "context-unknown-vsum.json");
  }

  @Test
  void listingMarksOpenItemsOfLostTasksFailed() throws Exception {
    val vsumId = support.createVsum("Hub read: lost task");
    val item = saveItem(vsumId, null, OpenInconsistencyState.OPEN);

    val response = mvc.perform(get("/v1/inconsistencies?state=ALL")).andReturn().getResponse();

    assertThat(response.getStatus()).isEqualTo(200);
    val reconciled = openInconsistencyRepo.findById(item.getId()).orElseThrow();
    assertThat(reconciled.getState()).isEqualTo(OpenInconsistencyState.FAILED);
    assertThat(reconciled.getMessage())
        .isEqualTo(
            "Propagation task lost after server restart. "
                + "Go to the editor, apply an update, and park a new inconsistency.");
  }

  private OpenInconsistency saveItem(UUID vsumId, UUID viewId, OpenInconsistencyState state) {
    val item = new OpenInconsistency();
    item.setVsumId(vsumId);
    item.setTaskId(UUID.randomUUID());
    item.setViewId(viewId);
    item.setVsumName("Hub read test");
    item.setTitle("Pick a device");
    item.setMessage("Pick a device");
    item.setInteractionJson("{\"message\":\"Pick a device\"}");
    item.setState(state);
    item.setCreatedAt(Instant.now());
    val saved = openInconsistencyRepo.save(item);
    known.put(saved.getId().toString(), "<item>");
    known.put(vsumId.toString(), "<vsum>");
    known.put(saved.getTaskId().toString(), "<task>");
    if (viewId != null) {
      known.put(viewId.toString(), "<view>");
    }
    return saved;
  }

  private String assertResponse(OpenInconsistency item, String path, int status, String file)
      throws Exception {
    return assertResponse(item, path, status, file, UnaryOperator.identity());
  }

  /** Compares the normalized response with the recorded file and returns the raw body. */
  private String assertResponse(
      OpenInconsistency item,
      String path,
      int status,
      String file,
      UnaryOperator<String> canonical)
      throws Exception {
    val response =
        mvc.perform(get("/v1/inconsistencies/" + item.getId() + path)).andReturn().getResponse();
    val raw = response.getContentAsString(StandardCharsets.UTF_8);
    val body = normalize(canonical.apply(raw));
    if (Boolean.getBoolean("hub.responses.record")) {
      Files.createDirectories(RECORD_TO);
      Files.writeString(RECORD_TO.resolve(file), body + "\n", StandardCharsets.UTF_8);
    }
    assertThat(response.getStatus()).as("status of %s", path).isEqualTo(status);
    assertThat(body).as("body of %s", path).isEqualTo(read(file));
    return raw;
  }

  /**
   * Makes a context response independent of the order in which the selector returns its root
   * objects: elements are identified and sorted by URI, correspondences become sorted URI pairs.
   */
  private String canonicalContext(String body) {
    try {
      ObjectNode context = (ObjectNode) objectMapper.readTree(body);
      Map<String, String> uriById = new HashMap<>();
      context
          .get("elements")
          .forEach(e -> uriById.put(e.get("id").asText(), e.get("uri").asText()));
      List<ObjectNode> elements = new ArrayList<>();
      for (JsonNode element : context.get("elements")) {
        ObjectNode copy = element.deepCopy();
        copy.put("id", uriById.get(element.get("id").asText()));
        if (!element.get("parentId").isNull()) {
          copy.put("parentId", uriById.get(element.get("parentId").asText()));
        }
        elements.add(copy);
      }
      elements.sort(Comparator.comparing(e -> e.get("id").asText()));
      List<String> correspondences = new ArrayList<>();
      for (JsonNode edge : context.get("correspondences")) {
        List<String> ends =
            new ArrayList<>(
                List.of(
                    uriById.get(edge.get("sourceId").asText())
                        + " "
                        + edge.get("sourceLabel").asText(),
                    uriById.get(edge.get("targetId").asText())
                        + " "
                        + edge.get("targetLabel").asText()));
        Collections.sort(ends);
        correspondences.add(String.join(" <-> ", ends));
      }
      Collections.sort(correspondences);
      context.set("elements", objectMapper.valueToTree(elements));
      context.set("correspondences", objectMapper.valueToTree(correspondences));
      return objectMapper.writeValueAsString(context);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * Replaces the known ids by their placeholders and numbers the other UUIDs in order of first
   * appearance; replaces timestamps, the storage folder and resource set lengths; turns the pretty
   * printer's CRLF into LF, as on Linux.
   */
  private String normalize(String body) {
    Map<String, String> placeholders = new LinkedHashMap<>();
    Matcher matcher = UUID_PATTERN.matcher(body);
    StringBuilder normalized = new StringBuilder();
    while (matcher.find()) {
      String placeholder =
          known.containsKey(matcher.group())
              ? known.get(matcher.group())
              : placeholders.computeIfAbsent(
                  matcher.group(), id -> "uuid-" + (placeholders.size() + 1));
      matcher.appendReplacement(normalized, placeholder);
    }
    matcher.appendTail(normalized);
    String result = TIMESTAMP_PATTERN.matcher(normalized).replaceAll("<timestamp>");
    result = STORAGE_PATTERN.matcher(result).replaceAll("file:<vsum-storage>/");
    result = LENGTH_PATTERN.matcher(result).replaceAll("\"resourceSetLength\":<length>");
    return result.replace("\\r\\n", "\\n");
  }

  private static String read(String file) throws IOException {
    ClassLoader loader = InconsistencyHubReadEndpointsTest.class.getClassLoader();
    try (InputStream recorded = loader.getResourceAsStream(RECORDED + file)) {
      assertThat(recorded).as("recorded file %s", file).isNotNull();
      return new String(recorded.readAllBytes(), StandardCharsets.UTF_8).stripTrailing();
    }
  }
}
