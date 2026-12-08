package tools.vitruv.framework.remote.coreapi.events;

import java.util.UUID;

/**
 * Published when a propagation task failed.
 *
 * @param taskId the failed task
 * @param vsumId the VSUM of the task
 * @param message the error message
 */
public record PropagationFailed(UUID taskId, UUID vsumId, String message) {}
