package tools.vitruv.framework.remote.modules.vsums.queries;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.vitruv.change.correspondence.view.EditableCorrespondenceModelView;
import tools.vitruv.framework.remote.coreapi.queries.Correspondence;
import tools.vitruv.framework.remote.coreapi.queries.ModelAttribute;
import tools.vitruv.framework.remote.coreapi.queries.ModelElement;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraph;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraphUnavailableException;
import tools.vitruv.framework.remote.coreapi.queries.ModelReference;
import tools.vitruv.framework.remote.modules.vsums.model.manager.VsumManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.SelectorWrapper;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.VsumWrapper;
import tools.vitruv.framework.vsum.VirtualModel;
import tools.vitruv.framework.vsum.internal.InternalVirtualModel;

/**
 * The graph of a small dynamic model: a {@code Folder} named "docs" with a multi-valued {@code
 * tags} attribute, containing two {@code File}s, the first of which links to the second. No
 * correspondence model is available, as for a virtual model that does not offer one.
 */
class ModelGraphQueriesImplTest {

  private static final UUID VSUM_ID = UUID.randomUUID();
  private static final String VIEW_TYPE = "default";

  private final VsumManager vsumManager = mock(VsumManager.class);
  private final ViewService viewService = mock(ViewService.class);
  private final ModelGraphQueriesImpl queries = new ModelGraphQueriesImpl(vsumManager, viewService);

  private EObject folder;
  private EObject first;
  private EObject second;

  @BeforeEach
  void setUp() {
    EcoreFactory ecore = EcoreFactory.eINSTANCE;
    EPackage files = ecore.createEPackage();
    files.setName("files");
    files.setNsPrefix("f");
    files.setNsURI("http://example.org/files");

    EClass file = ecore.createEClass();
    file.setName("File");
    EAttribute fileName = attribute("name", EcorePackage.Literals.ESTRING, false);
    EAttribute size = attribute("size", EcorePackage.Literals.EINT, false);
    EReference link = ecore.createEReference();
    link.setName("link");
    link.setEType(file);
    file.getEStructuralFeatures().addAll(List.of(fileName, size, link));

    EClass folderClass = ecore.createEClass();
    folderClass.setName("Folder");
    final EAttribute folderName = attribute("name", EcorePackage.Literals.ESTRING, false);
    final EAttribute tags = attribute("tags", EcorePackage.Literals.ESTRING, true);
    EReference contents = ecore.createEReference();
    contents.setName("files");
    contents.setEType(file);
    contents.setContainment(true);
    contents.setUpperBound(-1);
    folderClass.getEStructuralFeatures().addAll(List.of(folderName, tags, contents));
    files.getEClassifiers().addAll(List.of(file, folderClass));

    folder = files.getEFactoryInstance().create(folderClass);
    folder.eSet(folderName, "docs");
    folder.eSet(tags, List.of("a", "b"));
    first = files.getEFactoryInstance().create(file);
    first.eSet(fileName, "readme");
    first.eSet(size, 42);
    second = files.getEFactoryInstance().create(file);
    folder.eSet(contents, List.of(first, second));
    first.eSet(link, second);

    VirtualModel virtualModel = mock(VirtualModel.class);
    VsumWrapper vsum = new VsumWrapper(null, virtualModel, null);
    when(vsumManager.getVsum(VSUM_ID)).thenReturn(vsum);
    Map<UUID, EObject> selectable = new LinkedHashMap<>();
    selectable.put(UUID.randomUUID(), folder);
    when(viewService.createSelector(vsum, VIEW_TYPE))
        .thenReturn(new SelectorWrapper(UUID.randomUUID(), null, selectable, null, vsum));
  }

  @Test
  void collectsElementsWithTheirAttributesInTraversalOrder() {
    ModelGraph graph = queries.graph(VSUM_ID, VIEW_TYPE, 10);

    assertThat(graph.viewTypeName()).isEqualTo(VIEW_TYPE);
    assertThat(graph.truncated()).isFalse();
    assertThat(graph.correspondences()).isEmpty();
    assertThat(graph.elements())
        .extracting(ModelElement::label)
        .containsExactly("Folder docs", "File readme", "File");
    ModelElement docs = graph.elements().get(0);
    assertThat(docs.className()).isEqualTo("Folder");
    assertThat(docs.metamodelName()).isEqualTo("files");
    assertThat(docs.parentId()).isNull();
    assertThat(docs.attributes())
        .containsExactly(
            new ModelAttribute("name", "EString", false, "docs"),
            new ModelAttribute("tags", "EString", true, List.of("a", "b")));
    assertThat(graph.elements().get(1).parentId()).isEqualTo(docs.id());
    assertThat(graph.elements().get(1).attributes())
        .containsExactly(
            new ModelAttribute("name", "EString", false, "readme"),
            new ModelAttribute("size", "EInt", false, "42"));
    assertThat(graph.elements().get(2).attributes())
        .as("unset attributes have no value")
        .containsExactly(
            new ModelAttribute("name", "EString", false, null),
            new ModelAttribute("size", "EInt", false, null));
  }

  @Test
  void listsContainmentAndOtherReferencesBetweenCollectedElements() {
    ModelGraph graph = queries.graph(VSUM_ID, VIEW_TYPE, 10);
    String docs = graph.elements().get(0).id();
    String readme = graph.elements().get(1).id();
    String other = graph.elements().get(2).id();

    assertThat(graph.references())
        .containsExactly(
            new ModelReference(docs, readme, "files", true),
            new ModelReference(docs, other, "files", true),
            new ModelReference(readme, other, "link", false));
  }

  @Test
  void stopsAtTheElementLimitAndSaysSo() {
    ModelGraph graph = queries.graph(VSUM_ID, VIEW_TYPE, 2);

    assertThat(graph.elements())
        .extracting(ModelElement::label)
        .containsExactly("Folder docs", "File readme");
    assertThat(graph.truncated()).isTrue();
    assertThat(graph.references())
        .as("references to elements left out are dropped")
        .extracting(ModelReference::name)
        .containsExactly("files");
  }

  @Test
  void isNotTruncatedWhenTheLimitEqualsTheNumberOfElements() {
    assertThat(queries.graph(VSUM_ID, VIEW_TYPE, 3).truncated()).isFalse();
  }

  @Test
  void failsWithTheCauseMessageWhenTheVsumOrSelectorIsUnavailable() {
    UUID unknown = UUID.randomUUID();
    when(vsumManager.getVsum(unknown)).thenThrow(new NoSuchElementException("No value present"));
    when(viewService.createSelector(any(), eq("missing")))
        .thenThrow(new IllegalArgumentException());

    assertThatThrownBy(() -> queries.viewTypeNames(unknown))
        .isInstanceOf(ModelGraphUnavailableException.class)
        .hasMessage("No value present");
    assertThatThrownBy(() -> queries.graph(VSUM_ID, "missing", 10))
        .isInstanceOf(ModelGraphUnavailableException.class)
        .hasMessage("IllegalArgumentException");
  }

  @Test
  void collectsCorrespondingObjectsBeforeTheContentsAndListsEachPairOnce() {
    EObject requirement = create(newClass("requirements", "Requirement"));
    Map<EObject, Set<EObject>> corresponding = new IdentityHashMap<>();
    corresponding.put(folder, Set.of(second));
    corresponding.put(second, Set.of(folder));
    corresponding.put(first, Set.of(requirement));
    corresponding.put(requirement, Set.of(first));
    EditableCorrespondenceModelView<?> correspondenceModel =
        mock(EditableCorrespondenceModelView.class);
    when(correspondenceModel.getCorrespondingEObjects(any(EObject.class)))
        .thenAnswer(invocation -> corresponding.getOrDefault(invocation.getArgument(0), Set.of()));
    InternalVirtualModel virtualModel = mock(InternalVirtualModel.class);
    doReturn(correspondenceModel).when(virtualModel).getCorrespondenceModel();

    ModelGraph graph = queries.graph(vsumOf(virtualModel, folder), VIEW_TYPE, 10);

    assertThat(graph.elements())
        .extracting(ModelElement::label)
        .containsExactly("Folder docs", "File", "File readme", "Requirement");
    String docs = graph.elements().get(0).id();
    String other = graph.elements().get(1).id();
    String readme = graph.elements().get(2).id();
    String requirementId = graph.elements().get(3).id();
    assertThat(graph.elements())
        .as("an object reached through a correspondence first has no parent")
        .extracting(ModelElement::parentId)
        .containsExactly(null, null, docs, null);
    assertThat(graph.correspondences())
        .containsExactly(
            new Correspondence(other, docs, "File", "Folder docs"),
            new Correspondence(requirementId, readme, "Requirement", "File readme"));
  }

  @Test
  void leavesOutAttributesThatCannotBeConvertedToAString() {
    EClass boxClass = newClass("boxes", "Box");
    EAttribute content = attribute("content", EcorePackage.Literals.EJAVA_OBJECT, false);
    EAttribute label = attribute("label", EcorePackage.Literals.ESTRING, false);
    boxClass.getEStructuralFeatures().addAll(List.of(content, label));
    EObject box = create(boxClass);
    box.eSet(
        content,
        new Object() {
          @Override
          public String toString() {
            throw new IllegalStateException("cannot be printed");
          }
        });
    box.eSet(label, "small");

    ModelGraph graph = queries.graph(vsumOf(mock(VirtualModel.class), box), VIEW_TYPE, 10);

    assertThat(graph.elements().get(0).attributes())
        .containsExactly(new ModelAttribute("label", "EString", false, "small"));
  }

  @Test
  void neitherResolvesNorListsProxies() {
    EClass targetClass = newClass("targets", "Target");
    EClass sourceClass = newClass("sources", "Source");
    EReference pointer = EcoreFactory.eINSTANCE.createEReference();
    pointer.setName("pointer");
    pointer.setEType(targetClass);
    sourceClass.getEStructuralFeatures().add(pointer);
    EObject source = create(sourceClass);
    EObject target = create(targetClass);
    ResourceSet resourceSet = new ResourceSetImpl();
    for (EObject root : List.of(source, target)) {
      String name = root == source ? "source.model" : "target.model";
      Resource resource = new ResourceImpl(URI.createURI(name));
      resource.getContents().add(root);
      resourceSet.getResources().add(resource);
    }
    EObject proxy = create(targetClass);
    ((InternalEObject) proxy).eSetProxyURI(URI.createURI("target.model#/"));
    source.eSet(pointer, proxy);

    ModelGraph graph =
        queries.graph(vsumOf(mock(VirtualModel.class), source, target), VIEW_TYPE, 10);

    assertThat(graph.elements()).hasSize(2);
    assertThat(graph.references()).isEmpty();
    assertThat(source.eGet(pointer, false)).isSameAs(proxy);
  }

  /** Registers a VSUM whose selector offers the given roots, and returns its id. */
  private UUID vsumOf(VirtualModel virtualModel, EObject... roots) {
    UUID vsumId = UUID.randomUUID();
    VsumWrapper vsum = new VsumWrapper(null, virtualModel, null);
    when(vsumManager.getVsum(vsumId)).thenReturn(vsum);
    Map<UUID, EObject> selectable = new LinkedHashMap<>();
    for (EObject root : roots) {
      selectable.put(UUID.randomUUID(), root);
    }
    when(viewService.createSelector(vsum, VIEW_TYPE))
        .thenReturn(new SelectorWrapper(UUID.randomUUID(), null, selectable, null, vsum));
    return vsumId;
  }

  /** A new class without features in a new package. */
  private static EClass newClass(String packageName, String className) {
    EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
    ePackage.setName(packageName);
    EClass eClass = EcoreFactory.eINSTANCE.createEClass();
    eClass.setName(className);
    ePackage.getEClassifiers().add(eClass);
    return eClass;
  }

  private static EObject create(EClass eClass) {
    return eClass.getEPackage().getEFactoryInstance().create(eClass);
  }

  private static EAttribute attribute(String name, EDataType type, boolean many) {
    EAttribute attribute = EcoreFactory.eINSTANCE.createEAttribute();
    attribute.setName(name);
    attribute.setEType(type);
    if (many) {
      attribute.setUpperBound(-1);
    }
    return attribute;
  }
}
