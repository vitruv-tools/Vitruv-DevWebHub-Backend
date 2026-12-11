package tools.vitruv.framework.remote.coreapi.commands;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The status of a propagation task, with its pending interaction or its result.
 *
 * @param taskId the task's id
 * @param viewId the view whose changes the task propagates
 * @param state the task's state
 * @param createdAt when the task was registered
 * @param completedAt when the task completed or failed; null before
 * @param error the failure message; null unless the task failed
 * @param interaction the pending interaction as JSON fields ({@code eClass}, {@code message},
 *     {@code choices}, {@code validationError}); null if none or the view is not open
 * @param result the change of a completed task as JSON; null otherwise or if the view is not open
 */
public record TaskStatus(
    UUID taskId,
    UUID viewId,
    TaskState state,
    Instant createdAt,
    Instant completedAt,
    String error,
    Map<String, Object> interaction,
    String result) {}
