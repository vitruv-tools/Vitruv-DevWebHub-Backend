package tools.vitruv.framework.remote.coreapi.queries;

import java.util.Optional;
import java.util.UUID;

/** Reads the state of propagation tasks, which live in memory only. */
public interface TaskQueries {

  /** Returns the task with the given id, or empty if the server does not know it (any more). */
  Optional<TaskStatusView> status(UUID taskId);
}
