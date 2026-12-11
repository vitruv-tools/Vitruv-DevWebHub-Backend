package tools.vitruv.framework.remote.modules.vsums.queries;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.vitruv.framework.remote.coreapi.queries.Snapshot;
import tools.vitruv.framework.remote.coreapi.queries.SnapshotQueries;
import tools.vitruv.framework.remote.coreapi.queries.SnapshotSummary;
import tools.vitruv.framework.remote.coreapi.queries.TaskQueries;
import tools.vitruv.framework.remote.coreapi.queries.TaskStatusView;
import tools.vitruv.framework.remote.coreapi.queries.ViewQueries;
import tools.vitruv.framework.remote.coreapi.queries.VsumQueries;
import tools.vitruv.framework.remote.coreapi.queries.VsumSummary;
import tools.vitruv.framework.remote.modules.vsums.async.PropagationTaskRegistry;
import tools.vitruv.framework.remote.modules.vsums.model.entities.ViewUpdate;
import tools.vitruv.framework.remote.modules.vsums.model.entities.ViewUpdateRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfoRepo;
import tools.vitruv.framework.remote.modules.vsums.model.manager.ViewManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.ViewWrapper;

/** The core's answers to the task, view, snapshot and VSUM queries of core-api. */
@Service
@RequiredArgsConstructor
public class CoreQueriesImpl implements TaskQueries, ViewQueries, SnapshotQueries, VsumQueries {

  private final PropagationTaskRegistry taskRegistry;
  private final ViewManager viewManager;
  private final ViewService viewService;
  private final ViewUpdateRepo viewUpdateRepo;
  private final VsumInfoRepo vsumInfoRepo;

  @Override
  public Optional<TaskStatusView> status(UUID taskId) {
    return Optional.ofNullable(taskRegistry.getTaskStatus(taskId))
        .map(
            task ->
                new TaskStatusView(
                    task.getState().name(), task.getViewId(), task.getCommittedResourceSet()));
  }

  @Override
  public Optional<String> serializedResourceSet(UUID viewId) {
    return openView(viewId).map(viewService::serializeResourceSet);
  }

  @Override
  public Optional<String> viewTypeName(UUID viewId) {
    return openView(viewId).map(view -> view.view().getViewType().getName());
  }

  @Override
  public List<SnapshotSummary> summaries(UUID vsumId) {
    return viewUpdateRepo.findByVsumInfoIdOrderByTimestampDesc(vsumId).stream()
        .map(CoreQueriesImpl::toSummary)
        .toList();
  }

  @Override
  public Optional<Snapshot> latest(UUID vsumId) {
    return Optional.ofNullable(viewUpdateRepo.findFirstByVsumInfoIdOrderByTimestampDesc(vsumId))
        .map(
            update ->
                new Snapshot(
                    update.getEncodedResourceSet(),
                    update.getViewTypeName(),
                    update.getTimestamp()));
  }

  @Override
  public Optional<VsumSummary> find(UUID vsumId) {
    return vsumInfoRepo
        .findById(vsumId)
        .map(
            info ->
                new VsumSummary(
                    info.getId(), info.getName(), info.getDescription(), info.getMetaModelName()));
  }

  private Optional<ViewWrapper> openView(UUID viewId) {
    if (viewId == null) {
      return Optional.empty();
    }
    return Optional.ofNullable(viewManager.getView(viewId))
        .filter(view -> !view.view().isClosed());
  }

  private static SnapshotSummary toSummary(ViewUpdate update) {
    String encoded = update.getEncodedResourceSet();
    return new SnapshotSummary(
        update.getId(),
        update.getVsumInfo() != null ? update.getVsumInfo().getId() : null,
        update.getViewTypeName(),
        // A copy, so the lazily loaded collection does not leave the persistence context.
        update.getSelectedObjectEClassNames() != null
            ? List.copyOf(update.getSelectedObjectEClassNames())
            : List.of(),
        update.getTimestamp(),
        encoded != null ? encoded.length() : 0);
  }
}
