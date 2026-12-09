package tools.vitruv.framework.remote.modules.vsums.model.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.vitruv.framework.remote.config.VsumProperties;
import tools.vitruv.framework.remote.modules.vsums.async.VitruviusInteractionResultProvider;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.ViewUpdateRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfoRepo;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.VsumWrapper;
import tools.vitruv.framework.vsum.VirtualModel;
import vitruv.tools.framework.remote.vsumprovider.VirtualModelInitializer;
import vitruv.tools.framework.remote.vsumprovider.VsumProvider;

/**
 * A VSUM is loaded by one request at a time: two virtual models on one storage folder write the
 * same files at the same time. The first load is held inside the virtual model initializer until
 * the test has seen what a second thread does.
 */
class VsumManagerLoadOnceTest {

  private static final UUID VSUM_ID = UUID.randomUUID();
  private static final String METAMODEL = "SystemRootVsum";
  private static final Duration WAIT = Duration.ofSeconds(10);

  @TempDir Path storageDir;

  private final AtomicInteger initCalls = new AtomicInteger();
  private final CountDownLatch releaseInit = new CountDownLatch(1);
  private VsumManager manager;

  @BeforeEach
  void setUp() {
    manager = newManager();
  }

  @Test
  void aSecondFirstAccessWaitsForTheLoadInsteadOfBuildingAnotherVirtualModel()
      throws Exception {
    final Started<VsumWrapper> first = startInThread(() -> manager.getVsum(VSUM_ID));
    await().atMost(WAIT).until(() -> initCalls.get() == 1);

    val second = startInThread(() -> manager.getVsum(VSUM_ID));
    // With one load per VSUM the second caller blocks on the lock; otherwise it builds a model.
    await()
        .atMost(WAIT)
        .until(() -> second.thread().getState() == Thread.State.BLOCKED || initCalls.get() == 2);
    releaseInit.countDown();

    assertThat(first.result()).isSameAs(second.result());
    assertThat(initCalls).hasValue(1);
  }

  @Test
  void anEvictionDuringALoadIsNotLost() throws Exception {
    final Started<VsumWrapper> load = startInThread(() -> manager.getVsum(VSUM_ID));
    await().atMost(WAIT).until(() -> initCalls.get() == 1);

    val eviction =
        startInThread(
            () -> {
              manager.evictVsum(VSUM_ID);
              return null;
            });
    // The eviction waits for the load to finish, or, without the lock, completes at once.
    await()
        .atMost(WAIT)
        .until(
            () ->
                eviction.thread().getState() == Thread.State.BLOCKED
                    || eviction.thread().getState() == Thread.State.TERMINATED);
    releaseInit.countDown();
    val loaded = load.result();
    eviction.result();

    assertThat(manager.getVsum(VSUM_ID)).isNotSameAs(loaded);
    assertThat(initCalls).hasValue(2);
  }

  private <T> Started<T> startInThread(Callable<T> call) {
    val task = new FutureTask<>(call);
    val thread = new Thread(task);
    thread.start();
    return new Started<>(thread, task);
  }

  private record Started<T>(Thread thread, FutureTask<T> task) {
    T result() throws Exception {
      return task.get(WAIT.toSeconds(), TimeUnit.SECONDS);
    }
  }

  private VsumManager newManager() {
    val info = mock(VsumInfo.class);
    when(info.getId()).thenReturn(VSUM_ID);
    when(info.getMetaModelName()).thenReturn(METAMODEL);
    val vsumInfoRepo = mock(VsumInfoRepo.class);
    when(vsumInfoRepo.findById(VSUM_ID)).thenReturn(Optional.of(info));

    VirtualModelInitializer initializer =
        () -> {
          initCalls.incrementAndGet();
          awaitRelease();
          val virtualModel = mock(VirtualModel.class);
          when(virtualModel.getFolder()).thenReturn(storageDir);
          return virtualModel;
        };
    val provider = mock(VsumProvider.class);
    when(provider.getInitializer(any(Path.class), any())).thenReturn(initializer);
    val providerManager = mock(VsumProviderManager.class);
    when(providerManager.getVsumProvider(METAMODEL)).thenReturn(provider);

    return new VsumManager(
        new VsumProperties("providers", "provider.jar", "lib", storageDir.toString()),
        providerManager,
        vsumInfoRepo,
        mock(ViewUpdateRepo.class),
        mock(ViewService.class),
        mock(ViewManager.class),
        mock(OpenInconsistencyRepo.class),
        mock(VitruviusInteractionResultProvider.class));
  }

  private void awaitRelease() {
    try {
      if (!releaseInit.await(WAIT.toSeconds(), TimeUnit.SECONDS)) {
        throw new IllegalStateException("The test did not release the virtual model initializer");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
