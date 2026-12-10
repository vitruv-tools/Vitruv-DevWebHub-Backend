package tools.vitruv.framework.remote.coreapi.commands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * A view to open on objects chosen from a selector.
 *
 * @param vsumId the VSUM the selector belongs to; the core takes the VSUM from the selector
 * @param selectorId the selector the objects were chosen from
 * @param selectedObjectIds the ids of the chosen selectable objects, not null; copied unmodifiable
 */
public record OpenView(UUID vsumId, UUID selectorId, List<UUID> selectedObjectIds) {

  /** Copies the selected ids, so that the record cannot change afterwards. */
  public OpenView {
    selectedObjectIds = Collections.unmodifiableList(new ArrayList<>(selectedObjectIds));
  }
}
