package tools.vitruv.framework.remote.modules.vsums.async;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.framework.remote.coreapi.PropagationGuard;
import tools.vitruv.framework.remote.coreapi.events.PropagationCompleted;
import tools.vitruv.framework.remote.coreapi.events.PropagationFailed;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfo;
import tools.vitruv.framework.remote.modules.vsums.model.manager.ViewManager;
import tools.vitruv.framework.remote.modules.vsums.model.manager.VsumManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.ViewWrapper;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.VsumWrapper;

/** The core asks the guard before an update and reports the outcome as events. */
@ExtendWith(MockitoExtension.class)
class AsyncPropagationServiceTest {

  private static final UUID VIEW_ID = UUID.randomUUID();
  private static final UUID VSUM_ID = UUID.randomUUID();

  @Mock private ViewManager viewManager;
  @Mock private ViewService viewService;
  @Mock private PropagationGuard propagationGuard;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private VsumManager vsumManager;

  private PropagationTaskRegistry registry;
  private AsyncPropagationService service;

  @BeforeEach
  void setUp() {
    registry = new PropagationTaskRegistry();
    // An executor that runs each propagation at once on the calling thread.
    PropagationOrdering runAtOnce = new PerVsumSerialOrdering(Runnable::run, 50);
    service =
        new AsyncPropagationService(
            registry,
            viewManager,
            viewService,
            propagationGuard,
            eventPublisher,
            vsumManager,
            runAtOnce);

    VsumInfo info = new VsumInfo();
    ReflectionTestUtils.setField(info, "id", VSUM_ID);
    ViewWrapper viewWrapper =
        new ViewWrapper(VIEW_ID, null, null, new VsumWrapper(info, null, null));
    when(viewManager.getView(VIEW_ID)).thenReturn(viewWrapper);
  }

  @Test
  void refusesAnUpdateTheGuardRejects() {
    when(propagationGuard.acceptsUpdates(VSUM_ID)).thenReturn(false);

    assertThatThrownBy(() -> service.startUpdate(VIEW_ID))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    verifyNoInteractions(viewService, eventPublisher);
  }

  @Test
  void publishesPropagationCompletedAfterASuccessfulUpdate() {
    when(propagationGuard.acceptsUpdates(VSUM_ID)).thenReturn(true);
    when(viewService.update(any())).thenReturn("[]");

    UUID taskId = service.startUpdate(VIEW_ID);

    assertThat(registry.getTaskStatus(taskId).getState()).isEqualTo(AsyncTaskState.COMPLETED);
    verify(eventPublisher).publishEvent(new PropagationCompleted(taskId, VSUM_ID));
    verify(eventPublisher, never()).publishEvent(any(PropagationFailed.class));
  }

  @Test
  void publishesPropagationFailedWithTheErrorMessage() {
    when(propagationGuard.acceptsUpdates(VSUM_ID)).thenReturn(true);
    when(viewService.update(any())).thenThrow(new IllegalStateException("reaction failed"));

    UUID taskId = service.startUpdate(VIEW_ID);

    assertThat(registry.getTaskStatus(taskId).getState()).isEqualTo(AsyncTaskState.FAILED);
    verify(eventPublisher).publishEvent(new PropagationFailed(taskId, VSUM_ID, "reaction failed"));
    verify(eventPublisher, never()).publishEvent(any(PropagationCompleted.class));
  }
}
