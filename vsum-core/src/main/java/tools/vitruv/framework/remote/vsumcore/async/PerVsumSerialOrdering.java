package tools.vitruv.framework.remote.vsumcore.async;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.framework.remote.vsumcore.config.PropagationProperties;

/**
 * Keeps one queue of updates per VSUM in front of the propagation executor. The first update of a
 * queue runs; the next one starts when it has finished. Asynchronous updates run on the executor,
 * synchronous commits on the caller's thread.
 *
 * <p>At most {@code app.propagation.queue-capacity} updates are admitted at a time, running and
 * waiting together, across all VSUMs; further updates are refused with {@link
 * PropagationQueueFullException}.
 * The executor only receives admitted updates, and it has room for at least that many, so it never
 * runs an update on the calling thread (its {@code CallerRunsPolicy} is not reached).
 *
 * <p>Interim until the Vitruv propagation queue (Vitruv-Change#564) orders updates itself
 * (constitution III; joint spec 003 FR-020, decisions 45, 55 and 60). An update that waits for an
 * answer or is parked keeps its place at the head of its queue, as its worker thread stays blocked
 * as built.
 */
@Component
public class PerVsumSerialOrdering implements PropagationOrdering {

  private final Executor executor;
  private final int capacity;
  private final Object lock = new Object();
  private final Map<UUID, Deque<Entry>> queues = new HashMap<>();
  private int admitted;

  /**
   * Creates the ordering with the configured capacity.
   *
   * @param executor the executor that runs asynchronous updates
   * @param properties the propagation settings; {@code queueCapacity} limits the admitted updates
   */
  @Autowired
  public PerVsumSerialOrdering(
      @Qualifier("propagationExecutor") Executor executor, PropagationProperties properties) {
    this(executor, properties.queueCapacity());
  }

  /**
   * Creates the ordering.
   *
   * @param executor the executor that runs asynchronous updates; it must accept at least {@code
   *     capacity} tasks without running them on the calling thread
   * @param capacity the most updates admitted at a time, running and waiting, across all VSUMs
   */
  public PerVsumSerialOrdering(Executor executor, int capacity) {
    this.executor = executor;
    this.capacity = capacity;
  }

  @Override
  public void submit(UUID vsumId, UUID taskId, Runnable work) {
    Entry entry = new Entry(taskId, work);
    boolean startNow;
    synchronized (lock) {
      Deque<Entry> queue = admit(vsumId, entry);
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
    boolean interruptedAsHead = false;
    synchronized (lock) {
      Deque<Entry> queue = admit(vsumId, entry);
      while (queue.peekFirst() != entry) {
        long remainingNanos = deadline - System.nanoTime();
        if (remainingNanos <= 0) {
          UUID blockingTaskId = queue.peekFirst().taskId();
          removeWaiting(vsumId, queue, entry);
          throw new VsumBusyException(vsumId, blockingTaskId);
        }
        try {
          lock.wait(Math.max(1, Duration.ofNanos(remainingNanos).toMillis()));
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          if (queue.peekFirst() != entry) {
            removeWaiting(vsumId, queue, entry);
            throw interrupted();
          }
          // The predecessor finished before this thread got the lock back, so this commit is
          // already the head: hand over to its successor instead of leaving the queue stuck.
          interruptedAsHead = true;
          break;
        }
      }
    }
    if (interruptedAsHead) {
      finish(vsumId, entry);
      throw interrupted();
    }
    try {
      return work.get();
    } finally {
      finish(vsumId, entry);
    }
  }

  /** Adds {@code entry} to the queue of the VSUM, or refuses it if the capacity is used up. */
  private Deque<Entry> admit(UUID vsumId, Entry entry) {
    if (admitted >= capacity) {
      throw new PropagationQueueFullException(capacity);
    }
    admitted++;
    Deque<Entry> queue = queues.computeIfAbsent(vsumId, id -> new ArrayDeque<>());
    queue.addLast(entry);
    return queue;
  }

  /** Removes an entry that is not the head; nothing has to start. Call while holding the lock. */
  private void removeWaiting(UUID vsumId, Deque<Entry> queue, Entry entry) {
    removeEntry(queue, entry);
    admitted--;
    if (queue.isEmpty()) {
      queues.remove(vsumId);
    }
  }

  private static ResponseStatusException interrupted() {
    return new ResponseStatusException(
        HttpStatus.SERVICE_UNAVAILABLE, "Commit interrupted before it ran; it was withdrawn.");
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

  /** Removes the head {@code entry} and hands over to its successor. */
  private void finish(UUID vsumId, Entry entry) {
    Entry next;
    synchronized (lock) {
      Deque<Entry> queue = queues.get(vsumId);
      removeEntry(queue, entry);
      admitted--;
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

  /**
   * One queued update. Entries are removed by identity ({@link #removeEntry}), so two entries with
   * equal values never remove each other.
   */
  private record Entry(UUID taskId, Runnable work) {
    boolean isAsync() {
      return work != null;
    }
  }

  private static void removeEntry(Deque<Entry> queue, Entry entry) {
    queue.removeIf(queued -> queued == entry);
  }
}
