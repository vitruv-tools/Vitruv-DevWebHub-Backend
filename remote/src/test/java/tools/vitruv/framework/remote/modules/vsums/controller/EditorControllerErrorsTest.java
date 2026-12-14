package tools.vitruv.framework.remote.modules.vsums.controller;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.vitruv.framework.remote.helper.IntegrationTest;

/**
 * Pins the error responses that the Editor's controllers produce while binding a request, before
 * the Editor moves (spec 006 T110). {@code GlobalExceptionHandler} answers each with 400 and the
 * exception's message.
 */
@IntegrationTest
class EditorControllerErrorsTest {

  private static final String ERROR_CONTENT_TYPE = "text/plain;charset=UTF-8";

  /** A well-formed id that no VSUM, view or task has, so that only the body is wrong. */
  private static final String ANY_ID = "00000000-0000-0000-0000-000000000001";

  @Autowired private MockMvc mvc;

  @ParameterizedTest
  @CsvSource({
    "GET,    /v1/tasks/x,                               taskId",
    "POST,   /v1/tasks/x/interaction,                   taskId",
    "POST,   /v1/tasks/x/inconsistent,                  taskId",
    "PUT,    /v1/views/x,                               viewId",
    "POST,   /v1/views/x/apply-update,                  viewId",
    "POST,   /v1/views/x/apply-update/async,            viewId",
    "DELETE, /v1/views/x,                               viewId",
    "PUT,    /v1/vsums/x,                               vsumId",
    "DELETE, /v1/vsums/x,                               vsumId",
    "GET,    /v1/vsums/x/view-types,                    vsumId",
    "POST,   /v1/vsums/x/view-types/default/selectors,  vsumId"
  })
  void aMalformedIdIsABadRequest(String method, String path, String parameter) throws Exception {
    mvc.perform(
            request(HttpMethod.valueOf(method), path)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(
            content()
                .string(
                    "Method parameter '"
                        + parameter
                        + "': Failed to convert value of type 'java.lang.String' to required type"
                        + " 'java.util.UUID'; Invalid UUID string: x"));
  }

  @ParameterizedTest
  @CsvSource({"POST, /v1/vsums", "PUT, /v1/vsums/" + ANY_ID, "POST, /v1/views"})
  void malformedJsonIsABadRequest(String method, String path) throws Exception {
    mvc.perform(
            request(HttpMethod.valueOf(method), path)
                .contentType(MediaType.APPLICATION_JSON)
                .content("not json"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string(startsWith("JSON parse error: Unrecognized token 'not'")));
  }

  @ParameterizedTest
  @CsvSource({
    "POST, /v1/vsums",
    "PUT,  /v1/vsums/" + ANY_ID,
    "POST, /v1/views",
    "PUT,  /v1/views/" + ANY_ID,
    "POST, /v1/tasks/" + ANY_ID + "/interaction"
  })
  void aMissingBodyIsABadRequest(String method, String path) throws Exception {
    mvc.perform(request(HttpMethod.valueOf(method), path).contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string(startsWith("Required request body is missing: ")));
  }

  @Test
  void aCommitThatIsNotJsonIsABadRequest() throws Exception {
    mvc.perform(put("/v1/views/" + ANY_ID).contentType(MediaType.TEXT_PLAIN).content("[]"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("Content-Type 'text/plain' is not supported"));
  }

  @Test
  void aVsumThatIsNotJsonIsABadRequest() throws Exception {
    mvc.perform(post("/v1/vsums").contentType(MediaType.TEXT_PLAIN).content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(ERROR_CONTENT_TYPE))
        .andExpect(content().string("Content-Type 'text/plain;charset=UTF-8' is not supported"));
  }
}
