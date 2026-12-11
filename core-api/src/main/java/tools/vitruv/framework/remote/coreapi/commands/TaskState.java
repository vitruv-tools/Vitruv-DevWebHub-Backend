package tools.vitruv.framework.remote.coreapi.commands;

/** Lifecycle states of a propagation task; the core's own states have the same names. */
public enum TaskState {
  RUNNING,
  WAITING_USER_INTERACTION,
  COMPLETED,
  FAILED,
  /**
   * The interaction was dismissed; the worker was released and the task is kept as an
   * inconsistency.
   */
  INCONSISTENT
}
