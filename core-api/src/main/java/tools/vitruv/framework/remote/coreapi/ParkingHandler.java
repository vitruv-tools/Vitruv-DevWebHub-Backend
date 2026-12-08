package tools.vitruv.framework.remote.coreapi;

/**
 * Takes over a propagation that waits for user input and is parked. Implemented outside the core;
 * the Inconsistency Hub creates an OPEN item and stores a model snapshot for it.
 */
public interface ParkingHandler {

  /**
   * Records the parked propagation.
   *
   * @param parked the parked propagation
   * @return the id of the created item and whether its model snapshot was stored
   */
  ParkResult park(ParkedPropagation parked);
}
