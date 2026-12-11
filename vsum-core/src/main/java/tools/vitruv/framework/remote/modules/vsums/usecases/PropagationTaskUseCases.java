package tools.vitruv.framework.remote.modules.vsums.usecases;

import com.fasterxml.jackson.core.JsonProcessingException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.change.interaction.MultipleChoiceMultiSelectionUserInteraction;
import tools.vitruv.change.interaction.MultipleChoiceSingleSelectionUserInteraction;
import tools.vitruv.change.interaction.UserInteractionBase;
import tools.vitruv.framework.remote.coreapi.ParkResult;
import tools.vitruv.framework.remote.coreapi.ParkedPropagation;
import tools.vitruv.framework.remote.coreapi.ParkingHandler;
import tools.vitruv.framework.remote.coreapi.commands.TaskCommands;
import tools.vitruv.framework.remote.coreapi.commands.TaskState;
import tools.vitruv.framework.remote.coreapi.commands.TaskStatus;
import tools.vitruv.framework.remote.modules.vsums.async.AsyncTaskState;
import tools.vitruv.framework.remote.modules.vsums.async.AsyncTaskStatus;
import tools.vitruv.framework.remote.modules.vsums.async.PropagationTaskRegistry;
import tools.vitruv.framework.remote.modules.vsums.model.manager.ViewManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.ViewWrapper;

/** The task commands of the core: task status, answers to user interactions, and parking. */
@Service
@RequiredArgsConstructor
public class PropagationTaskUseCases implements TaskCommands {

  private final PropagationTaskRegistry taskRegistry;
  private final ViewManager viewManager;
  private final ViewService viewService;
  private final ParkingHandler parkingHandler;

  /**
   * {@inheritDoc}
   *
   * @throws ResponseStatusException with status 404 if the task does not exist
   */
  @Override
  public TaskStatus status(UUID taskId) {
    AsyncTaskStatus status = getTaskOrThrow(taskId);
    return toStatus(status);
  }

  /**
   * Deserializes the user's answer and hands it to the task waiting for user interaction.
   *
   * @throws ResponseStatusException with status 404 if the task or its view does not exist, 409 if
   *     the task is not waiting for user interaction, or 400 if the JSON is invalid
   */
  @Override
  public void answer(UUID taskId, String interactionJson) {
    AsyncTaskStatus status = getTaskOrThrow(taskId);

    if (status.getState() != AsyncTaskState.WAITING_USER_INTERACTION) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Task with ID '" + taskId + "' is not waiting for user interaction");
    }

    val viewWrapper = viewManager.getView(status.getViewId());
    if (viewWrapper == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "View not found for task: " + taskId);
    }

    UserInteractionBase response;
    try {
      response =
          viewWrapper
              .vsumWrapper()
              .jsonMapper()
              .deserialize(interactionJson, UserInteractionBase.class);
    } catch (JsonProcessingException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Invalid interaction JSON: " + e.getMessage());
    }

    status.setInteractionResponse(response);
  }

  /**
   * Parks the waiting task as the single open inconsistency for its VSUM. Worker stays blocked on
   * the prompt so the hub can resolve it later.
   *
   * @return the id of the item the parking handler created
   * @throws ResponseStatusException with status 404 if the task or its view does not exist, or 409
   *     if the task is not waiting for user interaction
   */
  @Override
  public UUID park(UUID taskId) {
    AsyncTaskStatus status = getTaskOrThrow(taskId);

    if (status.getState() != AsyncTaskState.WAITING_USER_INTERACTION) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Task with ID '" + taskId + "' is not waiting for user interaction");
    }

    ViewWrapper viewWrapper = viewManager.getView(status.getViewId());
    if (viewWrapper == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "View not found for task: " + taskId);
    }

    Map<String, Object> interactionPayload =
        status.getPendingInteraction() != null
            ? serializeInteraction(status.getPendingInteraction())
            : Map.of();

    String message =
        status.getPendingInteraction() != null ? status.getPendingInteraction().getMessage() : null;

    String encoded = null;
    String viewTypeName = null;
    try {
      encoded = status.getCommittedResourceSet();
      if (encoded == null || encoded.isBlank()) {
        encoded = viewService.serializeResourceSet(viewWrapper);
      }
      viewTypeName = viewWrapper.view().getViewType().getName();
    } catch (RuntimeException e) {
      // Parked without model snapshot; Hub visualization falls back to the open view.
      encoded = null;
    }

    ParkResult parked =
        parkingHandler.park(
            new ParkedPropagation(
                viewWrapper.vsumWrapper().info().getId(),
                viewWrapper.vsumWrapper().info().getName(),
                taskId,
                status.getViewId(),
                message,
                interactionPayload,
                encoded,
                viewTypeName));

    if (parked.snapshotStored()) {
      try {
        viewService.saveViewSnapshot(viewWrapper);
      } catch (RuntimeException e) {
        // The item keeps its model snapshot; only the view's own snapshot is missing.
      }
    }

    taskRegistry.parkAsInconsistency(taskId);
    return parked.itemId();
  }

  private AsyncTaskStatus getTaskOrThrow(UUID taskId) {
    AsyncTaskStatus status = taskRegistry.getTaskStatus(taskId);
    if (status == null) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND, "Task with ID '" + taskId + "' not found");
    }
    return status;
  }

  private TaskStatus toStatus(AsyncTaskStatus status) {
    Map<String, Object> interactionPayload = null;
    String resultJson = null;

    val viewWrapper = viewManager.getView(status.getViewId());
    if (viewWrapper != null) {
      if (status.isWaitingForUserInteraction() && status.getPendingInteraction() != null) {
        interactionPayload = serializeInteraction(status.getPendingInteraction());
        if (status.getValidationError() != null) {
          interactionPayload.put("validationError", status.getValidationError());
        }
      } else if (status.getState() == AsyncTaskState.INCONSISTENT
          && status.getPendingInteraction() != null) {
        interactionPayload = serializeInteraction(status.getPendingInteraction());
      }
      if (status.getState() == AsyncTaskState.COMPLETED && status.getResult() != null) {
        resultJson = status.getResult();
      }
    }

    return new TaskStatus(
        status.getTaskId(),
        status.getViewId(),
        TaskState.valueOf(status.getState().name()),
        status.getCreatedAt(),
        status.getCompletedAt(),
        status.getErrorMessage(),
        interactionPayload,
        resultJson);
  }

  private Map<String, Object> serializeInteraction(UserInteractionBase interaction) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put(
        "eClass",
        interaction.eClass().getEPackage().getNsURI() + "#//" + interaction.eClass().getName());
    if (interaction.getMessage() != null) {
      payload.put("message", interaction.getMessage());
    }
    if (interaction instanceof MultipleChoiceSingleSelectionUserInteraction singleSelection) {
      payload.put("choices", new ArrayList<>(singleSelection.getChoices()));
    } else if (interaction instanceof MultipleChoiceMultiSelectionUserInteraction multiSelection) {
      payload.put("choices", new ArrayList<>(multiSelection.getChoices()));
    }
    return payload;
  }
}
