package tools.vitruv.framework.remote.coreapi.events;

import java.util.UUID;

/**
 * Published when a VSUM is deleted, after its views are closed and before its data is removed.
 *
 * @param vsumId the deleted VSUM
 */
public record VsumDeleted(UUID vsumId) {}
