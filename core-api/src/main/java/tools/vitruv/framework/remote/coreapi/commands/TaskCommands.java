package tools.vitruv.framework.remote.coreapi.commands;

import java.util.UUID;

/**
 * Reads propagation tasks, answers their user interactions and parks them as inconsistencies.
 * Tasks live in memory only. Refusals are runtime exceptions that carry the HTTP status: 404 for
 * an unknown task or a task whose view is not open, 409 for a task that is not waiting for user
 * interaction, 400 for an answer that is not valid JSON.
 */
public interface TaskCommands {

  /** Returns the status of a task. */
  TaskStatus status(UUID taskId);

  /**
   * Hands the user's answer to the task waiting for it.
   *
   * @param interactionJson the answered interaction as JSON, as serialized by EMF
   */
  void answer(UUID taskId, String interactionJson);

  /**
   * Parks a waiting task as the open inconsistency of its VSUM and returns the id of the created
   * item. The task keeps waiting, so the answer can be given later.
   */
  UUID park(UUID taskId);
}
