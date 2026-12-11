package tools.vitruv.framework.remote.modules.vsums.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistency;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyState;

/** Pins the error responses of the Hub's endpoints before the Hub moves (spec 006 T107). */
@IntegrationTest
class InconsistencyControllerErrorsTest {

  private static final String BASE = "/v1/inconsistencies/";

  @Autowired private MockMvc mvc;

  @Autowired private OpenInconsistencyRepo openInconsistencyRepo;

  @ParameterizedTest
  @ValueSource(strings = {"", "/context", "/model", "/comments", "/view-updates"})
  void readingAnUnknownItemIsNotFound(String path) throws Exception {
    UUID id = UUID.randomUUID();
    mvc.perform(get(BASE + id + path))
        .andExpect(status().isNotFound())
        .andExpect(content().string("Inconsistency not found: " + id));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "/comments   | {\"author\":\"ada\",\"body\":\"hi\"}",
        "/resolution | {\"resolvedBy\":\"ada\",\"choice\":\"keep\"}"
      })
  void writingToAnUnknownItemIsNotFound(String path, String body) throws Exception {
    UUID id = UUID.randomUUID();
    mvc.perform(json(post(BASE + id + path), body))
        .andExpect(status().isNotFound())
        .andExpect(content().string("Inconsistency not found: " + id));
  }

  @Test
  void anUnknownStateFilterIsABadRequest() throws Exception {
    mvc.perform(get("/v1/inconsistencies").param("state", "PARKED"))
        .andExpect(status().isBadRequest())
        .andExpect(
            content().string("Unknown state 'PARKED'; use OPEN, RESOLVED, FAILED, or ALL"));
  }

  @Test
  void aBlankCommentIsABadRequest() throws Exception {
    OpenInconsistency item = saveItem();
    String url = BASE + item.getId() + "/comments";
    mvc.perform(json(post(url), "{\"author\":\"ada\",\"body\":\" \"}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("Comment body is required"));
  }

  @Test
  void aResolutionNeedsResolverAndChoice() throws Exception {
    OpenInconsistency item = saveItem();
    String url = BASE + item.getId() + "/resolution";
    mvc.perform(json(post(url), "{\"choice\":\"keep\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("resolvedBy is required"));
    mvc.perform(json(post(url), "{\"resolvedBy\":\"ada\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("choice is required"));
  }

  private static MockHttpServletRequestBuilder json(
      MockHttpServletRequestBuilder request, String body) {
    return request.contentType(MediaType.APPLICATION_JSON).content(body);
  }

  private OpenInconsistency saveItem() {
    OpenInconsistency entity = new OpenInconsistency();
    entity.setVsumId(UUID.randomUUID());
    entity.setTaskId(UUID.randomUUID());
    entity.setVsumName("Test VSUM");
    entity.setTitle("Title");
    entity.setMessage("Title");
    entity.setState(OpenInconsistencyState.RESOLVED);
    entity.setCreatedAt(Instant.now());
    return openInconsistencyRepo.save(entity);
  }
}
