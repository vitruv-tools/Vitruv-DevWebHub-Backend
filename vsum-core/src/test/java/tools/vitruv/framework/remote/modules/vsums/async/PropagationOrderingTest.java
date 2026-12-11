package tools.vitruv.framework.remote.modules.vsums.async;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the interim ordering of updates per VSUM (spec 006 T005, T006, T094; joint spec
 * 003 FR-020, decisions 45, 55 and 60). The ordering does not know why an earlier update has not
 * finished (running, waiting for an answer or parked); the REST-level cases are covered by {@code
 * SyncCommitWhileVsumBusyTest}.
 */
class PropagationOrderingTest {

  private static final long WAIT_SECONDS = 5;

  private ExecutorService executor;
  private PropagationOrdering ordering;

  @BeforeEach
  void setUp() {
    executor = Executors.newFixedThreadPool(4);
    ordering = new PerVsumSerialOrdering(executor, 50);
  }

  @AfterEach
  void tearDown() {
    executor.shutdownNow();
  }

  @Test
  void updatesOfOneVsumRunOneAtATimeInSubmissionOrder() throws Exception {
    UUID vsumId = UUID.randomUUID();
    List<String> events = new CopyOnWriteArrayList<>();
    CountDownLatch firstStarted = new CountDownLatch(1);
    CountDownLatch releaseFirst = new CountDownLatch(1);
    CountDownLatch secondDone = new CountDownLatch(1);

    ordering.submit(
        vsumId,
        UUID.randomUUID(),
        () -> {
          events.add("first started");
          firstStarted.countDown();
          await(releaseFirst);
          events.add("first finished");
        });
    CountDownLatch secondStarted = new CountDownLatch(1);
    ordering.submit(
        vsumId,
        UUID.randomUUID(),
        () -> {
          events.add("second started");
          secondStarted.countDown();
          secondDone.countDown();
        });

    assertThat(firstStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
    assertThat(secondStarted.await(200, TimeUnit.MILLISECONDS)).isFalse();
    assertThat(events).containsExactly("first started");

    releaseFirst.countDown();
    assertThat(secondDone.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
    assertThat(events).containsExactly("first started", "first finished", "second started");
  }

  @Test
  void updatesOfDifferentVsumsDoNotWaitForEachOther() throws Exception {
    CountDownLatch releaseFirst = new CountDownLatch(1);
    CountDownLatch otherDone = new CountDownLatch(1);

    ordering.submit(UUID.randomUUID(), UUID.randomUUID(), () -> await(releaseFirst));
    ordering.submit(UUID.randomUUID(), UUID.randomUUID(), otherDone::countDown);

    try {
      assertThat(otherDone.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
    } finally {
      releaseFirst.countDown();
    }
  }

  @Test
  void synchronousCommitWaitsForARunningUpdateOfTheSameVsum() throws Exception {
    UUID vsumId = UUID.randomUUID();
    List<String> events = new CopyOnWriteArrayList<>();
    CountDownLatch asyncStarted = new CountDownLatch(1);
    CountDownLatch releaseAsync = new CountDownLatch(1);

    ordering.submit(
        vsumId,
        UUID.randomUUID(),
        () -> {
          asyncStarted.countDown();
          await(releaseAsync);
          events.add("async finished");
        });
    assertThat(asyncStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

    CompletableFuture<String> commit =
        CompletableFuture.supplyAsync(
            () ->
                ordering.runWhenFree(
                    vsumId,
                    Duration.ofSeconds(WAIT_SECONDS),
                    () -> {
                      events.add("commit ran");
                      return "committed";
                    }));

    assertThatThrownBy(() -> commit.get(200, TimeUnit.MILLISECONDS))
        .isInstanceOf(TimeoutException.class);

    releaseAsync.countDown();
    assertThat(commit.get(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("committed");
    assertThat(events).containsExactly("async finished", "commit ran");
  }

  @Test
  void synchronousCommitIsWithdrawnWithVsumBusyWhenTheEarlierUpdateDoesNotFinishInTime()
      throws Exception {
    UUID vsumId = UUID.randomUUID();
    UUID blockingTaskId = UUID.randomUUID();
    CountDownLatch asyncStarted = new CountDownLatch(1);
    CountDownLatch releaseAsync = new CountDownLatch(1);
    AtomicBoolean commitRan = new AtomicBoolean(false);

    ordering.submit(
        vsumId,
        blockingTaskId,
        () -> {
          asyncStarted.countDown();
          await(releaseAsync);
        });
    assertThat(asyncStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

    long start = System.nanoTime();
    assertThatThrownBy(
            () ->
                ordering.runWhenFree(
                    vsumId,
                    Duration.ofMillis(300),
                    () -> {
                      commitRan.set(true);
                      return "committed";
                    }))
        .isInstanceOfSatisfying(
            VsumBusyException.class,
            busy -> {
              assertThat(busy.getBlockingTaskId()).isEqualTo(blockingTaskId);
              assertThat(busy.getVsumId()).isEqualTo(vsumId);
              assertThat(busy.getStatusCode().value()).isEqualTo(409);
              assertThat(busy.getReason()).startsWith(VsumBusyException.CODE);
            });
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));

    // The withdrawn commit must never run, and later updates of the VSUM still run.
    releaseAsync.countDown();
    CountDownLatch laterDone = new CountDownLatch(1);
    ordering.submit(vsumId, UUID.randomUUID(), laterDone::countDown);
    assertThat(laterDone.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
    assertThat(commitRan).isFalse();
  }

  @Test
  void aFailingUpdateDoesNotBlockLaterUpdatesOfTheSameVsum() throws Exception {
    UUID vsumId = UUID.randomUUID();
    CountDownLatch laterDone = new CountDownLatch(1);

    ordering.submit(
        vsumId,
        UUID.randomUUID(),
        () -> {
          throw new IllegalStateException("propagation failed");
        });
    ordering.submit(vsumId, UUID.randomUUID(), laterDone::countDown);

    assertThat(laterDone.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  void updatesBeyondTheCapacityAreRefusedAndAdmittedAgainAfterARelease() throws Exception {
    PropagationOrdering limited = new PerVsumSerialOrdering(executor, 2);
    UUID vsumId = UUID.randomUUID();
    CountDownLatch releaseFirst = new CountDownLatch(1);
    CountDownLatch firstStarted = new CountDownLatch(1);

    limited.submit(
        vsumId,
        UUID.randomUUID(),
        () -> {
          firstStarted.countDown();
          await(releaseFirst);
        });
    limited.submit(vsumId, UUID.randomUUID(), () -> {});
    assertThat(firstStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

    // Two updates are admitted (one running, one waiting): a third one and a synchronous commit
    // are refused, also for another VSUM.
    UUID otherVsumId = UUID.randomUUID();
    UUID otherTaskId = UUID.randomUUID();
    Runnable noWork = () -> {};
    assertThatThrownBy(() -> limited.submit(otherVsumId, otherTaskId, noWork))
        .isInstanceOfSatisfying(
            PropagationQueueFullException.class,
            full -> {
              assertThat(full.getStatusCode().value()).isEqualTo(503);
              assertThat(full.getReason()).startsWith(PropagationQueueFullException.CODE);
            });
    Duration oneSecond = Duration.ofSeconds(1);
    Supplier<String> commitWork = () -> "x";
    assertThatThrownBy(() -> limited.runWhenFree(vsumId, oneSecond, commitWork))
        .isInstanceOf(PropagationQueueFullException.class);

    releaseFirst.countDown();
    org.awaitility.Awaitility.await()
        .atMost(Duration.ofSeconds(WAIT_SECONDS))
        .untilAsserted(
            () -> {
              CountDownLatch admitted = new CountDownLatch(1);
              limited.submit(vsumId, UUID.randomUUID(), admitted::countDown);
              assertThat(admitted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
            });
    CountDownLatch laterDone = new CountDownLatch(1);
    limited.submit(vsumId, UUID.randomUUID(), laterDone::countDown);
    assertThat(laterDone.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  void theSuccessorOfASynchronousCommitNeverRunsOnTheCommitsThread() throws Exception {
    // One worker and room for two more queued tasks: exactly the capacity of the ordering, with
    // CallerRunsPolicy as in PropagationExecutorConfig.
    CountDownLatch releaseOther = new CountDownLatch(1);
    // close() waits for the tasks of the executor, so the blocking task is released in finally.
    try (ThreadPoolExecutor small =
        new ThreadPoolExecutor(
            1,
            1,
            0,
            TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(2),
            new ThreadPoolExecutor.CallerRunsPolicy())) {
      PropagationOrdering limited = new PerVsumSerialOrdering(small, 3);
      UUID vsumId = UUID.randomUUID();
      CountDownLatch otherStarted = new CountDownLatch(1);
      AtomicReference<Thread> successorThread = new AtomicReference<>();
      CountDownLatch successorDone = new CountDownLatch(1);

      // Occupies the only worker thread.
      limited.submit(
          UUID.randomUUID(),
          UUID.randomUUID(),
          () -> {
            otherStarted.countDown();
            await(releaseOther);
          });
      assertThat(otherStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

      AtomicReference<Thread> commitThread = new AtomicReference<>();
      CompletableFuture<String> commit =
          CompletableFuture.supplyAsync(
              () ->
                  limited.runWhenFree(
                      vsumId,
                      Duration.ofSeconds(WAIT_SECONDS),
                      () -> {
                        commitThread.set(Thread.currentThread());
                        limited.submit(
                            vsumId,
                            UUID.randomUUID(),
                            () -> {
                              successorThread.set(Thread.currentThread());
                              successorDone.countDown();
                            });
                        return "committed";
                      }));

      assertThat(commit.get(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("committed");
      releaseOther.countDown();
      assertThat(successorDone.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
      assertThat(successorThread.get()).isNotSameAs(commitThread.get());
    } finally {
      releaseOther.countDown();
    }
  }

  @Test
  void anInterruptedCommitNeverLeavesItsSuccessorStuck() throws Exception {
    // Copilot review of PR #45: if the predecessor finishes just before the interrupted commit
    // gets the lock back, the commit is already the head and must hand over. The race is
    // repeated, so both orders of events occur.
    for (int round = 0; round < 100; round++) {
      UUID vsumId = UUID.randomUUID();
      CountDownLatch releaseHead = new CountDownLatch(1);
      CountDownLatch headStarted = new CountDownLatch(1);
      ordering.submit(
          vsumId,
          UUID.randomUUID(),
          () -> {
            headStarted.countDown();
            await(releaseHead);
          });
      assertThat(headStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

      Thread commitThread =
          new Thread(
              () -> {
                try {
                  ordering.runWhenFree(vsumId, Duration.ofSeconds(WAIT_SECONDS), () -> "x");
                } catch (RuntimeException expected) {
                  // Withdrawn because of the interruption, or ran before it: both are fine.
                }
              });
      commitThread.start();
      org.awaitility.Awaitility.await()
          .atMost(Duration.ofSeconds(WAIT_SECONDS))
          .until(() -> commitThread.getState() == Thread.State.TIMED_WAITING);

      CountDownLatch successorDone = new CountDownLatch(1);
      ordering.submit(vsumId, UUID.randomUUID(), successorDone::countDown);

      releaseHead.countDown();
      commitThread.interrupt();

      assertThat(successorDone.await(WAIT_SECONDS, TimeUnit.SECONDS))
          .as("successor ran in round %d", round)
          .isTrue();
      commitThread.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
      assertThat(commitThread.isAlive()).isFalse();
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(WAIT_SECONDS * 2, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
