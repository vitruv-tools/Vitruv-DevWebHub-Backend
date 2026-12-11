package tools.vitruv.framework.remote.modules.vsums.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.vitruv.framework.remote.coreapi.ParkResult;
import tools.vitruv.framework.remote.coreapi.ParkedPropagation;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistency;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;

@ExtendWith(MockitoExtension.class)
class InconsistencyParkingHandlerTest {

  private static final UUID VSUM_ID = UUID.randomUUID();
  private static final UUID TASK_ID = UUID.randomUUID();
  private static final UUID VIEW_ID = UUID.randomUUID();
  private static final UUID ITEM_ID = UUID.randomUUID();
  private static final String MESSAGE = "Select the component type";
  private static final Map<String, Object> PAYLOAD = Map.of("message", MESSAGE);

  @Mock private InconsistencyUseCases inconsistencyUseCases;
  @Mock private OpenInconsistencyRepo openInconsistencyRepo;
  @Mock private InconsistencyModelSnapshotEnricher enricher;

  private InconsistencyParkingHandler handler;
  private OpenInconsistency created;

  @BeforeEach
  void setUp() {
    handler =
        new InconsistencyParkingHandler(inconsistencyUseCases, openInconsistencyRepo, enricher);
    created = new OpenInconsistency();
    ReflectionTestUtils.setField(created, "id", ITEM_ID);
  }

  @Test
  void createsTheItemAndStoresTheEnrichedSnapshot() {
    stubCreateOpen(MESSAGE, MESSAGE);
    when(enricher.enrich("[encoded]", MESSAGE)).thenReturn("[enriched]");

    ParkResult result = handler.park(parked(MESSAGE, "[encoded]"));

    assertThat(result).isEqualTo(new ParkResult(ITEM_ID, true));
    assertThat(created.getModelSnapshotEncodedResourceSet()).isEqualTo("[enriched]");
    assertThat(created.getModelSnapshotViewTypeName()).isEqualTo("default");
    verify(openInconsistencyRepo).save(created);
  }

  @Test
  void usesAFallbackTitleWithoutMessage() {
    stubCreateOpen("Pending user interaction", null);
    when(enricher.enrich("[encoded]", null)).thenReturn("[enriched]");

    ParkResult result = handler.park(parked(null, "[encoded]"));

    assertThat(result).isEqualTo(new ParkResult(ITEM_ID, true));
  }

  @Test
  void keepsTheItemWithoutSnapshotWhenEnrichingFails() {
    stubCreateOpen(MESSAGE, MESSAGE);
    when(enricher.enrich("[encoded]", MESSAGE)).thenThrow(new IllegalStateException("broken"));

    ParkResult result = handler.park(parked(MESSAGE, "[encoded]"));

    assertThat(result).isEqualTo(new ParkResult(ITEM_ID, false));
    verify(openInconsistencyRepo, never()).save(any());
  }

  @Test
  void keepsTheItemWithoutSnapshotWhenSavingFails() {
    stubCreateOpen(MESSAGE, MESSAGE);
    when(enricher.enrich("[encoded]", MESSAGE)).thenReturn("[enriched]");
    when(openInconsistencyRepo.save(created)).thenThrow(new IllegalStateException("db down"));

    ParkResult result = handler.park(parked(MESSAGE, "[encoded]"));

    assertThat(result).isEqualTo(new ParkResult(ITEM_ID, false));
  }

  @Test
  void storesNoSnapshotWithoutResourceSet() {
    stubCreateOpen(MESSAGE, MESSAGE);

    ParkResult result = handler.park(parked(MESSAGE, null));

    assertThat(result).isEqualTo(new ParkResult(ITEM_ID, false));
    verify(openInconsistencyRepo, never()).save(any());
  }

  private void stubCreateOpen(String title, String message) {
    when(inconsistencyUseCases.createOpen(
            VSUM_ID, "Test VSUM", TASK_ID, VIEW_ID, title, message, PAYLOAD))
        .thenReturn(created);
  }

  private static ParkedPropagation parked(String message, String encodedResourceSet) {
    return new ParkedPropagation(
        VSUM_ID, "Test VSUM", TASK_ID, VIEW_ID, message, PAYLOAD, encodedResourceSet, "default");
  }
}
