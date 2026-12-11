package tools.vitruv.framework.remote.modules.vsums.async;

import java.util.UUID;
import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Thrown when a synchronous commit could not run because an earlier update of the same VSUM did
 * not finish in time (running, waiting for an answer or parked). Answered with HTTP 409; the
 * reason starts with the code {@code VSUM_BUSY} and names the blocking update (joint spec 003
 * FR-020, decisions 55 and 60).
 */
@Getter
public class VsumBusyException extends ResponseStatusException {

  /** The error code at the start of the reason. */
  public static final String CODE = "VSUM_BUSY";

  private final UUID vsumId;
  private final UUID blockingTaskId;

  /**
   * Creates the exception.
   *
   * @param vsumId the VSUM that is busy
   * @param blockingTaskId the first earlier update of the VSUM that has not finished
   */
  public VsumBusyException(UUID vsumId, UUID blockingTaskId) {
    super(
        HttpStatus.CONFLICT,
        CODE
            + ": VSUM "
            + vsumId
            + " is busy with update "
            + blockingTaskId
            + "; the commit was withdrawn. Retry when that update has finished, or resolve it"
            + " in the Hub if it is parked.");
    this.vsumId = vsumId;
    this.blockingTaskId = blockingTaskId;
  }
}
