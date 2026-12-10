package tools.vitruv.framework.remote.coreapi.queries;

import java.util.UUID;

/**
 * A propagation task as features see it.
 *
 * @param state the name of the task's state, e.g. {@code WAITING_USER_INTERACTION}
 * @param viewId the view whose changes the task propagates
 * @param committedResourceSet the resource set submitted when the propagation started, encoded
 *     as JSON; null before the commit
 */
public record TaskStatusView(String state, UUID viewId, String committedResourceSet) {}
