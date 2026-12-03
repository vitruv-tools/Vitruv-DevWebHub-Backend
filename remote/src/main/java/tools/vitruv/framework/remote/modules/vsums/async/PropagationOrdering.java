package tools.vitruv.framework.remote.modules.vsums.async;

import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Runs the updates of one VSUM one at a time, in the order they arrive. Updates of different
 * VSUMs do not wait for each other.
 *
 * <p>Interim until the Vitruv propagation queue (Vitruv-Change#564) orders updates itself
 * (constitution III; joint spec 003 FR-020, decisions 45, 55 and 60).
 */
public interface PropagationOrdering {

  /**
   * Runs {@code work} on the propagation executor once all earlier updates of the VSUM have
   * finished. Returns immediately.
   *
   * @param vsumId the VSUM the update belongs to
   * @param taskId the ID of the update, reported to callers that are blocked by it
   * @param work the update to run
   */
  void submit(UUID vsumId, UUID taskId, Runnable work);

  /**
   * Runs {@code work} on the calling thread once all earlier updates of the VSUM have finished.
   * If they have not finished within {@code maxWait}, the call is withdrawn from the order, so
   * {@code work} never runs, and a {@link VsumBusyException} naming the first unfinished update
   * is thrown.
   *
   * @param vsumId the VSUM the update belongs to
   * @param maxWait the longest time to wait for earlier updates
   * @param work the update to run
   * @param <T> the result type of the update
   * @return the result of {@code work}
   * @throws VsumBusyException if earlier updates did not finish within {@code maxWait}
   */
  <T> T runWhenFree(UUID vsumId, Duration maxWait, Supplier<T> work);
}
