package tools.vitruv.framework.remote.modules.vsums.usecases;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.vitruv.framework.remote.coreapi.commands.CreateVsum;
import tools.vitruv.framework.remote.coreapi.commands.UpdateVsum;
import tools.vitruv.framework.remote.coreapi.commands.VsumCommands;
import tools.vitruv.framework.remote.coreapi.queries.VsumSummary;
import tools.vitruv.framework.remote.modules.vsums.usecases.strategies.VsumUseCasesStrategy;

/**
 * The VSUM commands of the core: the metadata through {@link VsumInfoUseCases}, view types and
 * deletion through the VSUM strategy of the VSUMs hosted by this server, and selectors through
 * {@link ViewUseCases}.
 */
@Component
@RequiredArgsConstructor
public class VsumUseCases implements VsumCommands {
  private final VsumUseCasesStrategy vsumStrategy;
  private final VsumInfoUseCases vsumInfoUseCases;
  private final ViewUseCases viewUseCases;

  @Override
  public VsumSummary create(CreateVsum vsum) {
    return vsumInfoUseCases.createVsumInfo(vsum);
  }

  @Override
  public VsumSummary update(UUID vsumId, UpdateVsum update) {
    return vsumInfoUseCases.updateVsumInfo(vsumId, update);
  }

  @Override
  public void delete(UUID vsumId) {
    vsumStrategy.deleteVsum(vsumId);
  }

  @Override
  public List<VsumSummary> list() {
    return vsumInfoUseCases.getVsumInfos();
  }

  @Override
  public List<String> viewTypes(UUID vsumId) {
    return List.of(vsumStrategy.getViewTypes(vsumId));
  }

  @Override
  public String createSelector(UUID vsumId, String viewTypeName) {
    return viewUseCases.createSelector(vsumId, viewTypeName);
  }
}
