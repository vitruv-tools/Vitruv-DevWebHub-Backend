package tools.vitruv.framework.remote.modules.vsums.usecases;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.vitruv.framework.remote.hubapi.InconsistencyItems;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.OpenInconsistencyResponse;

/** The Hub's items for other features, as {@link InconsistencyUseCases} returns them. */
@Service
@RequiredArgsConstructor
public class InconsistencyItemsImpl implements InconsistencyItems {

  private final InconsistencyUseCases inconsistencyUseCases;

  @Override
  public Optional<OpenInconsistencyResponse> get(UUID id) {
    return inconsistencyUseCases.find(id);
  }
}
