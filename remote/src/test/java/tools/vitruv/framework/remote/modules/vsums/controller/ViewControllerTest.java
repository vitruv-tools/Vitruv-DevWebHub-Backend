package tools.vitruv.framework.remote.modules.vsums.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.UUID;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.helper.OpenApiResponseSchema;
import tools.vitruv.framework.remote.modules.vsums.model.manager.VsumManager;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.CreateVsumRequestBody;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.OpenViewRequestBody;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.VsumInfoResponseBody;

/**
 * View endpoints of the Editor. Besides the walk-through in {@link #test()}, each endpoint's
 * response body is compared as a string, so that the view use cases can move behind core-api
 * commands (spec 006 PR 7.1, T108) without changing the JSON.
 */
@IntegrationTest
class ViewControllerTest {
  /** The global exception handler sends the exception's message as text. */
  private static final String ERROR_CONTENT_TYPE = "text/plain;charset=UTF-8";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private VsumManager vsumManager;

  @Test
  public void test() throws Exception {

    // create vsum
    val vsumId = createVsum();

    val openViewResponseBody = openView(vsumId);
    val view = objectMapper.readTree(openViewResponseBody);
    val viewId = UUID.fromString(view.get("id").asText());
    val normalizedResponseResourceSet = objectMapper.writeValueAsString(view.get("resourceSet"));
    val normalizedExpectedInitial = objectMapper.writeValueAsString(objectMapper.readTree(INITIAL));

    assertThat(normalizedResponseResourceSet).isEqualTo(normalizedExpectedInitial);

    // first commit
    mvc.perform(
            put("/v1/views/" + viewId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(FIRST_UPDATE_REQUEST))
        .andExpect(status().isOk());

    // first update
    val firstUpdateResponseBody =
        mvc.perform(post("/v1/views/" + viewId + "/apply-update"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    val normalizedActualFirstUpdateResponse =
        objectMapper.writeValueAsString(objectMapper.readTree(firstUpdateResponseBody));
    val normalizedExpectedFirstUpdateResponse =
        objectMapper.writeValueAsString(objectMapper.readTree(FIRST_UPDATE_RESPONSE));
    assertThat(normalizedActualFirstUpdateResponse)
        .isEqualTo(normalizedExpectedFirstUpdateResponse);

    // close view
    mvc.perform(delete("/v1/views/" + viewId)).andExpect(status().isOk());

    // check view is closed
    mvc.perform(get("/v1/views/" + viewId)).andExpect(status().is4xxClientError());

    // open view again
    val openViewResponseBody2 = openView(vsumId);
    val view2 = objectMapper.readTree(openViewResponseBody2);
    val viewId2 = UUID.fromString(view2.get("id").asText());
    val normalizedResponseResourceSet2 = objectMapper.writeValueAsString(view2.get("resourceSet"));
    assertThat(normalizedResponseResourceSet2).isEqualTo(normalizedExpectedFirstUpdateResponse);

    // close view again
    mvc.perform(delete("/v1/views/" + viewId2)).andExpect(status().isOk());

    vsumManager.evictVsum(vsumId);

    val openViewResponseBody3 = openView(vsumId);
    val view3 = objectMapper.readTree(openViewResponseBody3);
    val normalizedResponseResourceSet3 = objectMapper.writeValueAsString(view3.get("resourceSet"));
    assertThat(normalizedResponseResourceSet3).contains(normalizedExpectedFirstUpdateResponse);
  }

  private UUID createVsum() throws Exception {
    val createVsumRequestBody =
        objectMapper.writeValueAsString(
            new CreateVsumRequestBody("SystemRootVsum", "First Vsum", "..."));

    val createVsumResponseBody =
        mvc.perform(
                post("/v1/vsums")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(createVsumRequestBody))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    val vsumInfo = objectMapper.readValue(createVsumResponseBody, VsumInfoResponseBody.class);
    return vsumInfo.id();
  }

  private String openView(UUID vsumId) throws Exception {
    // create selector
    val createSelectorResponseBody =
        mvc.perform(post("/v1/vsums/" + vsumId + "/view-types/default/selectors"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    val selector = objectMapper.readTree(createSelectorResponseBody);
    val selectorId = UUID.fromString(selector.get("id").asText());
    val object0EClass = selector.get("selectableObjects").get(0).get("eClass").asText();
    val selectedObjectIndex = object0EClass.contains("System") ? 0 : 1;
    val selectedObjectId =
        selector.get("selectableObjects").get(selectedObjectIndex).get("_id").asText();

    // open view
    val openViewRequestBody =
        objectMapper.writeValueAsString(
            new OpenViewRequestBody(
                vsumId, selectorId, new UUID[] {UUID.fromString(selectedObjectId)}));

    return mvc.perform(
            post("/v1/views").contentType(MediaType.APPLICATION_JSON).content(openViewRequestBody))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void openViewReturnsItsIdAndTheResourceSet() throws Exception {
    val selection = select(createVsum());

    val response =
        mvc.perform(openViewRequest(selection, "[\"" + selection.objectId() + "\"]"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andReturn()
            .getResponse();

    val body = lines(response.getContentAsString());
    val id = objectMapper.readTree(body).get("id").asText();
    assertThat(id).hasSize(36);
    assertThat(body)
        .isEqualTo("{\"id\":\"" + id + "\",\"resourceSet\":" + INITIAL_SERIALIZED + "}");
    assertThat(OpenApiResponseSchema.violations("post", "/api/v1/views", "200", body)).isEmpty();
  }

  @Test
  void openViewWithAnUnknownSelectorIsABadRequest() throws Exception {
    val vsumId = createVsum();
    val selectorId = UUID.randomUUID();
    val request =
        post("/v1/views")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"vsumId\":\""
                    + vsumId
                    + "\",\"selectorId\":\""
                    + selectorId
                    + "\",\"selectedObjectIds\":[\""
                    + UUID.randomUUID()
                    + "\"]}");

    mvc.perform(request)
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("Selector not found: " + selectorId));
  }

  @Test
  void openViewWithoutSelectedObjectsIsABadRequest() throws Exception {
    val selection = select(createVsum());

    mvc.perform(openViewRequest(selection, "[]"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(
            content().string("No selected objects found for selector: " + selection.selectorId()));
  }

  @Test
  void openViewWithoutSelectedObjectIdsIsABadRequest() throws Exception {
    val selection = select(createVsum());

    // Before PR 7.1b, the body was the message of a NullPointerException; only the status is
    // pinned.
    mvc.perform(openViewRequest(selection, "null"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE));
  }

  @Test
  void openViewUsesUpTheSelector() throws Exception {
    val selection = select(createVsum());
    val selectedObjectIds = "[\"" + selection.objectId() + "\"]";
    mvc.perform(openViewRequest(selection, selectedObjectIds)).andExpect(status().isOk());

    mvc.perform(openViewRequest(selection, selectedObjectIds))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("Selector not found: " + selection.selectorId()));
  }

  @Test
  void commitWithoutChangesReturnsAnEmptyArray() throws Exception {
    val viewId = openViewId(createVsum());

    mvc.perform(put("/v1/views/" + viewId).contentType(MediaType.APPLICATION_JSON).content(INITIAL))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().string("[]"));
    assertThat(OpenApiResponseSchema.violations("put", "/api/v1/views/{viewId}", "200", "[]"))
        .isEmpty();
  }

  @Test
  void commitReturnsTheChangeAsJson() throws Exception {
    val viewId = openViewId(createVsum());

    val response =
        mvc.perform(
                put("/v1/views/" + viewId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(ONE_COMPONENT_REQUEST))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andReturn()
            .getResponse();

    assertThat(lines(response.getContentAsString())).isEqualTo(ONE_COMPONENT_CHANGE);
    assertThat(
            OpenApiResponseSchema.violations(
                "put", "/api/v1/views/{viewId}", "200", response.getContentAsString()))
        .isEmpty();
  }

  @Test
  void commitToAnUnknownViewIsABadRequest() throws Exception {
    val viewId = UUID.randomUUID();

    mvc.perform(put("/v1/views/" + viewId).contentType(MediaType.APPLICATION_JSON).content("[]"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("View not found: " + viewId));
  }

  @Test
  void applyUpdateReturnsTheUpdatedResourceSet() throws Exception {
    val viewId = openViewId(createVsum());
    mvc.perform(
            put("/v1/views/" + viewId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(ONE_COMPONENT_REQUEST))
        .andExpect(status().isOk());

    val response =
        mvc.perform(post("/v1/views/" + viewId + "/apply-update"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andReturn()
            .getResponse();

    assertThat(lines(response.getContentAsString())).isEqualTo(ONE_COMPONENT_SERIALIZED);
    assertThat(
            OpenApiResponseSchema.violations(
                "post",
                "/api/v1/views/{viewId}/apply-update",
                "200",
                response.getContentAsString()))
        .isEmpty();
  }

  @Test
  void applyUpdateOfAnUnknownViewIsABadRequest() throws Exception {
    val viewId = UUID.randomUUID();

    mvc.perform(post("/v1/views/" + viewId + "/apply-update"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("View not found: " + viewId));
  }

  @Test
  void asyncApplyUpdateReturnsOnlyTheTaskId() throws Exception {
    val viewId = openViewId(createVsum());

    val body =
        mvc.perform(post("/v1/views/" + viewId + "/apply-update/async"))
            .andExpect(status().isAccepted())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andReturn()
            .getResponse()
            .getContentAsString();

    val taskId = objectMapper.readTree(body).get("taskId").asText();
    assertThat(taskId).hasSize(36);
    assertThat(body).isEqualTo("{\"taskId\":\"" + taskId + "\"}");
    awaitTask(taskId);
  }

  @Test
  void asyncApplyUpdateOfAnUnknownViewIsABadRequest() throws Exception {
    val viewId = UUID.randomUUID();

    mvc.perform(post("/v1/views/" + viewId + "/apply-update/async"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("View not found: " + viewId));
  }

  @Test
  void closeViewHasAnEmptyBodyAndClosesTheView() throws Exception {
    val viewId = openViewId(createVsum());

    mvc.perform(delete("/v1/views/" + viewId))
        .andExpect(status().isOk())
        .andExpect(content().string(""));

    mvc.perform(post("/v1/views/" + viewId + "/apply-update"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("View not found: " + viewId));
  }

  @Test
  void closeOfAnUnknownViewSucceeds() throws Exception {
    mvc.perform(delete("/v1/views/" + UUID.randomUUID()))
        .andExpect(status().isOk())
        .andExpect(content().string(""));
  }

  /** A selector of the default view type and the id of its selectable {@code System} object. */
  private record Selection(UUID vsumId, UUID selectorId, String objectId) {}

  private Selection select(UUID vsumId) throws Exception {
    val body =
        mvc.perform(post("/v1/vsums/" + vsumId + "/view-types/default/selectors"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    val selector = objectMapper.readTree(body);
    val objects = selector.get("selectableObjects");
    val system = objects.get(0).get("eClass").asText().contains("System") ? 0 : 1;
    return new Selection(
        vsumId,
        UUID.fromString(selector.get("id").asText()),
        objects.get(system).get("_id").asText());
  }

  private static MockHttpServletRequestBuilder openViewRequest(
      Selection selection, String selectedObjectIds) {
    return post("/v1/views")
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            "{\"vsumId\":\""
                + selection.vsumId()
                + "\",\"selectorId\":\""
                + selection.selectorId()
                + "\",\"selectedObjectIds\":"
                + selectedObjectIds
                + "}");
  }

  private UUID openViewId(UUID vsumId) throws Exception {
    return UUID.fromString(objectMapper.readTree(openView(vsumId)).get("id").asText());
  }

  /** Waits until the task has finished, so that it does not run into the next test. */
  private void awaitTask(String taskId) {
    val state =
        await()
            .atMost(Duration.ofSeconds(30))
            .until(() -> taskState(taskId), finished -> !"RUNNING".equals(finished));
    assertThat(state).isEqualTo("COMPLETED");
  }

  private String taskState(String taskId) throws Exception {
    val body =
        mvc.perform(get("/v1/tasks/" + taskId))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body).get("state").asText();
  }

  /** The EMF serializer pretty-prints with the platform's line separator. */
  private static String lines(String body) {
    return body.replace("\r\n", "\n");
  }

  private static final String INITIAL =
      """
      [ {
        "uri" : "/example.model",
        "content" : {
          "eClass" : "http://vitruv.tools/methodologisttemplate/model#//System",
          "_id" : "/"
        }
      } ]
      """;

  /** {@link #INITIAL} as the EMF serializer writes it. */
  private static final String INITIAL_SERIALIZED =
      """
      [ {
        "uri" : "/example.model",
        "content" : {
          "eClass" : "http://vitruv.tools/methodologisttemplate/model#//System",
          "_id" : "/"
        }
      } ]""";

  private static final String ONE_COMPONENT_REQUEST =
      """
      [{"uri":"/example.model","content":{\
      "eClass":"http://vitruv.tools/methodologisttemplate/model#//System","_id":"/",\
      "components":[{"name":"First Component"}]}}]""";

  /** The change of {@link #ONE_COMPONENT_REQUEST}; {@code newValue} is the serialized name. */
  private static final String ONE_COMPONENT_CHANGE =
      """
      {
        "changeType" : "COMPOSITE",
        "vChanges" : [ {
          "changeType" : "TRANSACTIONAL",
          "eChanges" : [ {
            "eClass" : "http://vitruv.tools/metamodels/change/atomic/2.0#//eobject/CreateEObject",
            "_id" : null,
            "affectedElement" : "cache:/0",
            "affectedEObjectType" : {
              "eClass" : "http://www.eclipse.org/emf/2002/Ecore#//EClass",
              "$ref" : "http://vitruv.tools/methodologisttemplate/model#//Component"
            }
          }, {
            "eClass" : "http://vitruv.tools/metamodels/change/atomic/2.0#//feature/reference/\
      InsertEReference",
            "_id" : null,
            "affectedFeature" : {
              "eClass" : "http://www.eclipse.org/emf/2002/Ecore#//EReference",
              "$ref" : "http://vitruv.tools/methodologisttemplate/model#//System/components"
            },
            "affectedElement" : "/example.model#/0",
            "newValue" : "cache:/0"
          }, {
            "eClass" : "http://vitruv.tools/metamodels/change/atomic/2.0#//feature/attribute/\
      ReplaceSingleValuedEAttribute",
            "_id" : null,
            "affectedFeature" : {
              "eClass" : "http://www.eclipse.org/emf/2002/Ecore#//EAttribute",
              "$ref" : "http://vitruv.tools/methodologisttemplate/model#//Component/name"
            },
            "affectedElement" : "/example.model#/0/@components.0",
            "newValue" : "ACED000574000F466972737420436F6D706F6E656E74"
          } ],
          "uInteractions" : [ ]
        } ]
      }""";

  /** The resource set after {@link #ONE_COMPONENT_REQUEST}, as the EMF serializer writes it. */
  private static final String ONE_COMPONENT_SERIALIZED =
      """
      [ {
        "uri" : "/example.model",
        "content" : {
          "eClass" : "http://vitruv.tools/methodologisttemplate/model#//System",
          "_id" : "/",
          "components" : [ {
            "_id" : "//@components.0",
            "name" : "First Component"
          } ]
        }
      } ]""";

  private static final String FIRST_UPDATE_REQUEST =
      """
      [
         {
           "uri": "/example.model",
           "content": {
             "eClass": "http://vitruv.tools/methodologisttemplate/model#//System",
             "_id": "/",
             "components": [
               {
                 "name": "First Component"
               },
               {
                 "name": "Second Component"
               }
             ]
           }
         }
       ]
      """;

  private static final String FIRST_UPDATE_RESPONSE =
      """
      [
        {
          "uri": "/example.model",
          "content": {
            "eClass": "http://vitruv.tools/methodologisttemplate/model#//System",
            "_id": "/",
            "components": [
              {
                "_id": "//@components.0",
                "name": "First Component"
              },
              {
                "_id": "//@components.1",
                "name": "Second Component"
              }
            ]
          }
        }
      ]
      """;
}
