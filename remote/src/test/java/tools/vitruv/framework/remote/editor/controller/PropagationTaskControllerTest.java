package tools.vitruv.framework.remote.editor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.val;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import tools.vitruv.change.interaction.ConfirmationUserInteraction;
import tools.vitruv.change.interaction.InteractionFactory;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.helper.OpenApiResponseSchema;
import tools.vitruv.framework.remote.vsumcore.async.AsyncTaskStatus;
import tools.vitruv.framework.remote.vsumcore.async.PropagationTaskRegistry;

/**
 * Task endpoints of the Editor. Each response body is compared as a string, so that the task use
 * cases can move behind core-api commands (spec 006 PR 7.1, T108) without changing the JSON. The
 * tests set the task's state in the registry instead of running a propagation.
 */
@IntegrationTest
class PropagationTaskControllerTest {
  /** The global exception handler sends the exception's reason or message as text. */
  private static final String ERROR_CONTENT_TYPE = "text/plain;charset=UTF-8";

  private static final String INTERACTION_PATH = "/api/v1/tasks/{taskId}/interaction";

  private static final String INTERACTION_ECLASS =
      "http://vitruv.tools/metamodels/change/interaction/1.0#//";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private PropagationTaskRegistry taskRegistry;

  private final List<UUID> registeredTasks = new ArrayList<>();

  /** Waiting tasks count as active propagations, which other tests must not see. */
  @AfterEach
  void removeTasks() {
    registeredTasks.forEach(taskRegistry::removeTask);
  }

  @Test
  void statusOfARunningTaskHasNullFields() throws Exception {
    val task = register(openViewId());

    assertThat(statusBody(task)).isEqualTo(expected(task, "RUNNING", null, null, null));
  }

  @Test
  void statusOfACompletedTaskHasItsResult() throws Exception {
    val task = register(openViewId());
    task.complete("[{\"uri\":\"/result\"}]");

    assertThat(statusBody(task))
        .isEqualTo(expected(task, "COMPLETED", null, null, "\"[{\\\"uri\\\":\\\"/result\\\"}]\""));
  }

  @Test
  void statusOfAFailedTaskHasItsError() throws Exception {
    val task = register(openViewId());
    task.fail("Propagation failed");

    assertThat(statusBody(task))
        .isEqualTo(expected(task, "FAILED", "\"Propagation failed\"", null, null));
  }

  @Test
  void statusOfAWaitingTaskHasTheInteractionWithChoicesAndValidationError() throws Exception {
    val task = register(openViewId());
    val interaction =
        InteractionFactory.eINSTANCE.createMultipleChoiceSingleSelectionUserInteraction();
    interaction.setMessage("Pick one");
    interaction.getChoices().addAll(List.of("a", "b"));
    task.setWaitingForInteraction(interaction);
    task.setValidationError("Invalid input. Please try again.");

    assertThat(statusBody(task))
        .isEqualTo(
            expected(
                task,
                "WAITING_USER_INTERACTION",
                null,
                "{\"eClass\":\""
                    + INTERACTION_ECLASS
                    + "MultipleChoiceSingleSelectionUserInteraction\",\"message\":\"Pick one\","
                    + "\"choices\":[\"a\",\"b\"],"
                    + "\"validationError\":\"Invalid input. Please try again.\"}",
                null));
  }

  @Test
  void statusOfAnInconsistentTaskHasTheInteractionWithoutValidationError() throws Exception {
    val task = register(openViewId());
    task.setWaitingForInteraction(confirmation());
    task.setValidationError("ignored");
    task.markInconsistent();

    assertThat(statusBody(task))
        .isEqualTo(
            expected(
                task,
                "INCONSISTENT",
                null,
                "{\"eClass\":\""
                    + INTERACTION_ECLASS
                    + "ConfirmationUserInteraction\",\"message\":\"Proceed?\"}",
                null));
  }

  @Test
  void statusOfATaskWithoutOpenViewHasNoInteractionAndNoResult() throws Exception {
    val task = register(UUID.randomUUID());
    task.setWaitingForInteraction(confirmation());

    assertThat(statusBody(task))
        .isEqualTo(expected(task, "WAITING_USER_INTERACTION", null, null, null));
  }

  @Test
  void statusOfAnUnknownTaskIsNotFound() throws Exception {
    val taskId = UUID.randomUUID();

    mvc.perform(get("/v1/tasks/" + taskId))
        .andExpect(status().isNotFound())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("Task with ID '" + taskId + "' not found"));
  }

  @Test
  void answerToAWaitingTaskHasAnEmptyBodyAndReachesTheTask() throws Exception {
    val task = register(openViewId());
    task.setWaitingForInteraction(confirmation());

    mvc.perform(interaction(task.getTaskId(), confirmationAnswer()))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    assertThat(task.getInteractionResponse()).isNotNull();
    assertThat(
            OpenApiResponseSchema.requestViolations(
                "post", INTERACTION_PATH, confirmationAnswer()))
        .isEmpty();
  }

  /** What a client sends if it encodes the answer, already JSON text, as a JSON string. */
  @Test
  void answerEncodedAsAJsonStringIsABadRequest() throws Exception {
    val task = register(openViewId());
    task.setWaitingForInteraction(confirmation());
    val encoded = objectMapper.writeValueAsString(confirmationAnswer());

    mvc.perform(interaction(task.getTaskId(), encoded))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE));

    assertThat(task.getInteractionResponse()).isNull();
    assertThat(OpenApiResponseSchema.requestViolations("post", INTERACTION_PATH, encoded))
        .isNotEmpty();
  }

  @Test
  void answerToAnUnknownTaskIsNotFound() throws Exception {
    val taskId = UUID.randomUUID();

    mvc.perform(interaction(taskId, confirmationAnswer()))
        .andExpect(status().isNotFound())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("Task with ID '" + taskId + "' not found"));
  }

  @Test
  void answerToARunningTaskIsAConflict() throws Exception {
    val task = register(openViewId());

    mvc.perform(interaction(task.getTaskId(), confirmationAnswer()))
        .andExpect(status().isConflict())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(
            content()
                .string(
                    "Task with ID '" + task.getTaskId() + "' is not waiting for user interaction"));
  }

  @Test
  void answerToATaskWithoutOpenViewIsNotFound() throws Exception {
    val task = register(UUID.randomUUID());
    task.setWaitingForInteraction(confirmation());

    mvc.perform(interaction(task.getTaskId(), confirmationAnswer()))
        .andExpect(status().isNotFound())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("View not found for task: " + task.getTaskId()));
  }

  @Test
  void answerWithInvalidJsonIsABadRequest() throws Exception {
    val task = register(openViewId());
    task.setWaitingForInteraction(confirmation());

    val body =
        mvc.perform(interaction(task.getTaskId(), "{"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(ERROR_CONTENT_TYPE))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body).startsWith("Invalid interaction JSON: ");
    assertThat(task.getInteractionResponse()).isNull();
  }

  @Test
  void parkOfAnUnknownTaskIsNotFound() throws Exception {
    val taskId = UUID.randomUUID();

    mvc.perform(post("/v1/tasks/" + taskId + "/inconsistent"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("Task with ID '" + taskId + "' not found"));
  }

  @Test
  void parkOfARunningTaskIsAConflict() throws Exception {
    val task = register(openViewId());

    mvc.perform(post("/v1/tasks/" + task.getTaskId() + "/inconsistent"))
        .andExpect(status().isConflict())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(
            content()
                .string(
                    "Task with ID '" + task.getTaskId() + "' is not waiting for user interaction"));
  }

  @Test
  void parkOfATaskWithoutOpenViewIsNotFound() throws Exception {
    val task = register(UUID.randomUUID());
    task.setWaitingForInteraction(confirmation());

    mvc.perform(post("/v1/tasks/" + task.getTaskId() + "/inconsistent"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("View not found for task: " + task.getTaskId()));
  }

  private AsyncTaskStatus register(UUID viewId) {
    val taskId = UUID.randomUUID();
    registeredTasks.add(taskId);
    return taskRegistry.register(taskId, viewId);
  }

  /** The status body, after checking it against the OpenAPI file. */
  private String statusBody(AsyncTaskStatus task) throws Exception {
    val body =
        mvc.perform(get("/v1/tasks/" + task.getTaskId()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(OpenApiResponseSchema.violations("get", "/api/v1/tasks/{taskId}", "200", body))
        .isEmpty();
    return body;
  }

  /** The status body with the task's ids and times; the other arguments are JSON or null. */
  private String expected(
      AsyncTaskStatus task, String state, String error, String interaction, String result)
      throws Exception {
    return "{\"taskId\":\""
        + task.getTaskId()
        + "\",\"viewId\":\""
        + task.getViewId()
        + "\",\"state\":\""
        + state
        + "\",\"createdAt\":"
        + objectMapper.writeValueAsString(task.getCreatedAt())
        + ",\"completedAt\":"
        + objectMapper.writeValueAsString(task.getCompletedAt())
        + ",\"error\":"
        + error
        + ",\"interaction\":"
        + interaction
        + ",\"result\":"
        + result
        + "}";
  }

  private static RequestBuilder interaction(UUID taskId, String json) {
    return post("/v1/tasks/" + taskId + "/interaction")
        .contentType(MediaType.APPLICATION_JSON)
        .content(json);
  }

  private static ConfirmationUserInteraction confirmation() {
    val interaction = InteractionFactory.eINSTANCE.createConfirmationUserInteraction();
    interaction.setMessage("Proceed?");
    return interaction;
  }

  private static String confirmationAnswer() {
    return "{\"eClass\":\""
        + INTERACTION_ECLASS
        + "ConfirmationUserInteraction\",\"message\":\"Proceed?\",\"confirmed\":true}";
  }

  private UUID openViewId() throws Exception {
    val vsum =
        mvc.perform(
                post("/v1/vsums")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"metamodelName\":\"SystemRootVsum\",\"name\":\"Task Test\","
                            + "\"description\":\"...\"}"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    val vsumId = objectMapper.readTree(vsum).get("id").asText();
    val selectorBody =
        mvc.perform(post("/v1/vsums/" + vsumId + "/view-types/default/selectors"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    val selector = objectMapper.readTree(selectorBody);
    val objects = selector.get("selectableObjects");
    val system = objects.get(0).get("eClass").asText().contains("System") ? 0 : 1;
    val view =
        mvc.perform(
                post("/v1/views")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"vsumId\":\""
                            + vsumId
                            + "\",\"selectorId\":\""
                            + selector.get("id").asText()
                            + "\",\"selectedObjectIds\":[\""
                            + objects.get(system).get("_id").asText()
                            + "\"]}"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(objectMapper.readTree(view).get("id").asText());
  }
}
