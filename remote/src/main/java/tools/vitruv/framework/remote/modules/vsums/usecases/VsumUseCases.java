package tools.vitruv.framework.remote.modules.vsums.usecases;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.vitruv.framework.remote.modules.vsums.usecases.strategies.VsumUseCasesStrategy;

/** VSUM use cases that delegate to the VSUM strategy of the VSUMs hosted by this server. */
@Component
@RequiredArgsConstructor
public class VsumUseCases {
  private final VsumUseCasesStrategy vsumStrategy;

  /** Returns the names of the view types of the given VSUM. */
  public String[] getViewTypeNames(UUID vsumId) {
    return vsumStrategy.getViewTypes(vsumId);
  }

  /** Deletes the given VSUM. */
  public void deleteVsum(UUID vsumId) {
    vsumStrategy.deleteVsum(vsumId);
  }
}
