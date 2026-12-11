package tools.vitruv.framework.remote.identityapi.events;

/**
 * Published when a user is created or their display name changes, inside the transaction that
 * saves the change.
 *
 * @param username the user whose profile changed
 */
public record UserProfileChanged(String username) {}
