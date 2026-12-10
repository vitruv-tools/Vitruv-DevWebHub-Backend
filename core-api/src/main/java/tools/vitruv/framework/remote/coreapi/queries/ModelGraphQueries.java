package tools.vitruv.framework.remote.coreapi.queries;

import java.util.List;
import java.util.UUID;

/**
 * Reads the elements, references and correspondences of a loaded VSUM through one of its view
 * types (spec 006 FR-016). The shape is the one the frontend renderers use (spec 007
 * contracts/visualization.md).
 */
public interface ModelGraphQueries {

  /**
   * Returns the names of the VSUM's view types, in the order the virtual model lists them.
   *
   * @throws ModelGraphUnavailableException if the VSUM cannot be loaded
   */
  List<String> viewTypeNames(UUID vsumId);

  /**
   * Collects the objects selectable in the given view type, their contents and the objects that
   * correspond to them, depth first, until {@code maxElements} elements are collected.
   *
   * @throws ModelGraphUnavailableException if the VSUM cannot be loaded or the view type gives no
   *     selector
   */
  ModelGraph graph(UUID vsumId, String viewTypeName, int maxElements);
}
