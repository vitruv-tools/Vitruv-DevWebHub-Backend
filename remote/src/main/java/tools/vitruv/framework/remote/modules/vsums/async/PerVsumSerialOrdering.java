package tools.vitruv.framework.remote.modules.vsums.async;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Keeps one queue of updates per VSUM in front of the propagation executor. The first update of a
 * queue runs; the next one starts when it has finished. Asynchronous updates run on the executor,
 * synchronous commits on the caller's thread.
 *
 * <p>Interim until the Vitruv propagation queue (Vitruv-Change#564) orders updates itself
 * (constitution III; joint spec 003 FR-020, decisions 45, 55 and 60). An update that waits for an
 * answer or is parked keeps its place at the head of its queue, as its worker thread stays blocked
 * as built.
 */
@Component
public class PerVsumSerialOrdering implements PropagationOrdering {

  private final Executor executor;
  private final Object lock = new Object();
  private final Map<UUID, Deque<Entry>> queues = new HashMap<>();

  /**
   * Creates the ordering.
   *
   * @param executor the executor that runs asynchronous updates
   */
  public PerVsumSerialOrdering(@Qualifier("propagationExecutor") Executor executor) {
    this.executor = executor;
  }

  @Override
  public void submit(UUID vsumId, UUID taskId, Runnable work) {
    Entry entry = new Entry(taskId, work);
    boolean startNow;
    synchronized (lock) {
      Deque<Entry> queue = queues.computeIfAbsent(vsumId, id -> new ArrayDeque<>());
      queue.addLast(entry);
      startNow = queue.peekFirst() == entry;
    }
    if (startNow) {
      start(vsumId, entry);
    }
  }

  @Override
  public <T> T runWhenFree(UUID vsumId, Duration maxWait, Supplier<T> work) {
    Entry entry = new Entry(UUID.randomUUID(), null);
    long deadline = System.nanoTime() + maxWait.toNanos();
    synchronized (lock) {
      Deque<Entry> queue = queues.computeIfAbsent(vsumId, id -> new ArrayDeque<>());
      queue.addLast(entry);
      while (queue.peekFirst() != entry) {
        long remainingNanos = deadline - System.nanoTime();
        if (remainingNanos <= 0) {
          throw withdraw(vsumId, queue, entry);
        }
        try {
          Duration remaining = Duration.ofNanos(remainingNanos);
          lock.wait(Math.max(1, remaining.toMillis()));
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw withdraw(vsumId, queue, entry);
        }
      }
    }
    try {
      return work.get();
    } finally {
      finish(vsumId, entry);
    }
  }

  private VsumBusyException withdraw(UUID vsumId, Deque<Entry> queue, Entry entry) {
    UUID blockingTaskId = queue.peekFirst().taskId();
    queue.remove(entry);
    if (queue.isEmpty()) {
      queues.remove(vsumId);
    }
    return new VsumBusyException(vsumId, blockingTaskId);
  }

  private void start(UUID vsumId, Entry entry) {
    try {
      executor.execute(
          () -> {
            try {
              entry.work().run();
            } finally {
              finish(vsumId, entry);
            }
          });
    } catch (RuntimeException rejected) {
      // A rejected update must not block the queue of its VSUM.
      finish(vsumId, entry);
      throw rejected;
    }
  }

  private void finish(UUID vsumId, Entry entry) {
    Entry next;
    synchronized (lock) {
      Deque<Entry> queue = queues.get(vsumId);
      queue.remove(entry);
      next = queue.peekFirst();
      if (next == null) {
        queues.remove(vsumId);
      }
      // Wakes a synchronous commit that is now at the head of its queue.
      lock.notifyAll();
    }
    if (next != null && next.isAsync()) {
      start(vsumId, next);
    }
  }

  /** One queued update; compared by identity, so equal IDs never remove the wrong entry. */
  private static final class Entry {
    private final UUID taskId;
    private final Runnable work;

    Entry(UUID taskId, Runnable work) {
      this.taskId = taskId;
      this.work = work;
    }

    UUID taskId() {
      return taskId;
    }

    Runnable work() {
      return work;
    }

    boolean isAsync() {
      return work != null;
    }
  }
}
