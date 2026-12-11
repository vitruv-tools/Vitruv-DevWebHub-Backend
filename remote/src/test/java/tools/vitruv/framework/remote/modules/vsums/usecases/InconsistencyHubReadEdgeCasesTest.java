package tools.vitruv.framework.remote.modules.vsums.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.framework.remote.identityapi.KnowledgeCatalog;
import tools.vitruv.framework.remote.modules.users.model.services.MentionService;
import tools.vitruv.framework.remote.modules.vsums.async.PropagationTaskRegistry;
import tools.vitruv.framework.remote.modules.vsums.model.entities.InconsistencyCommentMentionRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.InconsistencyCommentRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistency;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyState;
import tools.vitruv.framework.remote.modules.vsums.model.entities.ViewUpdate;
import tools.vitruv.framework.remote.modules.vsums.model.entities.ViewUpdateRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfoRepo;
import tools.vitruv.framework.remote.modules.vsums.model.manager.ViewManager;
import tools.vitruv.framework.remote.modules.vsums.model.manager.VsumManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.SelectorWrapper;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.ViewWrapper;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.VsumWrapper;
import tools.vitruv.framework.remote.modules.vsums.queries.CoreQueriesImpl;
import tools.vitruv.framework.remote.modules.vsums.queries.ModelGraphQueriesImpl;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.InconsistencyContextResponse;
import tools.vitruv.framework.views.View;
import tools.vitruv.framework.views.ViewType;
import tools.vitruv.framework.vsum.VirtualModel;

/**
 * The Hub's read paths that the recorded responses do not reach: failures of the core, the notes
 * and element limit of the model context (spec 006 PR 4.2, T040) and the lookup of an unknown item
 * through inconsistency-hub-api (PR 6.1). The Hub's use cases are
 * built over mocked core services; only {@link #hub()} and {@link #visualization()} change when the
 * Hub reads the core through core-api, the assertions stay.
 */
class InconsistencyHubReadEdgeCasesTest {

  private final UUID vsumId = UUID.randomUUID();
  private final UUID viewId = UUID.randomUUID();
  private final OpenInconsistencyRepo openRepo = mock(OpenInconsistencyRepo.class);
  private final ViewUpdateRepo viewUpdateRepo = mock(ViewUpdateRepo.class);
  private final VsumInfoRepo vsumInfoRepo = mock(VsumInfoRepo.class);
  private final ViewManager viewManager = mock(ViewManager.class);
  private final ViewService viewService = mock(ViewService.class);
  private final VsumManager vsumManager = mock(VsumManager.class);
  private final PropagationTaskRegistry registry = new PropagationTaskRegistry();
  private final InconsistencyModelSnapshotEnricher enricher =
      mock(InconsistencyModelSnapshotEnricher.class);
  private VsumInfo info;

  @BeforeEach
  void setUp() {
    info = new VsumInfo();
    ReflectionTestUtils.setField(info, "id", vsumId);
    info.setMetaModelName("SystemRootVsum");
    when(vsumInfoRepo.findById(vsumId)).thenReturn(Optional.of(info));
    when(enricher.enrich(anyString(), any())).thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void itemsReturnTheItemAsTheHubListsItAndNothingForAnUnknownId() {
    UUID itemId = item(OpenInconsistencyState.OPEN);
    InconsistencyItemsImpl items = new InconsistencyItemsImpl(hub());

    assertThat(items.get(itemId)).contains(hub().get(itemId));
    assertThat(items.get(UUID.randomUUID())).isEmpty();
  }

  @Test
  void modelOfAResolvedItemWhoseOpenViewCannotBeReadIsAServerError() {
    UUID itemId = item(OpenInconsistencyState.RESOLVED);
    openViewThatCannotBeSerialized();

    assertThatThrownBy(() -> hub().getModelSnapshot(itemId))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            e -> {
              assertThat(e.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
              assertThat(e.getReason())
                  .isEqualTo("Could not read open view for visualization: broken resource set");
            });
  }

  @Test
  void modelOfAnOpenItemFallsBackToTheSavedSnapshotWhenItsViewCannotBeRead() {
    final UUID itemId = item(OpenInconsistencyState.OPEN);
    openViewThatCannotBeSerialized();
    Instant saved = Instant.parse("2026-12-01T10:15:30Z");
    ViewUpdate update = new ViewUpdate();
    update.setEncodedResourceSet("[ {\"uri\" : \"/example.model\"} ]");
    update.setViewTypeName("default");
    update.setTimestamp(saved);
    when(viewUpdateRepo.findFirstByVsumInfoIdOrderByTimestampDesc(vsumId)).thenReturn(update);

    var snapshot = hub().getModelSnapshot(itemId);

    assertThat(snapshot.note()).startsWith("Showing latest saved view snapshot.");
    assertThat(snapshot.viewTypeName()).isEqualTo("default");
    assertThat(snapshot.snapshotTimestamp()).isEqualTo(saved);
    assertThat(snapshot.metamodelName()).isEqualTo("SystemRootVsum");
  }

  @Test
  void contextOfAVsumWithoutViewTypesSaysSo() {
    UUID itemId = item(OpenInconsistencyState.RESOLVED);
    loadedVsumWithViewTypes();

    InconsistencyContextResponse context = visualization().getContext(itemId);

    assertThat(context.note()).isEqualTo("VSUM has no view types");
    assertThat(context.metamodelName()).isEqualTo("SystemRootVsum");
    assertThat(context.viewTypeName()).isNull();
    assertThat(context.elements()).isEmpty();
  }

  @Test
  void contextSaysSoWhenTheSelectorCannotBeOpened() {
    UUID itemId = item(OpenInconsistencyState.RESOLVED);
    loadedVsumWithViewTypes("default");
    when(viewService.createSelector(any(), eq("default")))
        .thenThrow(new IllegalStateException("selector refused"));

    InconsistencyContextResponse context = visualization().getContext(itemId);

    assertThat(context.note())
        .isEqualTo("Could not open view selector for visualization: selector refused");
    assertThat(context.metamodelName()).isEqualTo("SystemRootVsum");
    assertThat(context.elements()).isEmpty();
  }

  @Test
  void contextWithoutSelectableElementsSaysSo() {
    UUID itemId = item(OpenInconsistencyState.RESOLVED);
    selectorOffering(loadedVsumWithViewTypes("default"), Map.of());

    InconsistencyContextResponse context = visualization().getContext(itemId);

    assertThat(context.note())
        .isEqualTo("No selectable model elements found for view type 'default'.");
    assertThat(context.viewTypeName()).isEqualTo("default");
    assertThat(context.elements()).isEmpty();
  }

  @Test
  void contextShowsAtMost250Elements() {
    final UUID itemId = item(OpenInconsistencyState.RESOLVED);
    EPackage nodes = EcoreFactory.eINSTANCE.createEPackage();
    nodes.setName("nodes");
    EClass node = EcoreFactory.eINSTANCE.createEClass();
    node.setName("Node");
    nodes.getEClassifiers().add(node);
    Map<UUID, EObject> selectable = new LinkedHashMap<>();
    for (int i = 0; i < 300; i++) {
      selectable.put(UUID.randomUUID(), nodes.getEFactoryInstance().create(node));
    }
    selectorOffering(loadedVsumWithViewTypes("default"), selectable);

    InconsistencyContextResponse context = visualization().getContext(itemId);

    assertThat(context.elements()).hasSize(250);
    assertThat(context.elements().get(0).metamodelName()).isEqualTo("nodes");
    assertThat(context.note())
        .isEqualTo(
            "Showing up to 250 elements from view type 'default' with Vitruvius correspondences.");
  }

  /** The Hub's use cases for lists, comments and the model snapshot, over the mocked core. */
  private InconsistencyUseCases hub() {
    CoreQueriesImpl queries =
        new CoreQueriesImpl(registry, viewManager, viewService, viewUpdateRepo, vsumInfoRepo);
    return new InconsistencyUseCases(
        openRepo,
        mock(InconsistencyCommentRepo.class),
        queries,
        queries,
        queries,
        queries,
        enricher,
        mock(KnowledgeCatalog.class),
        mock(InconsistencyCommentMentionRepo.class),
        mock(MentionService.class),
        new ObjectMapper());
  }

  /** The Hub's model context, over the mocked core. */
  private InconsistencyVisualizationUseCases visualization() {
    return new InconsistencyVisualizationUseCases(
        openRepo,
        new CoreQueriesImpl(registry, viewManager, viewService, viewUpdateRepo, vsumInfoRepo),
        new ModelGraphQueriesImpl(vsumManager, viewService));
  }

  private UUID item(OpenInconsistencyState state) {
    UUID itemId = UUID.randomUUID();
    OpenInconsistency item = new OpenInconsistency();
    ReflectionTestUtils.setField(item, "id", itemId);
    item.setVsumId(vsumId);
    item.setTaskId(UUID.randomUUID());
    item.setViewId(viewId);
    item.setVsumName("Hub edge test");
    item.setMessage("Pick a device");
    item.setState(state);
    item.setCreatedAt(Instant.now());
    when(openRepo.findById(itemId)).thenReturn(Optional.of(item));
    return itemId;
  }

  private void openViewThatCannotBeSerialized() {
    View view = mock(View.class, RETURNS_DEEP_STUBS);
    when(view.getViewType().getName()).thenReturn("default");
    ViewWrapper wrapper = new ViewWrapper(viewId, view, null, new VsumWrapper(info, null, null));
    when(viewManager.getView(viewId)).thenReturn(wrapper);
    when(viewService.serializeResourceSet(any()))
        .thenThrow(new IllegalStateException("broken resource set"));
  }

  /** A loaded VSUM with the given view types and no correspondence model. */
  private VsumWrapper loadedVsumWithViewTypes(String... viewTypeNames) {
    VirtualModel virtualModel = mock(VirtualModel.class);
    List<ViewType<?>> viewTypes =
        List.of(viewTypeNames).stream()
            .<ViewType<?>>map(
                name -> {
                  ViewType<?> viewType = mock(ViewType.class);
                  doReturn(name).when(viewType).getName();
                  return viewType;
                })
            .toList();
    doReturn(viewTypes).when(virtualModel).getViewTypes();
    VsumWrapper vsum = new VsumWrapper(info, virtualModel, null);
    when(vsumManager.getVsum(vsumId)).thenReturn(vsum);
    return vsum;
  }

  private void selectorOffering(VsumWrapper vsum, Map<UUID, EObject> selectable) {
    when(viewService.createSelector(vsum, "default"))
        .thenReturn(new SelectorWrapper(UUID.randomUUID(), null, selectable, null, vsum));
  }
}
