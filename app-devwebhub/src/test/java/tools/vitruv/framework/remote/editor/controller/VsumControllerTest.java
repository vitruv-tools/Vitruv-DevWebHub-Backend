package tools.vitruv.framework.remote.editor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.vitruv.framework.remote.editor.usecases.dtos.CreateVsumRequestBody;
import tools.vitruv.framework.remote.editor.usecases.dtos.UpdateVsumInfoRequestBody;
import tools.vitruv.framework.remote.editor.usecases.dtos.VsumInfoResponseBody;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.helper.OpenApiResponseSchema;

/**
 * VSUM endpoints of the Editor. Besides the walk-through in {@link #test()}, each endpoint's
 * response body is compared byte for byte, so that the VSUM use cases can move behind core-api
 * commands (spec 006 PR 7.1, T108) without changing the JSON.
 */
@IntegrationTest
class VsumControllerTest {
  private static final String METAMODEL = "SystemRootVsum";

  /**
   * Body of the 400 for an unknown VSUM where the VSUM is loaded: {@code VsumManager.getVsum}
   * calls {@code orElseThrow()} without a message.
   */
  private static final String UNKNOWN_VSUM = "No value present";

  /** The global exception handler sends the exception's message as text. */
  private static final String ERROR_CONTENT_TYPE = "text/plain;charset=UTF-8";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;

  @Test
  public void test() throws Exception {

    // no vsums yet
    mvc.perform(get("/v1/vsums")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));

    // create vsum
    val createVsumRequestBody =
        objectMapper.writeValueAsString(
            new CreateVsumRequestBody("SystemRootVsum", "First Vsum", "..."));

    val createVsumResponseBody =
        mvc.perform(
                post("/v1/vsums")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(createVsumRequestBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.metamodelName", is("SystemRootVsum")))
            .andExpect(jsonPath("$.name", is("First Vsum")))
            .andExpect(jsonPath("$.description", is("...")))
            .andReturn()
            .getResponse()
            .getContentAsString();

    // has one vsum now
    val vsumInfo = objectMapper.readValue(createVsumResponseBody, VsumInfoResponseBody.class);
    val vsumIdString = vsumInfo.id().toString();

    mvc.perform(get("/v1/vsums"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id", is(vsumIdString)))
        .andExpect(jsonPath("$[0].metamodelName", is(vsumInfo.metamodelName())))
        .andExpect(jsonPath("$[0].name", is(vsumInfo.name())))
        .andExpect(jsonPath("$[0].description", is(vsumInfo.description())));

    // update vsum info
    val updateVsumInfoRequestBody =
        objectMapper.writeValueAsString(
            new UpdateVsumInfoRequestBody("Updated Vsum Name", "Updated Vsum Description"));

    mvc.perform(
            put("/v1/vsums/" + vsumIdString)
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateVsumInfoRequestBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id", is(vsumIdString)))
        .andExpect(jsonPath("$.metamodelName", is(vsumInfo.metamodelName())))
        .andExpect(jsonPath("$.name", is("Updated Vsum Name")))
        .andExpect(jsonPath("$.description", is("Updated Vsum Description")));

    // get view types
    mvc.perform(get("/v1/vsums/" + vsumIdString + "/view-types"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0]", is("default")));

    mvc.perform(post("/v1/vsums/" + vsumIdString + "/view-types/default/selectors"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.selectableObjects", hasSize(2)))
        .andExpect(
            jsonPath(
                "$.selectableObjects[0].eClass",
                startsWith("http://vitruv.tools/methodologisttemplate/model")))
        .andExpect(
            jsonPath(
                "$.selectableObjects[1].eClass",
                startsWith("http://vitruv.tools/methodologisttemplate/model")))
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void listWithoutVsumsIsAnEmptyArray() throws Exception {
    mvc.perform(get("/v1/vsums"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().string("[]"));
  }

  @Test
  void createReturnsTheStoredVsum() throws Exception {
    val body =
        mvc.perform(
                post("/v1/vsums")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"metamodelName\":\"SystemRootVsum\",\"name\":\"Created\","
                            + "\"description\":\"A \\\"quoted\\\" text\"}"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andReturn()
            .getResponse()
            .getContentAsString();

    val id = objectMapper.readTree(body).get("id").asText();
    assertThat(body)
        .isEqualTo(
            "{\"id\":\""
                + id
                + "\",\"metamodelName\":\"SystemRootVsum\",\"name\":\"Created\","
                + "\"description\":\"A \\\"quoted\\\" text\"}");
    assertThat(id).hasSize(36);
  }

  @Test
  void createWithoutFieldsStoresNulls() throws Exception {
    val body =
        mvc.perform(post("/v1/vsums").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andReturn()
            .getResponse()
            .getContentAsString();

    val id = objectMapper.readTree(body).get("id").asText();
    assertThat(body)
        .isEqualTo(
            "{\"id\":\"" + id + "\",\"metamodelName\":null,\"name\":null,\"description\":null}");
  }

  @Test
  void listReturnsEveryVsumWithAllFields() throws Exception {
    val first = createVsum("First", "one");
    val second = createVsum("Second", "two");

    val body =
        mvc.perform(get("/v1/vsums"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andReturn()
            .getResponse()
            .getContentAsString();

    // The order of the stored VSUMs is not defined.
    val firstJson = vsumJson(first, "First", "one");
    val secondJson = vsumJson(second, "Second", "two");
    assertThat(body)
        .isIn("[" + firstJson + "," + secondJson + "]", "[" + secondJson + "," + firstJson + "]");
  }

  @Test
  void updateChangesNameAndDescriptionAndKeepsTheMetamodel() throws Exception {
    val id = createVsum("Before", "old");

    mvc.perform(
            put("/v1/vsums/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"After\",\"description\":\"new\"}"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().string(vsumJson(id, "After", "new")));

    mvc.perform(get("/v1/vsums"))
        .andExpect(status().isOk())
        .andExpect(content().string("[" + vsumJson(id, "After", "new") + "]"));
  }

  @Test
  void updateWithoutFieldsClearsNameAndDescription() throws Exception {
    val id = createVsum("Before", "old");

    mvc.perform(put("/v1/vsums/" + id).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    "{\"id\":\""
                        + id
                        + "\",\"metamodelName\":\"SystemRootVsum\",\"name\":null,"
                        + "\"description\":null}"));
  }

  @Test
  void updateOfAnUnknownVsumIsABadRequest() throws Exception {
    val id = UUID.randomUUID();

    mvc.perform(
            put("/v1/vsums/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"After\",\"description\":\"new\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("Vsum not found: " + id));
  }

  @Test
  void deleteRemovesTheVsum() throws Exception {
    val kept = createVsum("Kept", "stays");
    val deleted = createVsum("Deleted", "goes");

    // Load the VSUM first, so that deleting it also unloads it.
    mvc.perform(get("/v1/vsums/" + deleted + "/view-types")).andExpect(status().isOk());

    mvc.perform(delete("/v1/vsums/" + deleted))
        .andExpect(status().isOk())
        .andExpect(content().string(""));

    mvc.perform(get("/v1/vsums"))
        .andExpect(status().isOk())
        .andExpect(content().string("[" + vsumJson(kept, "Kept", "stays") + "]"));
    mvc.perform(get("/v1/vsums/" + deleted + "/view-types"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string(UNKNOWN_VSUM));
  }

  @Test
  void deleteOfAnUnknownVsumSucceeds() throws Exception {
    mvc.perform(delete("/v1/vsums/" + UUID.randomUUID()))
        .andExpect(status().isOk())
        .andExpect(content().string(""));
  }

  @Test
  void viewTypesAreAJsonArrayOfNames() throws Exception {
    val id = createVsum("View types", "");

    mvc.perform(get("/v1/vsums/" + id + "/view-types"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().string("[\"default\"]"));
  }

  @Test
  void viewTypesOfAnUnknownVsumAreABadRequest() throws Exception {
    val id = UUID.randomUUID();

    mvc.perform(get("/v1/vsums/" + id + "/view-types"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string(UNKNOWN_VSUM));
  }

  @Test
  void createSelectorReturnsItsIdAndTheSelectableObjects() throws Exception {
    val id = createVsum("Selector", "");

    val response =
        mvc.perform(post("/v1/vsums/" + id + "/view-types/default/selectors"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse();

    // The use case builds the JSON as a string, so it is sent as text.
    assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
    // The selectable objects are pretty-printed by the EMF serializer, with the platform's line
    // separator; the ids are new on each run and the order of the two roots varies.
    val body =
        response
            .getContentAsString()
            .replace("\r\n", "\n")
            .replaceAll("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "<id>");
    val prefix = "{\"id\":\"<id>\",\"selectableObjects\":[ {\n";
    val suffix = "\n} ]}";
    assertThat(body).startsWith(prefix).endsWith(suffix);
    assertThat(body.substring(prefix.length(), body.length() - suffix.length()).split("\n}, \\{\n"))
        .containsExactlyInAnyOrder(
            "  \"eClass\" : \"http://vitruv.tools/methodologisttemplate/model#//System\",\n"
                + "  \"_id\" : \"<id>\"",
            "  \"eClass\" : \"http://vitruv.tools/methodologisttemplate/model2#//Root\",\n"
                + "  \"_id\" : \"<id>\"");
    assertThat(
            OpenApiResponseSchema.violations(
                "post",
                "/api/v1/vsums/{vsumId}/view-types/{viewTypeName}/selectors",
                "200",
                response.getContentAsString()))
        .isEmpty();
  }

  @Test
  void createSelectorOfAnUnknownVsumIsABadRequest() throws Exception {
    val id = UUID.randomUUID();

    mvc.perform(post("/v1/vsums/" + id + "/view-types/default/selectors"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string(UNKNOWN_VSUM));
  }

  @Test
  void createSelectorOfAnUnknownViewTypeIsABadRequest() throws Exception {
    val id = createVsum("Selector", "");

    mvc.perform(post("/v1/vsums/" + id + "/view-types/missing/selectors"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("View type not found: missing"));
  }

  private UUID createVsum(String name, String description) throws Exception {
    val body =
        mvc.perform(
                post("/v1/vsums")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        objectMapper.writeValueAsString(
                            new CreateVsumRequestBody(METAMODEL, name, description))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(objectMapper.readTree(body).get("id").asText());
  }

  private static String vsumJson(UUID id, String name, String description) {
    return "{\"id\":\""
        + id
        + "\",\"metamodelName\":\""
        + METAMODEL
        + "\",\"name\":\""
        + name
        + "\",\"description\":\""
        + description
        + "\"}";
  }
}
