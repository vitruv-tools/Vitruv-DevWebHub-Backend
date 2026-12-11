package tools.vitruv.framework.remote.modules.vsums.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.framework.remote.hubapi.InconsistencyItems;
import tools.vitruv.framework.remote.modules.vsums.usecases.PropagationTaskUseCases;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.OpenInconsistencyResponse;

/**
 * {@code POST /v1/tasks/{taskId}/inconsistent} returns the item the Hub reports for the parked
 * task's item id, and answers 404 as the Hub's lookup did if the item is missing (spec 006 PR 6.1).
 */
class PropagationTaskControllerParkTest {

  private final UUID taskId = UUID.randomUUID();
  private final UUID itemId = UUID.randomUUID();
  private final PropagationTaskUseCases useCases = mock(PropagationTaskUseCases.class);
  private final InconsistencyItems items = mock(InconsistencyItems.class);
  private final PropagationTaskController controller =
      new PropagationTaskController(useCases, items);

  @Test
  void returnsTheItemOfTheHub() {
    OpenInconsistencyResponse item = mock(OpenInconsistencyResponse.class);
    when(useCases.parkAsInconsistency(taskId)).thenReturn(itemId);
    when(items.get(itemId)).thenReturn(Optional.of(item));

    assertThat(controller.parkAsInconsistency(taskId)).isSameAs(item);
  }

  @Test
  void answersNotFoundWhenTheHubHasNoSuchItem() {
    when(useCases.parkAsInconsistency(taskId)).thenReturn(itemId);
    when(items.get(itemId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> controller.parkAsInconsistency(taskId))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            e -> {
              assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
              assertThat(e.getReason()).isEqualTo("Inconsistency not found: " + itemId);
            });
  }
}
