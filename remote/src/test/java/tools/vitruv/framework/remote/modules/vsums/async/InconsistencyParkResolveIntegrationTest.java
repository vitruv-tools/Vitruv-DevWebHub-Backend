package tools.vitruv.framework.remote.modules.vsums.async;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.vitruv.framework.remote.coreapi.commands.TaskState;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.modules.vsums.usecases.InconsistencyUseCases;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.CreateVsumRequestBody;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.OpenViewRequestBody;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.PropagationTaskStatusResponse;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.VsumInfoResponseBody;
import tools.vitruv.framework.remote.vsumcore.async.PropagationInconsistentException;
import tools.vitruv.framework.remote.vsumcore.async.PropagationTaskRegistry;
import tools.vitruv.framework.remote.vsumcore.async.ServerInteractionResultProvider;

/** Park, list, resolve, and block async updates while an inconsistency is open. */
@IntegrationTest
class InconsistencyParkResolveIntegrationTest {

  private static final String CONFIRMATION_MESSAGE = "Hub park resolve test?";
  private static final String CONFIRMED_RESULT = "[{\"uri\":\"/park-resolve-test\"}]";

  /** Today's body of {@code POST /v1/tasks/{taskId}/inconsistent}, ids and time as placeholders. */
  private static final String PARK_RESPONSE =
      """
      {"id":"<item>","vsumId":"<vsum>","taskId":"<task>","viewId":"<view>",\
      "vsumName":"Park Hub Test Vsum","metamodelName":"SystemRootVsum",\
      "title":"Hub park resolve test?","message":"Hub park resolve test?",\
      "interaction":{"eClass":\
      "http://vitruv.tools/metamodels/change/interaction/1.0#//ConfirmationUserInteraction",\
      "message":"Hub park resolve test?"},"state":"OPEN","createdAt":"<createdAt>",\
      "resolvedAt":null,"resolvedBy":null,"resolutionChoice":null,"resolutionComment":null,\
      "involvedMetamodels":["model","model2"]}""";

  @Autowired MockMvc mvc;

  @Autowired ObjectMapper objectMapper;

  @Autowired PropagationTaskRegistry taskRegistry;

  @Autowired ServerInteractionResultProvider interactionResultProvider;

  @Autowired InconsistencyUseCases inconsistencyUseCases;

  @Test
  void parkResolveAndCommentRoundTrip() throws Exception {
    val vsumId = createVsum();
    val viewId = openViewAndGetId(vsumId);
    val taskId = UUID.randomUUID();
    taskRegistry.register(taskId, viewId);

    val worker = new Thread(() -> runConfirmationWorker(taskId));
    worker.start();

    pollUntilState(taskId, TaskState.WAITING_USER_INTERACTION);

    val parkBody =
        mvc.perform(post("/v1/tasks/" + taskId + "/inconsistent"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("OPEN"))
            .andExpect(jsonPath("$.taskId").value(taskId.toString()))
            .andReturn()
            .getResponse()
            .getContentAsString();

    val inconsistencyId = objectMapper.readTree(parkBody).get("id").asText();
    assertParkResponse(parkBody, inconsistencyId, vsumId, taskId, viewId);

    mvc.perform(get("/v1/inconsistencies/" + inconsistencyId + "/model"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.encodedResourceSet").isNotEmpty());

    mvc.perform(get("/v1/inconsistencies"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id").value(inconsistencyId));

    mvc.perform(
            post("/v1/inconsistencies/" + inconsistencyId + "/comments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"author":"demo","body":"Resolve from Hub"}
                    """))
        .andExpect(status().isCreated());

    mvc.perform(get("/v1/inconsistencies/" + inconsistencyId + "/comments"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].body").value("Resolve from Hub"));

    val waitingStatus = pollUntilState(taskId, TaskState.WAITING_USER_INTERACTION);
    val responsePayload = new HashMap<>(waitingStatus.interaction());
    responsePayload.put("confirmed", true);
    val responseJson = objectMapper.writeValueAsString(responsePayload);

    mvc.perform(
            post("/v1/tasks/" + taskId + "/interaction")
                .contentType(MediaType.APPLICATION_JSON)
                .content(responseJson))
        .andExpect(status().isNoContent());

    worker.join(10_000);
    assertThat(worker.isAlive()).isFalse();

    pollUntilState(taskId, TaskState.COMPLETED);
    inconsistencyUseCases.markResolvedByTaskId(taskId);

    mvc.perform(get("/v1/inconsistencies"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(0)));

    mvc.perform(get("/v1/inconsistencies").param("state", "RESOLVED"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id").value(inconsistencyId))
        .andExpect(jsonPath("$[0].state").value("RESOLVED"));
  }

  @Test
  void secondOpenInconsistencyForSameVsumIsRejected() throws Exception {
    val viewId = openViewAndGetId(createVsum());
    val taskId1 = UUID.randomUUID();
    val taskId2 = UUID.randomUUID();
    taskRegistry.register(taskId1, viewId);
    taskRegistry.register(taskId2, viewId);

    val worker1 = new Thread(() -> runConfirmationWorker(taskId1));
    worker1.start();
    pollUntilState(taskId1, TaskState.WAITING_USER_INTERACTION);

    mvc.perform(post("/v1/tasks/" + taskId1 + "/inconsistent")).andExpect(status().isOk());

    val worker2 = new Thread(() -> runConfirmationWorker(taskId2));
    worker2.start();
    pollUntilState(taskId2, TaskState.WAITING_USER_INTERACTION);

    mvc.perform(post("/v1/tasks/" + taskId2 + "/inconsistent"))
        .andExpect(status().isConflict())
        .andExpect(content().contentType("text/plain;charset=UTF-8"))
        .andExpect(
            content().string("VSUM already has an open inconsistency (task " + taskId1 + ")"));

    taskRegistry.markInconsistent(taskId1);
    taskRegistry.markInconsistent(taskId2);
    worker1.join(2_000);
    worker2.join(2_000);
  }

  @Test
  void asyncUpdateBlockedWhileOpenInconsistencyExists() throws Exception {
    val viewId = openViewAndGetId(createVsum());
    val taskId = UUID.randomUUID();
    taskRegistry.register(taskId, viewId);

    val worker = new Thread(() -> runConfirmationWorker(taskId));
    worker.start();
    pollUntilState(taskId, TaskState.WAITING_USER_INTERACTION);

    mvc.perform(post("/v1/tasks/" + taskId + "/inconsistent")).andExpect(status().isOk());

    mvc.perform(
            post("/v1/views/" + viewId + "/apply-update/async")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isConflict())
        .andExpect(content().contentType("text/plain;charset=UTF-8"))
        .andExpect(
            content()
                .string(
                    "VSUM has an open inconsistency; resolve it in the hub before applying new"
                        + " updates"));

    taskRegistry.markInconsistent(taskId);
    worker.join(2_000);
  }

  @Test
  void openViewBlockedWhileOpenInconsistencyExists() throws Exception {
    val vsumId = createVsum();
    val viewId = openViewAndGetId(vsumId);
    val taskId = UUID.randomUUID();
    taskRegistry.register(taskId, viewId);

    val worker = new Thread(() -> runConfirmationWorker(taskId));
    worker.start();
    pollUntilState(taskId, TaskState.WAITING_USER_INTERACTION);

    mvc.perform(post("/v1/tasks/" + taskId + "/inconsistent")).andExpect(status().isOk());

    mvc.perform(openViewRequest(vsumId))
        .andExpect(status().isConflict())
        .andExpect(content().string(startsWith("VSUM has an open inconsistency")));

    taskRegistry.markInconsistent(taskId);
    worker.join(2_000);
  }

  @Test
  void deletingVsumMarksOpenInconsistencyFailed() throws Exception {
    val vsumId = createVsum();
    val viewId = openViewAndGetId(vsumId);
    val taskId = UUID.randomUUID();
    taskRegistry.register(taskId, viewId);

    val worker = new Thread(() -> runConfirmationWorker(taskId));
    worker.start();
    pollUntilState(taskId, TaskState.WAITING_USER_INTERACTION);

    val parkBody =
        mvc.perform(post("/v1/tasks/" + taskId + "/inconsistent"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    val inconsistencyId = objectMapper.readTree(parkBody).get("id").asText();

    mvc.perform(delete("/v1/vsums/" + vsumId)).andExpect(status().isOk());

    mvc.perform(get("/v1/inconsistencies/" + inconsistencyId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("FAILED"))
        .andExpect(jsonPath("$.message").value("VSUM deleted while inconsistency was still open"))
        .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

    taskRegistry.markInconsistent(taskId);
    worker.join(2_000);
  }

  /**
   * Compares the whole body of {@code POST /v1/tasks/{taskId}/inconsistent} with today's response;
   * the ids become placeholders and the creation time must be an instant.
   */
  private void assertParkResponse(
      String body, String inconsistencyId, UUID vsumId, UUID taskId, UUID viewId)
      throws Exception {
    val createdAt = objectMapper.readTree(body).get("createdAt").asText();
    assertThat(Instant.parse(createdAt)).isBeforeOrEqualTo(Instant.now());
    val normalized =
        body.replace(inconsistencyId, "<item>")
            .replace(vsumId.toString(), "<vsum>")
            .replace(taskId.toString(), "<task>")
            .replace(viewId.toString(), "<view>")
            .replace(createdAt, "<createdAt>");
    assertThat(normalized).isEqualTo(PARK_RESPONSE);
  }

  private void runConfirmationWorker(UUID taskId) {
    ServerInteractionResultProvider.setCurrentTaskId(taskId);
    try {
      boolean confirmed =
          interactionResultProvider.getConfirmationInteractionResult(
              null, "Apply change", CONFIRMATION_MESSAGE, "Yes", "No", "Cancel");
      taskRegistry.completeTask(taskId, confirmed ? CONFIRMED_RESULT : "[]");
    } catch (PropagationInconsistentException e) {
      taskRegistry.markInconsistent(taskId);
    } finally {
      ServerInteractionResultProvider.clearCurrentTaskId();
    }
  }

  private PropagationTaskStatusResponse pollUntilState(UUID taskId, TaskState expectedState)
      throws Exception {
    PropagationTaskStatusResponse status = null;
    for (int attempt = 0; attempt < 50; attempt++) {
      val statusBody =
          mvc.perform(get("/v1/tasks/" + taskId))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();

      status = objectMapper.readValue(statusBody, PropagationTaskStatusResponse.class);
      if (status.state() == expectedState) {
        return status;
      }
      TimeUnit.MILLISECONDS.sleep(100);
    }

    throw new AssertionError(
        "Task "
            + taskId
            + " did not reach state "
            + expectedState
            + " (last: "
            + (status != null ? status.state() : "unknown")
            + ")");
  }

  private UUID createVsum() throws Exception {
    val createVsumRequestBody =
        objectMapper.writeValueAsString(
            new CreateVsumRequestBody("SystemRootVsum", "Park Hub Test Vsum", "..."));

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

  private UUID openViewAndGetId(UUID vsumId) throws Exception {
    val openViewResponseBody =
        mvc.perform(openViewRequest(vsumId))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    val view = objectMapper.readTree(openViewResponseBody);
    return UUID.fromString(view.get("id").asText());
  }

  private MockHttpServletRequestBuilder openViewRequest(UUID vsumId) throws Exception {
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

    val openViewRequestBody =
        objectMapper.writeValueAsString(
            new OpenViewRequestBody(
                vsumId, selectorId, new UUID[] {UUID.fromString(selectedObjectId)}));

    return post("/v1/views").contentType(MediaType.APPLICATION_JSON).content(openViewRequestBody);
  }
}
