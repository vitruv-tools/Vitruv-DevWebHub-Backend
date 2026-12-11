package tools.vitruv.framework.remote.modules.vsums.usecases;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.vitruv.framework.remote.coreapi.PropagationGuard;

/** Refuses updates and opening views of a VSUM while it has an OPEN inconsistency. */
@Component
@RequiredArgsConstructor
public class InconsistencyPropagationGuard implements PropagationGuard {

  private final InconsistencyUseCases inconsistencyUseCases;

  @Override
  public boolean acceptsUpdates(UUID vsumId) {
    return !inconsistencyUseCases.hasOpenForVsum(vsumId);
  }

  @Override
  public boolean mayOpenView(UUID vsumId) {
    return !inconsistencyUseCases.hasOpenForVsum(vsumId);
  }
}
