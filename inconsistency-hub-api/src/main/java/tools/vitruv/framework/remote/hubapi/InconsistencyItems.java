package tools.vitruv.framework.remote.hubapi;

import java.util.Optional;
import java.util.UUID;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.OpenInconsistencyResponse;

/** Reads items of the Inconsistency Hub. Implemented by the Hub. */
public interface InconsistencyItems {

  /**
   * Returns the item with the given id. Like the Hub's own list and lookup, it first marks OPEN
   * items whose propagation task is lost as FAILED, so the call may write.
   *
   * @param id the item id
   * @return the item as the Hub lists it, or empty if no item has this id
   */
  Optional<OpenInconsistencyResponse> get(UUID id);
}
