package tools.vitruv.framework.remote.identityapi;

/**
 * A user as other modules see it.
 *
 * @param username the unique username
 * @param displayName the display name, or null if none is set
 */
public record UserRef(String username, String displayName) {}
