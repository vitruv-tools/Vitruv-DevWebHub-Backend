package tools.vitruv.framework.remote.modules.vsums.model.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.val;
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
 * Two requests for a VSUM that is not loaded yet must not both build its virtual model: two
 * virtual models on one storage folder write the same files at the same time.
 */
class VsumManagerLoadOnceTest {

  private static final UUID VSUM_ID = UUID.randomUUID();
  private static final String METAMODEL = "SystemRootVsum";

  @TempDir Path storageDir;

  @Test
  void concurrentFirstAccessesBuildTheVirtualModelOnce() throws Exception {
    val initCalls = new AtomicInteger();
    val bothCallersInInit = new CountDownLatch(2);
    val manager = managerWithInitializer(initCalls, bothCallersInInit);

    ExecutorService callers = Executors.newFixedThreadPool(2);
    try {
      Future<VsumWrapper> first = callers.submit(() -> manager.getVsum(VSUM_ID));
      Future<VsumWrapper> second = callers.submit(() -> manager.getVsum(VSUM_ID));

      assertThat(first.get(10, TimeUnit.SECONDS)).isSameAs(second.get(10, TimeUnit.SECONDS));
      assertThat(initCalls).hasValue(1);
    } finally {
      callers.shutdownNow();
    }
  }

  private VsumManager managerWithInitializer(
      AtomicInteger initCalls, CountDownLatch bothCallersInInit) {
    val info = mock(VsumInfo.class);
    when(info.getId()).thenReturn(VSUM_ID);
    when(info.getMetaModelName()).thenReturn(METAMODEL);
    val vsumInfoRepo = mock(VsumInfoRepo.class);
    when(vsumInfoRepo.findById(VSUM_ID)).thenReturn(Optional.of(info));

    val virtualModel = mock(VirtualModel.class);
    when(virtualModel.getFolder()).thenReturn(storageDir);
    VirtualModelInitializer initializer =
        () -> {
          initCalls.incrementAndGet();
          // A second caller that also builds the model arrives here; with loading done once it
          // waits for this one instead, and the wait below times out.
          bothCallersInInit.countDown();
          awaitQuietly(bothCallersInInit);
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

  private static void awaitQuietly(CountDownLatch latch) {
    try {
      latch.await(1, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
