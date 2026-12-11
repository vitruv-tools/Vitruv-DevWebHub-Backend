package tools.vitruv.framework.remote.modules.vsums.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.vitruv.framework.remote.coreapi.ParkResult;
import tools.vitruv.framework.remote.coreapi.ParkedPropagation;
import tools.vitruv.framework.remote.coreapi.ParkingHandler;
import tools.vitruv.framework.remote.modules.vsums.async.AsyncTaskStatus;
import tools.vitruv.framework.remote.modules.vsums.async.PropagationTaskRegistry;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfo;
import tools.vitruv.framework.remote.modules.vsums.model.manager.ViewManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.ViewWrapper;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.VsumWrapper;
import tools.vitruv.framework.views.View;

/**
 * {@link PropagationTaskUseCases#parkAsInconsistency}: the core serializes the view, hands it to
 * the parking handler, saves the view snapshot only if the item stored one and returns the item's
 * id.
 */
@ExtendWith(MockitoExtension.class)
class PropagationTaskUseCasesParkingTest {

  private static final UUID TASK_ID = UUID.randomUUID();
  private static final UUID VIEW_ID = UUID.randomUUID();
  private static final UUID VSUM_ID = UUID.randomUUID();
  private static final UUID ITEM_ID = UUID.randomUUID();

  @Mock private ViewManager viewManager;
  @Mock private ViewService viewService;
  @Mock private ParkingHandler parkingHandler;

  private PropagationTaskRegistry registry;
  private View view;
  private ViewWrapper viewWrapper;
  private PropagationTaskUseCases useCases;

  @BeforeEach
  void setUp() {
    registry = new PropagationTaskRegistry();
    AsyncTaskStatus status = registry.register(TASK_ID, VIEW_ID);
    status.setWaitingForInteraction(null);

    VsumInfo info = new VsumInfo();
    ReflectionTestUtils.setField(info, "id", VSUM_ID);
    info.setName("Parking VSUM");
    view = mock(View.class, RETURNS_DEEP_STUBS);
    viewWrapper = new ViewWrapper(VIEW_ID, view, null, new VsumWrapper(info, null, null));
    when(viewManager.getView(VIEW_ID)).thenReturn(viewWrapper);

    useCases =
        new PropagationTaskUseCases(registry, viewManager, viewService, parkingHandler);
  }

  @Test
  void savesTheViewSnapshotWhenTheItemStoredOne() {
    stubViewTypeName();
    when(viewService.serializeResourceSet(viewWrapper)).thenReturn("[serialized]");
    when(parkingHandler.park(any())).thenReturn(new ParkResult(ITEM_ID, true));

    UUID itemId = useCases.parkAsInconsistency(TASK_ID);

    assertThat(capturedParkedPropagation())
        .isEqualTo(
            new ParkedPropagation(
                VSUM_ID,
                "Parking VSUM",
                TASK_ID,
                VIEW_ID,
                null,
                Map.of(),
                "[serialized]",
                "default"));
    verify(viewService).saveViewSnapshot(viewWrapper);
    assertParkedAndItemIdReturned(itemId);
  }

  @Test
  void skipsTheViewSnapshotWhenTheItemStoredNone() {
    stubViewTypeName();
    when(viewService.serializeResourceSet(viewWrapper)).thenReturn("[serialized]");
    when(parkingHandler.park(any())).thenReturn(new ParkResult(ITEM_ID, false));

    UUID itemId = useCases.parkAsInconsistency(TASK_ID);

    verify(viewService, never()).saveViewSnapshot(any());
    assertParkedAndItemIdReturned(itemId);
  }

  @Test
  void prefersTheCommittedResourceSet() {
    stubViewTypeName();
    registry.getTaskStatus(TASK_ID).setCommittedResourceSet("[committed]");
    when(parkingHandler.park(any())).thenReturn(new ParkResult(ITEM_ID, true));

    useCases.parkAsInconsistency(TASK_ID);

    assertThat(capturedParkedPropagation().encodedResourceSet()).isEqualTo("[committed]");
    verify(viewService, never()).serializeResourceSet(any());
  }

  @Test
  void parksWithoutResourceSetWhenSerializingFails() {
    when(viewService.serializeResourceSet(viewWrapper))
        .thenThrow(new IllegalStateException("not serializable"));
    when(parkingHandler.park(any())).thenReturn(new ParkResult(ITEM_ID, false));

    UUID itemId = useCases.parkAsInconsistency(TASK_ID);

    ParkedPropagation parked = capturedParkedPropagation();
    assertThat(parked.encodedResourceSet()).isNull();
    assertThat(parked.viewTypeName()).isNull();
    assertParkedAndItemIdReturned(itemId);
  }

  @Test
  void parksTheTaskWhenSavingTheViewSnapshotFails() {
    stubViewTypeName();
    when(viewService.serializeResourceSet(viewWrapper)).thenReturn("[serialized]");
    when(parkingHandler.park(any())).thenReturn(new ParkResult(ITEM_ID, true));
    doThrow(new IllegalStateException("disk full")).when(viewService).saveViewSnapshot(viewWrapper);

    UUID itemId = useCases.parkAsInconsistency(TASK_ID);

    assertParkedAndItemIdReturned(itemId);
  }

  private void stubViewTypeName() {
    when(view.getViewType().getName()).thenReturn("default");
  }

  private ParkedPropagation capturedParkedPropagation() {
    ArgumentCaptor<ParkedPropagation> captor = ArgumentCaptor.forClass(ParkedPropagation.class);
    verify(parkingHandler).park(captor.capture());
    return captor.getValue();
  }

  private void assertParkedAndItemIdReturned(UUID itemId) {
    assertThat(registry.getTaskStatus(TASK_ID).isParkedAsInconsistency()).isTrue();
    assertThat(itemId).isEqualTo(ITEM_ID);
  }
}
