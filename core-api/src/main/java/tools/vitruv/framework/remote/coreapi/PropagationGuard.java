package tools.vitruv.framework.remote.coreapi;

import java.util.UUID;

/**
 * Decides whether the core may start an update or open a view of a VSUM. Implemented outside the
 * core; the Inconsistency Hub refuses both while the VSUM has an OPEN item.
 */
public interface PropagationGuard {

  /** Returns whether the core may start propagating an update of the given VSUM. */
  boolean acceptsUpdates(UUID vsumId);

  /** Returns whether the core may open a view of the given VSUM. */
  boolean mayOpenView(UUID vsumId);
}
