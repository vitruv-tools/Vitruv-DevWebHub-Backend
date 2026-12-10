package tools.vitruv.framework.remote.architecture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.vitruv.framework.remote.coreapi.queries.ModelElement;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraph;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraphQueries;
import tools.vitruv.framework.remote.helper.IntegrationTest;

/**
 * Any feature can read the model graph of a VSUM through core-api alone (spec 006 FR-016, User
 * Story 5): this test uses no type of the core besides the query contract.
 */
@IntegrationTest
class ModelGraphThroughCoreApiTest {

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private ModelGraphQueries modelGraphQueries;

  @Test
  void aFeatureObtainsTheModelGraphOfAVsumOfTheTestProviders() throws Exception {
    UUID vsumId = createSystemRootVsum();

    assertThat(modelGraphQueries.viewTypeNames(vsumId)).containsExactly("default");
    ModelGraph graph = modelGraphQueries.graph(vsumId, "default", 250);

    assertThat(graph.truncated()).isFalse();
    assertThat(graph.elements())
        .extracting(ModelElement::className)
        .containsExactlyInAnyOrder("System", "Root");
    assertThat(graph.elements())
        .extracting(ModelElement::metamodelName)
        .containsExactlyInAnyOrder("model", "model2");
    assertThat(graph.correspondences()).hasSize(1);
  }

  private UUID createSystemRootVsum() throws Exception {
    String body =
        mvc.perform(
                post("/v1/vsums")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"metamodelName":"SystemRootVsum","name":"Model graph","description":"..."}
                        """))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(objectMapper.readTree(body).get("id").asText());
  }
}
