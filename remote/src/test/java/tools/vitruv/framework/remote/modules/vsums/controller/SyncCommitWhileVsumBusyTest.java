package tools.vitruv.framework.remote.modules.vsums.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.modules.vsums.async.AsyncTaskState;
import tools.vitruv.framework.remote.modules.vsums.async.PropagationOrdering;
import tools.vitruv.framework.remote.modules.vsums.async.PropagationTaskRegistry;
import tools.vitruv.framework.remote.modules.vsums.async.ServerInteractionResultProvider;
import tools.vitruv.framework.remote.modules.vsums.async.VsumBusyException;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.CreateVsumRequestBody;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.OpenViewRequestBody;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.PropagationTaskStatusResponse;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.VsumInfoResponseBody;

/**
 * A synchronous commit ({@code PUT /v1/views/{id}}) on a VSUM whose earlier update waits for an
 * answer or is parked answers 409 {@code VSUM_BUSY} within the configured wait instead of blocking
 * the request thread (spec 006 T094 a and b; joint spec 003 FR-020, decisions 55 and 60). The case
 * of an update that is still running is covered in {@code PropagationOrderingTest}. The wait is 1
 * s in the test profile ({@code application-test.yaml}).
 */
@IntegrationTest
class SyncCommitWhileVsumBusyTest {

  private static final String CONFIRMATION_MESSAGE = "Do you want to propagate this change?";

  @Autowired private MockMvc mvc;

  @Autowired private ObjectMapper objectMapper;

  @Autowired private PropagationTaskRegistry taskRegistry;

  @Autowired private PropagationOrdering propagationOrdering;

  @Autowired private ServerInteractionResultProvider interactionResultProvider;

  @Test
  void commitAnswersVsumBusyWhileAnEarlierUpdateWaitsForAnAnswer() throws Exception {
    val vsumId = createVsum();
    val viewId = openViewAndGetId(vsumId);
    val taskId = startWaitingUpdate(vsumId, viewId);
    try {
      assertCommitIsBusy(viewId, taskId);
    } finally {
      answer(taskId);
    }
  }

  @Test
  void commitAnswersVsumBusyWhileAnEarlierUpdateIsParked() throws Exception {
    val vsumId = createVsum();
    val viewId = openViewAndGetId(vsumId);
    val taskId = startWaitingUpdate(vsumId, viewId);
    try {
      mvc.perform(post("/v1/tasks/" + taskId + "/inconsistent")).andExpect(status().isOk());

      assertCommitIsBusy(viewId, taskId);
    } finally {
      answer(taskId);
    }
  }

  private void assertCommitIsBusy(UUID viewId, UUID blockingTaskId) throws Exception {
    long start = System.nanoTime();
    val body =
        mvc.perform(put("/v1/views/" + viewId).contentType(MediaType.APPLICATION_JSON).content("[]"))
            .andExpect(status().isConflict())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
    assertThat(body).startsWith(VsumBusyException.CODE).contains(blockingTaskId.toString());
  }

  /** Submits an update through the ordering that waits for a confirmation, as a reaction would. */
  private UUID startWaitingUpdate(UUID vsumId, UUID viewId) throws Exception {
    val taskId = UUID.randomUUID();
    taskRegistry.register(taskId, viewId);
    propagationOrdering.submit(vsumId, taskId, () -> runConfirmationWorker(taskId));
    pollUntilState(taskId, AsyncTaskState.WAITING_USER_INTERACTION);
    return taskId;
  }

  private void runConfirmationWorker(UUID taskId) {
    ServerInteractionResultProvider.setCurrentTaskId(taskId);
    try {
      interactionResultProvider.getConfirmationInteractionResult(
          null, "Apply change", CONFIRMATION_MESSAGE, "Yes", "No", "Cancel");
      taskRegistry.completeTask(taskId, "[]");
    } finally {
      ServerInteractionResultProvider.clearCurrentTaskId();
    }
  }

  /** Answers the pending question so the worker thread ends and the VSUM queue drains. */
  private void answer(UUID taskId) throws Exception {
    val waiting = pollUntilState(taskId, AsyncTaskState.WAITING_USER_INTERACTION);
    val response = new HashMap<>(waiting.interaction());
    response.put("confirmed", true);
    mvc.perform(
            post("/v1/tasks/" + taskId + "/interaction")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(response)))
        .andExpect(status().isNoContent());
    pollUntilState(taskId, AsyncTaskState.COMPLETED);
  }

  private PropagationTaskStatusResponse pollUntilState(UUID taskId, AsyncTaskState expectedState)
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
    val request =
        objectMapper.writeValueAsString(
            new CreateVsumRequestBody("SystemRootVsum", "Busy Test Vsum", "..."));
    val response =
        mvc.perform(post("/v1/vsums").contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readValue(response, VsumInfoResponseBody.class).id();
  }

  private UUID openViewAndGetId(UUID vsumId) throws Exception {
    val selectorBody =
        mvc.perform(post("/v1/vsums/" + vsumId + "/view-types/default/selectors"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    val selector = objectMapper.readTree(selectorBody);
    val selectorId = UUID.fromString(selector.get("id").asText());
    val object0EClass = selector.get("selectableObjects").get(0).get("eClass").asText();
    val selectedIndex = object0EClass.contains("System") ? 0 : 1;
    val selectedObjectId = selector.get("selectableObjects").get(selectedIndex).get("_id").asText();

    val openViewRequest =
        objectMapper.writeValueAsString(
            new OpenViewRequestBody(
                vsumId, selectorId, new UUID[] {UUID.fromString(selectedObjectId)}));
    val viewBody =
        mvc.perform(post("/v1/views").contentType(MediaType.APPLICATION_JSON).content(openViewRequest))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(objectMapper.readTree(viewBody).get("id").asText());
  }
}
