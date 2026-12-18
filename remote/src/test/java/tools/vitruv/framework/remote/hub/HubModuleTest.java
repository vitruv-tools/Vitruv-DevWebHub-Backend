package tools.vitruv.framework.remote.hub;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.vitruv.framework.remote.coreapi.PropagationGuard;
import tools.vitruv.framework.remote.coreapi.events.VsumDeleted;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraphQueries;
import tools.vitruv.framework.remote.coreapi.queries.SnapshotQueries;
import tools.vitruv.framework.remote.coreapi.queries.TaskQueries;
import tools.vitruv.framework.remote.coreapi.queries.ViewQueries;
import tools.vitruv.framework.remote.coreapi.queries.VsumQueries;
import tools.vitruv.framework.remote.hub.model.entities.OpenInconsistency;
import tools.vitruv.framework.remote.hub.model.entities.OpenInconsistencyRepo;
import tools.vitruv.framework.remote.hub.usecases.InconsistencyUseCases;
import tools.vitruv.framework.remote.hubapi.OpenInconsistencyState;
import tools.vitruv.framework.remote.identityapi.KnowledgeCatalog;
import tools.vitruv.framework.remote.identityapi.UserDirectory;

/**
 * The Hub runs alone (spec 006 T087): Spring Modulith starts only the module {@code hub}, and the
 * ports of the core and of identity are mocks. Its own in-memory database keeps the shared one of
 * the {@code @IntegrationTest} suites untouched.
 */
@ApplicationModuleTest
@ActiveProfiles("test")
@TestPropertySource(
    properties = "spring.datasource.url=jdbc:h2:mem:hub-module-test;MODE=PostgreSQL")
class HubModuleTest {

  @MockitoBean private SnapshotQueries snapshotQueries;
  @MockitoBean private TaskQueries taskQueries;
  @MockitoBean private ViewQueries viewQueries;
  @MockitoBean private VsumQueries vsumQueries;
  @MockitoBean private ModelGraphQueries modelGraphQueries;
  @MockitoBean private KnowledgeCatalog knowledgeCatalog;
  @MockitoBean private UserDirectory userDirectory;

  @Autowired private ApplicationEventPublisher eventPublisher;
  @Autowired private InconsistencyUseCases inconsistencyUseCases;
  @Autowired private OpenInconsistencyRepo openInconsistencyRepo;
  @Autowired private PropagationGuard propagationGuard;

  @Test
  void anOpenItemBlocksItsVsumUntilTheCoreDeletesTheVsum() {
    OpenInconsistency item =
        inconsistencyUseCases.createOpen(
            UUID.randomUUID(),
            "Module VSUM",
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Pending user interaction",
            null,
            Map.of());
    assertThat(propagationGuard.acceptsUpdates(item.getVsumId())).isFalse();

    eventPublisher.publishEvent(new VsumDeleted(item.getVsumId()));

    assertThat(openInconsistencyRepo.findById(item.getId()).orElseThrow().getState())
        .isEqualTo(OpenInconsistencyState.FAILED);
    assertThat(propagationGuard.acceptsUpdates(item.getVsumId())).isTrue();
  }
}
