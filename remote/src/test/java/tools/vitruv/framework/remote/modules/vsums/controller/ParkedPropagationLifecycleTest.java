package tools.vitruv.framework.remote.modules.vsums.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.modules.vsums.async.AsyncTaskState;
import tools.vitruv.framework.remote.modules.vsums.model.entities.ViewUpdateRepo;

/**
 * A real propagation parks on a question and is answered later: parking stores the model snapshot
 * of the item and one view snapshot, and the completed propagation resolves the item by itself.
 */
@IntegrationTest
class ParkedPropagationLifecycleTest {

  private static final String STORED_SNAPSHOT_NOTE =
      "Showing model captured when this inconsistency was parked";

  @Autowired private MockMvc mvc;

  @Autowired private ObjectMapper objectMapper;

  @Autowired private ViewUpdateRepo viewUpdateRepo;

  private SystemRootInteractionPropagationTestSupport support;

  @BeforeEach
  void setUp() {
    support = new SystemRootInteractionPropagationTestSupport(mvc, objectMapper);
  }

  @Test
  void answeringAParkedPropagationResolvesItsItem() throws Exception {
    val vsumId = support.createVsum("Parked Lifecycle Test");
    val openedView = support.openViewWithRoot(vsumId);
    val entityInsertBody =
        """
        [
          {
            "uri": "%s",
            "content": {
              "eClass": "http://vitruv.tools/methodologisttemplate/model2#//Root",
              "_id": "/",
              "entities": [
                { "name": "parkedEntity" }
              ]
            }
          }
        ]
        """
            .formatted(openedView.rootUri());

    val taskId = support.startAsyncUpdate(openedView.viewId(), entityInsertBody);
    val waiting = support.waitForInteraction(taskId);
    val viewUpdatesBeforePark = viewUpdateRepo.findByVsumInfoIdOrderByTimestampDesc(vsumId).size();

    val parkBody =
        mvc.perform(post("/v1/tasks/" + taskId + "/inconsistent"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("OPEN"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    val itemId = objectMapper.readTree(parkBody).get("id").asText();

    // Parking saves one view snapshot, because the item stored its model snapshot.
    assertThat(viewUpdateRepo.findByVsumInfoIdOrderByTimestampDesc(vsumId))
        .hasSize(viewUpdatesBeforePark + 1);

    val completed =
        support.submitInteractionAndWaitForCompletion(
            taskId, waiting.interaction(), Map.of("selectedIndex", 1));
    assertThat(completed.state()).isEqualTo(AsyncTaskState.COMPLETED);

    pollUntilItemState(itemId, "RESOLVED");

    // Once RESOLVED, the Hub shows the model stored at park time.
    mvc.perform(get("/v1/inconsistencies/" + itemId + "/model"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.note").value(startsWith(STORED_SNAPSHOT_NOTE)))
        .andExpect(jsonPath("$.viewTypeName").value("default"))
        .andExpect(jsonPath("$.encodedResourceSet").value(containsString("parkedEntity")));
  }

  private void pollUntilItemState(String itemId, String expectedState) throws Exception {
    String state = null;
    for (int attempt = 0; attempt < 50; attempt++) {
      val body =
          mvc.perform(get("/v1/inconsistencies/" + itemId))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();
      state = objectMapper.readTree(body).get("state").asText();
      if (expectedState.equals(state)) {
        return;
      }
      TimeUnit.MILLISECONDS.sleep(100);
    }
    throw new AssertionError(
        "Item " + itemId + " did not reach state " + expectedState + " (last: " + state + ")");
  }
}
