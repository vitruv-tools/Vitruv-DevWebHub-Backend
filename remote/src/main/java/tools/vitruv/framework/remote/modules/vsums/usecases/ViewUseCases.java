package tools.vitruv.framework.remote.modules.vsums.usecases;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.springframework.stereotype.Service;
import tools.vitruv.framework.remote.coreapi.commands.OpenView;
import tools.vitruv.framework.remote.coreapi.commands.ViewCommands;
import tools.vitruv.framework.remote.modules.vsums.async.AsyncPropagationService;
import tools.vitruv.framework.remote.modules.vsums.usecases.strategies.ViewUseCasesStrategy;

/**
 * The view commands of the core, and the creation of selectors. Delegates to the view strategy of
 * the VSUMs hosted by this server, and background updates to {@link AsyncPropagationService}.
 */
@Service
@RequiredArgsConstructor
public class ViewUseCases implements ViewCommands {
  private final ViewUseCasesStrategy viewStrategy;
  private final AsyncPropagationService asyncPropagationService;

  /**
   * Creates a selector representation for a given VSUM and view type. The method generates a JSON
   * string containing the selector ID and the associated selectable objects. If the selectable
   * object's JSON initially starts with a '{', it will be wrapped in square brackets to ensure
   * proper list formatting.
   *
   * @param vsumId the unique identifier of the VSUM for which the selector is to be created.
   * @param viewTypeName the name of the view type that defines how the data should be presented or
   *     interacted with.
   * @return a JSON string representing the created selector, containing fields for the selector ID
   *     and the list of selectable objects.
   */
  public String createSelector(UUID vsumId, String viewTypeName) {
    val result = viewStrategy.createSelector(vsumId, viewTypeName);
    var serializedObjects = result.selectableObjects();

    if (serializedObjects.startsWith("{")) {
      serializedObjects = "[" + serializedObjects + "]";
    }

    return "{\"id\":\""
        + result.selectorId()
        + "\",\"selectableObjects\":"
        + serializedObjects
        + "}";
  }

  @Override
  public String open(OpenView view) {
    val result = viewStrategy.openView(view);
    return "{\"id\":\""
        + result.viewId()
        + "\",\"resourceSet\":"
        + result.encodedResourceSet()
        + "}";
  }

  @Override
  public String commit(UUID viewId, String resourceSetJson) {
    return viewStrategy.commitResourceSet(viewId, resourceSetJson);
  }

  @Override
  public String refresh(UUID viewId) {
    return viewStrategy.update(viewId);
  }

  /**
   * {@inheritDoc}
   *
   * <p>The task runs on the propagation worker thread, so reactions that prompt the user during the
   * commit run with an active task; its status is polled through {@link PropagationTaskUseCases}.
   */
  @Override
  public UUID startUpdate(UUID viewId, String resourceSetJson) {
    return asyncPropagationService.startUpdate(viewId, resourceSetJson);
  }

  @Override
  public void close(UUID viewId) {
    viewStrategy.closeView(viewId);
  }
}
