package tools.vitruv.framework.remote.coreapi.commands;

import java.util.UUID;

/**
 * Reads propagation tasks, answers their user interactions and parks them as inconsistencies.
 * Tasks live in memory only. Refusals are runtime exceptions that carry the HTTP status: 404 for
 * an unknown task, and for {@code answer} and {@code park} also for a task whose view is not open;
 * 409 for answering or parking a task that is not waiting for user interaction.
 */
public interface TaskCommands {

  /** Returns the status of a task. */
  TaskStatus status(UUID taskId);

  /**
   * Hands the user's answer to the task waiting for it.
   *
   * @param interactionJson the answered interaction as JSON, as serialized by EMF
   * @throws RuntimeException with status 400 if the JSON is not a valid interaction
   */
  void answer(UUID taskId, String interactionJson);

  /**
   * Parks a waiting task as the open inconsistency of its VSUM and returns the id of the created
   * item. The task keeps waiting, so the answer can be given later.
   *
   * @throws RuntimeException with status 409 also if the VSUM already has an open inconsistency
   */
  UUID park(UUID taskId);
}
