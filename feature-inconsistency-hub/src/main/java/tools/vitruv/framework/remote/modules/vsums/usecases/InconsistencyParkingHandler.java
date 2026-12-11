package tools.vitruv.framework.remote.modules.vsums.usecases;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.vitruv.framework.remote.coreapi.ParkResult;
import tools.vitruv.framework.remote.coreapi.ParkedPropagation;
import tools.vitruv.framework.remote.coreapi.ParkingHandler;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistency;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;

/**
 * Creates an OPEN inconsistency for a parked propagation and stores the enriched model snapshot
 * with it. A failure while enriching or storing the snapshot keeps the item without snapshot.
 */
@Component
@RequiredArgsConstructor
public class InconsistencyParkingHandler implements ParkingHandler {

  private final InconsistencyUseCases inconsistencyUseCases;
  private final OpenInconsistencyRepo openInconsistencyRepo;
  private final InconsistencyModelSnapshotEnricher modelSnapshotEnricher;

  @Override
  public ParkResult park(ParkedPropagation parked) {
    String message = parked.message();
    OpenInconsistency created =
        inconsistencyUseCases.createOpen(
            parked.vsumId(),
            parked.vsumName(),
            parked.taskId(),
            parked.viewId(),
            message != null ? message : "Pending user interaction",
            message,
            parked.interactionPayload());

    boolean snapshotStored = false;
    try {
      String encoded = parked.encodedResourceSet();
      if (encoded != null && !encoded.isBlank()) {
        created.setModelSnapshotEncodedResourceSet(modelSnapshotEnricher.enrich(encoded, message));
        created.setModelSnapshotViewTypeName(parked.viewTypeName());
        openInconsistencyRepo.save(created);
        snapshotStored = true;
      }
    } catch (RuntimeException e) {
      // Hub visualization can still fall back to the open view while parked.
    }
    return new ParkResult(created.getId(), snapshotStored);
  }
}
