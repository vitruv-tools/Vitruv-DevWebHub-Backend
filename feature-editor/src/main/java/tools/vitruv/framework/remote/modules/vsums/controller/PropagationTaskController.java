package tools.vitruv.framework.remote.modules.vsums.controller;

import static org.springframework.http.HttpStatus.NO_CONTENT;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.framework.remote.coreapi.commands.TaskCommands;
import tools.vitruv.framework.remote.coreapi.commands.TaskStatus;
import tools.vitruv.framework.remote.hubapi.InconsistencyItems;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.OpenInconsistencyResponse;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.PropagationTaskStatusResponse;

/**
 * REST endpoints for polling asynchronous propagation tasks and answering their user
 * interactions. The operations are delegated to the core through {@link TaskCommands}.
 */
@RestController
@RequestMapping("/v1/tasks")
@RequiredArgsConstructor
public class PropagationTaskController {

  private final TaskCommands taskCommands;
  private final InconsistencyItems inconsistencyItems;

  /** Returns the status of the given propagation task. */
  @GetMapping("/{taskId}")
  public PropagationTaskStatusResponse getTaskStatus(@PathVariable UUID taskId) {
    return toResponse(taskCommands.status(taskId));
  }

  /**
   * Submits the answer to the pending user interaction of the given task.
   *
   * @param interactionJson the JSON-serialized interaction response
   */
  @PostMapping("/{taskId}/interaction")
  @ResponseStatus(NO_CONTENT)
  public void submitInteraction(@PathVariable UUID taskId, @RequestBody String interactionJson) {
    taskCommands.answer(taskId, interactionJson);
  }

  /**
   * Parks a waiting interaction as the open inconsistency for its VSUM. Does not abort the worker;
   * resolve later via POST /interaction from the hub. Returns the created item as the Hub lists it.
   */
  @PostMapping("/{taskId}/inconsistent")
  public OpenInconsistencyResponse parkAsInconsistency(@PathVariable UUID taskId) {
    UUID itemId = taskCommands.park(taskId);
    return inconsistencyItems
        .get(itemId)
        .orElseThrow(
            () ->
                new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Inconsistency not found: " + itemId));
  }

  private static PropagationTaskStatusResponse toResponse(TaskStatus status) {
    return new PropagationTaskStatusResponse(
        status.taskId(),
        status.viewId(),
        status.state(),
        status.createdAt(),
        status.completedAt(),
        status.error(),
        status.interaction(),
        status.result());
  }
}
