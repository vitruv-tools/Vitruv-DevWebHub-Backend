package tools.vitruv.framework.remote.coreapi;

import java.util.UUID;

/**
 * Result of {@link ParkingHandler#park}.
 *
 * @param itemId the id of the item created for the parked propagation
 * @param snapshotStored whether the model snapshot was stored with the item
 */
public record ParkResult(UUID itemId, boolean snapshotStored) {}
