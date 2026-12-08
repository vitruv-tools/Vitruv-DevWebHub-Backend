package tools.vitruv.framework.remote.coreapi.events;

import java.util.UUID;

/**
 * Published when a propagation task completed successfully.
 *
 * @param taskId the completed task
 * @param vsumId the VSUM of the task
 */
public record PropagationCompleted(UUID taskId, UUID vsumId) {}
