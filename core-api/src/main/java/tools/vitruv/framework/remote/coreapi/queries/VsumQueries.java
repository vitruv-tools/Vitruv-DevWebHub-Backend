package tools.vitruv.framework.remote.coreapi.queries;

import java.util.Optional;
import java.util.UUID;

/** Reads the stored description of VSUMs without loading them. */
public interface VsumQueries {

  /** Returns the VSUM with the given id, or empty if there is none. */
  Optional<VsumSummary> find(UUID vsumId);
}
