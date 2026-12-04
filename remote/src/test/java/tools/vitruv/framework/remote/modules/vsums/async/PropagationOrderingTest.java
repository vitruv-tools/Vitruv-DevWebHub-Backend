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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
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
    ordering = new PerVsumSerialOrdering(executor);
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

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(WAIT_SECONDS * 2, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
