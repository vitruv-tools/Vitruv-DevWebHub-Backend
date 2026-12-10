package tools.vitruv.framework.remote.coreapi.queries;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A saved view snapshot without its content.
 *
 * @param id the snapshot's id
 * @param vsumId the VSUM, or null if the snapshot has none
 * @param viewTypeName the view type of the saved view
 * @param selectedObjectEClassNames the instance type names of the view's root objects; empty if
 *     none were recorded
 * @param timestamp when the snapshot was saved
 * @param resourceSetLength the length of the encoded resource set; 0 if there is none
 */
public record SnapshotSummary(
    UUID id,
    UUID vsumId,
    String viewTypeName,
    List<String> selectedObjectEClassNames,
    Instant timestamp,
    int resourceSetLength) {}
