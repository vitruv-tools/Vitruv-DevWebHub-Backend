package tools.vitruv.framework.remote.coreapi.queries;

import java.util.Optional;
import java.util.UUID;

/** Reads open views. A closed or unknown view gives empty results. */
public interface ViewQueries {

  /**
   * Returns the view's resource set encoded as JSON, or empty if the view is closed or unknown.
   *
   * @throws RuntimeException if the resource set cannot be serialized
   */
  Optional<String> serializedResourceSet(UUID viewId);

  /** Returns the name of the view's view type, or empty if the view is closed or unknown. */
  Optional<String> viewTypeName(UUID viewId);
}
