package tools.vitruv.framework.remote.modules.vsums.async;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/** Placeholder without ordering; replaced in the next step. */
public class PerVsumSerialOrdering implements PropagationOrdering {

  private final Executor executor;

  public PerVsumSerialOrdering(Executor executor) {
    this.executor = executor;
  }

  @Override
  public void submit(UUID vsumId, UUID taskId, Runnable work) {
    executor.execute(work);
  }

  @Override
  public <T> T runWhenFree(UUID vsumId, Duration maxWait, Supplier<T> work) {
    return work.get();
  }
}
