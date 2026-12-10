package tools.vitruv.framework.remote.coreapi.queries;

import java.time.Instant;

/**
 * A saved view snapshot.
 *
 * @param encodedResourceSet the view's resource set encoded as JSON; may be null or blank
 * @param viewTypeName the view type of the saved view
 * @param timestamp when the snapshot was saved
 */
public record Snapshot(String encodedResourceSet, String viewTypeName, Instant timestamp) {}
