package tools.vitruv.framework.remote.modules.vsums.usecases;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.vitruv.framework.remote.coreapi.commands.CreateVsum;
import tools.vitruv.framework.remote.coreapi.commands.UpdateVsum;
import tools.vitruv.framework.remote.coreapi.queries.VsumSummary;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfoRepo;

/** Use cases for listing, creating, and updating VSUM metadata. */
@Component
@RequiredArgsConstructor
public class VsumInfoUseCases {
  private final VsumInfoRepo vsumInfoRepo;

  /** Returns the metadata of all stored VSUMs. */
  public List<VsumSummary> getVsumInfos() {
    return vsumInfoRepo.findAll().stream().map(VsumInfoUseCases::toSummary).toList();
  }

  /** Creates and stores metadata for a new VSUM. */
  public VsumSummary createVsumInfo(CreateVsum vsum) {
    VsumInfo info = new VsumInfo(vsum.metamodelName(), vsum.name(), vsum.description());
    return toSummary(vsumInfoRepo.save(info));
  }

  /**
   * Updates the name and description of an existing VSUM.
   *
   * @throws IllegalArgumentException if no VSUM with the given id exists
   */
  public VsumSummary updateVsumInfo(UUID vsumId, UpdateVsum update) {
    VsumInfo info =
        vsumInfoRepo
            .findById(vsumId)
            .orElseThrow(() -> new IllegalArgumentException("Vsum not found: " + vsumId));

    info.setName(update.name());
    info.setDescription(update.description());

    return toSummary(vsumInfoRepo.save(info));
  }

  private static VsumSummary toSummary(VsumInfo info) {
    return new VsumSummary(
        info.getId(), info.getName(), info.getDescription(), info.getMetaModelName());
  }
}
