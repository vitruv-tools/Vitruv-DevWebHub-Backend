package tools.vitruv.framework.remote.modules.vsums.usecases;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import tools.vitruv.framework.remote.coreapi.events.PropagationCompleted;
import tools.vitruv.framework.remote.coreapi.events.PropagationFailed;
import tools.vitruv.framework.remote.coreapi.events.VsumDeleted;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyState;

/**
 * Updates OPEN inconsistencies when the core reports a propagation result or a deleted VSUM. The
 * events are synchronous, so the update happens at the point where the core publishes them.
 */
@Component
@RequiredArgsConstructor
public class InconsistencyPropagationListener {

  private final InconsistencyUseCases inconsistencyUseCases;
  private final OpenInconsistencyRepo openInconsistencyRepo;

  /** Marks the OPEN inconsistency of the completed task as RESOLVED. */
  @EventListener
  public void onPropagationCompleted(PropagationCompleted event) {
    inconsistencyUseCases.markResolvedByTaskId(event.taskId());
  }

  /** Marks the OPEN inconsistency of the failed task as FAILED. */
  @EventListener
  public void onPropagationFailed(PropagationFailed event) {
    inconsistencyUseCases.markFailedByTaskId(event.taskId(), event.message());
  }

  /** Marks the OPEN inconsistency of the deleted VSUM as FAILED. */
  @EventListener
  public void onVsumDeleted(VsumDeleted event) {
    openInconsistencyRepo
        .findByVsumIdAndState(event.vsumId(), OpenInconsistencyState.OPEN)
        .ifPresent(
            open -> {
              open.setState(OpenInconsistencyState.FAILED);
              open.setResolvedAt(Instant.now());
              open.setMessage("VSUM deleted while inconsistency was still open");
              openInconsistencyRepo.save(open);
            });
  }
}
