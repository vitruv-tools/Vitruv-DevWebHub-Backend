package tools.vitruv.framework.remote.platformcommons.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Pins the status codes and bodies of {@link GlobalExceptionHandler}, both when its methods are
 * called directly and when Spring MVC dispatches an exception of a controller to it.
 */
class GlobalExceptionHandlerTest {
  private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

  @RestController
  static class ThrowingController {
    @GetMapping("/conflict")
    String conflict() {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "VSUM is busy");
    }

    @GetMapping("/failure")
    String failure() {
      throw new IllegalStateException("no view type");
    }
  }

  private final MockMvc mockMvc =
      MockMvcBuilders.standaloneSetup(new ThrowingController())
          .setControllerAdvice(handler)
          .build();

  @Test
  void responseStatusExceptionKeepsItsStatusAndReason() {
    ResponseEntity<Object> response =
        handler.handleResponseStatusException(
            new ResponseStatusException(HttpStatus.CONFLICT, "VSUM is busy"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(response.getBody()).isEqualTo("VSUM is busy");
  }

  @Test
  void responseStatusExceptionWithoutReasonHasNoBody() {
    ResponseEntity<Object> response =
        handler.handleResponseStatusException(new ResponseStatusException(HttpStatus.NOT_FOUND));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(response.getBody()).isNull();
  }

  @Test
  void otherExceptionsAreBadRequestsWithTheirMessage() {
    ResponseEntity<Object> response =
        handler.handleGenericException(new IllegalStateException("no view type"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody()).isEqualTo("no view type");
  }

  @Test
  void otherExceptionsWithoutMessageHaveNoBody() {
    ResponseEntity<Object> response = handler.handleGenericException(new RuntimeException());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody()).isNull();
  }

  @Test
  void dispatchedResponseStatusExceptionKeepsItsStatusAndReason() throws Exception {
    mockMvc
        .perform(get("/conflict"))
        .andExpect(status().isConflict())
        .andExpect(content().string("VSUM is busy"));
  }

  @Test
  void dispatchedOtherExceptionIsBadRequestWithItsMessage() throws Exception {
    // Independent review of PR #52: no test sent an exception through Spring MVC to this path.
    mockMvc
        .perform(get("/failure"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("no view type"));
  }
}
