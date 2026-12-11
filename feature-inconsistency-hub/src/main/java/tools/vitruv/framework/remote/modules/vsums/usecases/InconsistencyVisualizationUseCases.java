package tools.vitruv.framework.remote.modules.vsums.usecases;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraph;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraphQueries;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraphUnavailableException;
import tools.vitruv.framework.remote.coreapi.queries.VsumQueries;
import tools.vitruv.framework.remote.coreapi.queries.VsumSummary;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistency;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyState;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.InconsistencyContextResponse;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.InconsistencyContextResponse.CorrespondenceEdge;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.InconsistencyContextResponse.ModelElementNode;

/**
 * Builds a metamodel-agnostic element + correspondence snapshot for Hub visualization. Works for
 * SystemRoot and AmaltheaAscet by reading the model graph of the VSUM's first view type.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InconsistencyVisualizationUseCases {

  private static final int MAX_ELEMENTS = 250;

  private final OpenInconsistencyRepo openInconsistencyRepo;
  private final VsumQueries vsumQueries;
  private final ModelGraphQueries modelGraphQueries;

  /**
   * Returns the model elements and correspondences of the inconsistency's VSUM.
   *
   * <p>While the inconsistency is OPEN, or if the VSUM or its view selector cannot be loaded,
   * returns an empty context with an explanatory note.
   *
   * @throws ResponseStatusException with status 404 if no such inconsistency exists
   */
  public InconsistencyContextResponse getContext(UUID inconsistencyId) {
    OpenInconsistency entity =
        openInconsistencyRepo
            .findById(inconsistencyId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Inconsistency not found: " + inconsistencyId));

    // Live VSUM access can deadlock while propagation is parked on the same virtual model.
    if (entity.getState() == OpenInconsistencyState.OPEN) {
      return emptyContext(
          entity,
          metamodelName(entity),
          "Correspondences are unavailable while propagation is paused at this inconsistency. "
              + "The model diagram still shows the parked snapshot.");
    }

    List<String> viewTypeNames;
    try {
      viewTypeNames = modelGraphQueries.viewTypeNames(entity.getVsumId());
    } catch (ModelGraphUnavailableException e) {
      log.warn(
          "Could not load VSUM {} for inconsistency {}: {}",
          entity.getVsumId(),
          inconsistencyId,
          String.valueOf(e.getCause()));
      return emptyContext(
          entity, null, "VSUM could not be loaded for visualization: " + e.getMessage());
    }

    String metamodelName = metamodelName(entity);
    if (viewTypeNames.isEmpty()) {
      return emptyContext(entity, metamodelName, "VSUM has no view types");
    }
    String viewTypeName = viewTypeNames.get(0);

    ModelGraph graph;
    try {
      graph = modelGraphQueries.graph(entity.getVsumId(), viewTypeName, MAX_ELEMENTS);
    } catch (ModelGraphUnavailableException e) {
      log.warn(
          "Could not create selector for VSUM {}: {}",
          entity.getVsumId(),
          String.valueOf(e.getCause()));
      return emptyContext(
          entity,
          metamodelName,
          "Could not open view selector for visualization: " + e.getMessage());
    }

    String note =
        graph.elements().isEmpty()
            ? "No selectable model elements found for view type '" + viewTypeName + "'."
            : "Showing up to "
                + MAX_ELEMENTS
                + " elements from view type '"
                + viewTypeName
                + "' with Vitruvius correspondences.";

    return new InconsistencyContextResponse(
        entity.getId(),
        entity.getVsumId(),
        entity.getVsumName(),
        metamodelName,
        viewTypeName,
        note,
        graph.elements().stream()
            .map(
                element ->
                    new ModelElementNode(
                        element.id(),
                        element.label(),
                        element.className(),
                        element.metamodelName(),
                        element.uri(),
                        roleFor(element.metamodelName()),
                        element.parentId()))
            .toList(),
        graph.correspondences().stream()
            .map(
                correspondence ->
                    new CorrespondenceEdge(
                        correspondence.sourceId(),
                        correspondence.targetId(),
                        correspondence.sourceLabel(),
                        correspondence.targetLabel()))
            .toList());
  }

  private String metamodelName(OpenInconsistency entity) {
    return vsumQueries.find(entity.getVsumId()).map(VsumSummary::metamodelName).orElse(null);
  }

  private InconsistencyContextResponse emptyContext(
      OpenInconsistency entity, String metamodel, String note) {
    return new InconsistencyContextResponse(
        entity.getId(),
        entity.getVsumId(),
        entity.getVsumName(),
        metamodel,
        null,
        note,
        List.of(),
        List.of());
  }

  private static String roleFor(String metamodel) {
    String normalized = metamodel == null ? "" : metamodel.toLowerCase(Locale.ROOT);
    if (normalized.contains("amalthea")
        || normalized.contains("system")
        || normalized.equals("model")) {
      return "source";
    }
    if (normalized.contains("ascet")
        || normalized.contains("root")
        || normalized.contains("model2")) {
      return "target";
    }
    return "context";
  }
}
