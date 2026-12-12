package tools.vitruv.framework.remote.modules.vsums.async;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Thrown when the capacity for admitted updates ({@code app.propagation.queue-capacity}, running
 * and waiting together, across all VSUMs) is used up. Answered with HTTP 503; the reason starts
 * with the code {@code PROPAGATION_QUEUE_FULL}.
 */
@Getter
public class PropagationQueueFullException extends ResponseStatusException {

  /** The error code at the start of the reason. */
  public static final String CODE = "PROPAGATION_QUEUE_FULL";

  private final int capacity;

  /**
   * Creates the exception.
   *
   * @param capacity the configured capacity that is used up
   */
  public PropagationQueueFullException(int capacity) {
    super(
        HttpStatus.SERVICE_UNAVAILABLE,
        CODE
            + ": "
            + capacity
            + " updates are already running or waiting; retry later"
            + " (app.propagation.queue-capacity).");
    this.capacity = capacity;
  }
}
