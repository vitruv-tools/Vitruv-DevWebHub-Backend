package tools.vitruv.framework.remote.modules.vsums.usecases;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import tools.vitruv.framework.remote.coreapi.events.PropagationCompleted;
import tools.vitruv.framework.remote.coreapi.events.PropagationFailed;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistency;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyState;

/** The listener is registered and reacts to the core's events in the publishing thread. */
@IntegrationTest
class InconsistencyPropagationListenerTest {

  @Autowired private ApplicationEventPublisher eventPublisher;
  @Autowired private InconsistencyUseCases inconsistencyUseCases;
  @Autowired private OpenInconsistencyRepo openInconsistencyRepo;

  @Test
  void propagationCompletedResolvesTheOpenItem() {
    OpenInconsistency item = createOpenItem();

    eventPublisher.publishEvent(new PropagationCompleted(item.getTaskId(), item.getVsumId()));

    OpenInconsistency reloaded = openInconsistencyRepo.findById(item.getId()).orElseThrow();
    assertThat(reloaded.getState()).isEqualTo(OpenInconsistencyState.RESOLVED);
    assertThat(reloaded.getResolvedAt()).isNotNull();
  }

  @Test
  void propagationFailedFailsTheOpenItemWithTheMessage() {
    OpenInconsistency item = createOpenItem();

    eventPublisher.publishEvent(
        new PropagationFailed(item.getTaskId(), item.getVsumId(), "reaction failed"));

    OpenInconsistency reloaded = openInconsistencyRepo.findById(item.getId()).orElseThrow();
    assertThat(reloaded.getState()).isEqualTo(OpenInconsistencyState.FAILED);
    assertThat(reloaded.getMessage()).isEqualTo("reaction failed");
  }

  private OpenInconsistency createOpenItem() {
    return inconsistencyUseCases.createOpen(
        UUID.randomUUID(),
        "Listener VSUM",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Pending user interaction",
        null,
        Map.of());
  }
}
