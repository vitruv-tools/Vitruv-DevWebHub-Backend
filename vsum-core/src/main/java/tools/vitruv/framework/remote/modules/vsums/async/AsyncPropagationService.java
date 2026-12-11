package tools.vitruv.framework.remote.modules.vsums.async;

import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.framework.remote.coreapi.PropagationGuard;
import tools.vitruv.framework.remote.coreapi.events.PropagationCompleted;
import tools.vitruv.framework.remote.coreapi.events.PropagationFailed;
import tools.vitruv.framework.remote.modules.vsums.model.manager.ViewManager;
import tools.vitruv.framework.remote.modules.vsums.model.manager.VsumManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.ViewWrapper;

/**
 * Starts change propagation for views asynchronously and tracks it in the {@link
 * PropagationTaskRegistry}. Updates of one VSUM run one at a time, in the order they arrive
 * ({@link PropagationOrdering}; interim until Vitruv-Change#564, constitution III).
 */
@Service
public class AsyncPropagationService {

  private final PropagationTaskRegistry taskRegistry;
  private final ViewManager viewManager;
  private final ViewService viewService;
  private final PropagationGuard propagationGuard;
  private final ApplicationEventPublisher eventPublisher;
  private final VsumManager vsumManager;
  private final PropagationOrdering propagationOrdering;

  /** Creates the service with its collaborators and the ordering that runs propagation tasks. */
  public AsyncPropagationService(
      PropagationTaskRegistry taskRegistry,
      ViewManager viewManager,
      ViewService viewService,
      PropagationGuard propagationGuard,
      ApplicationEventPublisher eventPublisher,
      VsumManager vsumManager,
      PropagationOrdering propagationOrdering) {
    this.taskRegistry = taskRegistry;
    this.viewManager = viewManager;
    this.viewService = viewService;
    this.propagationGuard = propagationGuard;
    this.eventPublisher = eventPublisher;
    this.vsumManager = vsumManager;
    this.propagationOrdering = propagationOrdering;
  }

  /**
   * Starts async propagation of the given view without committing a new resource set first.
   *
   * @param viewId the ID of the open view to update
   * @return the ID of the registered propagation task
   */
  public UUID startUpdate(UUID viewId) {
    return startUpdate(viewId, null);
  }

  /**
   * Starts async propagation. When {@code encodedResourceSet} is provided, commits it on the worker
   * thread before {@code view.update()} so user interactions during commit-time reactions can pause
   * via the task registry.
   */
  public UUID startUpdate(UUID viewId, String encodedResourceSet) {
    ViewWrapper viewWrapper = viewManager.getView(viewId);
    if (viewWrapper == null) {
      throw new IllegalArgumentException("View not found: " + viewId);
    }

    UUID vsumId = viewWrapper.vsumWrapper().info().getId();
    if (!propagationGuard.acceptsUpdates(vsumId)) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT,
          "VSUM has an open inconsistency; resolve it in the hub before applying new updates");
    }

    UUID taskId = UUID.randomUUID();
    taskRegistry.register(taskId, viewId);

    try {
      propagationOrdering.submit(
          vsumId, taskId, () -> runPropagation(taskId, viewWrapper, encodedResourceSet));
    } catch (PropagationQueueFullException full) {
      // Refused before it ran: no task status may stay behind as RUNNING.
      taskRegistry.removeTask(taskId);
      throw full;
    }
    return taskId;
  }

  private void runPropagation(UUID taskId, ViewWrapper viewWrapper, String encodedResourceSet) {
    try {
      ServerInteractionResultProvider.setCurrentTaskId(taskId);
      if (encodedResourceSet != null && !encodedResourceSet.isBlank()) {
        // Reactions can park on a user prompt while the commit is still running, so the
        // submitted model has to be available to the hub before the commit returns.
        AsyncTaskStatus status = taskRegistry.getTaskStatus(taskId);
        if (status != null) {
          status.setCommittedResourceSet(encodedResourceSet);
        }
        viewService.commitResourceSet(viewWrapper, encodedResourceSet);
        viewService.saveViewSnapshot(viewWrapper);
      }
      String updatedResourceSet = viewService.update(viewWrapper);
      taskRegistry.completeTask(taskId, updatedResourceSet);
      eventPublisher.publishEvent(
          new PropagationCompleted(taskId, viewWrapper.vsumWrapper().info().getId()));
      // Parked hub flows leave the view open; close it after success so reopen works cleanly.
      if (taskRegistry.getTaskStatus(taskId) != null
          && taskRegistry.getTaskStatus(taskId).isParkedAsInconsistency()) {
        try {
          viewManager.removeAndCloseView(viewWrapper.viewId());
        } catch (RuntimeException closeError) {
          // Propagation already succeeded; closing is best-effort.
        }
      }
    } catch (PropagationInconsistentException e) {
      taskRegistry.markInconsistent(taskId);
      // Dismiss/abort can leave the EMF change recorder mid-recording; reload next open.
      vsumManager.evictVsum(viewWrapper.vsumWrapper().info().getId());
    } catch (Exception e) {
      AsyncTaskStatus status = taskRegistry.getTaskStatus(taskId);
      if (status != null && status.getState() == AsyncTaskState.INCONSISTENT) {
        return;
      }
      String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
      taskRegistry.failTask(taskId, message);
      eventPublisher.publishEvent(
          new PropagationFailed(taskId, viewWrapper.vsumWrapper().info().getId(), message));
      // "This recorder is already recording" and other mid-commit failures stick the VSUM in
      // memory.
      if (message.contains("already recording") || message.contains("Changes rejected")) {
        vsumManager.evictVsum(viewWrapper.vsumWrapper().info().getId());
      }
    } finally {
      ServerInteractionResultProvider.clearCurrentTaskId();
    }
  }
}
