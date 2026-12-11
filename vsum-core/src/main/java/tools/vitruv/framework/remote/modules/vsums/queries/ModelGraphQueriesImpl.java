package tools.vitruv.framework.remote.modules.vsums.queries;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.springframework.stereotype.Service;
import tools.vitruv.framework.remote.coreapi.queries.Correspondence;
import tools.vitruv.framework.remote.coreapi.queries.ModelAttribute;
import tools.vitruv.framework.remote.coreapi.queries.ModelElement;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraph;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraphQueries;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraphUnavailableException;
import tools.vitruv.framework.remote.coreapi.queries.ModelReference;
import tools.vitruv.framework.remote.modules.vsums.model.manager.VsumManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.SelectorWrapper;
import tools.vitruv.framework.remote.modules.vsums.model.wrapper.VsumWrapper;
import tools.vitruv.framework.views.ViewType;
import tools.vitruv.framework.vsum.internal.InternalVirtualModel;

/**
 * Builds a metamodel-agnostic graph of a VSUM from the objects selectable in a view type, their
 * contents and their Vitruvius correspondences.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ModelGraphQueriesImpl implements ModelGraphQueries {

  private final VsumManager vsumManager;
  private final ViewService viewService;

  @Override
  public List<String> viewTypeNames(UUID vsumId) {
    return loadVsum(vsumId).virtualModel().getViewTypes().stream().map(ViewType::getName).toList();
  }

  @Override
  public ModelGraph graph(UUID vsumId, String viewTypeName, int maxElements) {
    VsumWrapper vsumWrapper = loadVsum(vsumId);
    SelectorWrapper selectorWrapper;
    try {
      selectorWrapper = viewService.createSelector(vsumWrapper, viewTypeName);
    } catch (Exception e) {
      throw new ModelGraphUnavailableException(safeMessage(e), e);
    }

    Traversal traversal = new Traversal(correspondenceModel(vsumWrapper, vsumId), maxElements);
    for (EObject root : selectorWrapper.selectableObjects().values()) {
      traversal.collect(root, null);
    }
    return new ModelGraph(
        viewTypeName,
        List.copyOf(traversal.elements.values()),
        traversal.references(),
        List.copyOf(traversal.correspondences),
        traversal.truncated);
  }

  private VsumWrapper loadVsum(UUID vsumId) {
    try {
      return vsumManager.getVsum(vsumId);
    } catch (Exception e) {
      throw new ModelGraphUnavailableException(safeMessage(e), e);
    }
  }

  private static Object correspondenceModel(VsumWrapper vsumWrapper, UUID vsumId) {
    try {
      Object virtualModel = vsumWrapper.virtualModel();
      if (virtualModel instanceof InternalVirtualModel internal) {
        return internal.getCorrespondenceModel();
      }
      return virtualModel.getClass().getMethod("getCorrespondenceModel").invoke(virtualModel);
    } catch (Exception e) {
      log.debug("No correspondence model for VSUM {}: {}", vsumId, e.toString());
      return null;
    }
  }

  /** Depth-first collection of elements, stopping at the element limit. */
  private static final class Traversal {

    private final Object correspondenceModel;
    private final int maxElements;
    private final Map<EObject, String> ids = new IdentityHashMap<>();
    private final List<EObject> collected = new ArrayList<>();
    private final Map<String, ModelElement> elements = new LinkedHashMap<>();
    private final Set<String> correspondenceKeys = new LinkedHashSet<>();
    private final List<Correspondence> correspondences = new ArrayList<>();
    private boolean truncated;

    Traversal(Object correspondenceModel, int maxElements) {
      this.correspondenceModel = correspondenceModel;
      this.maxElements = maxElements;
    }

    boolean full() {
      return elements.size() >= maxElements;
    }

    void collect(EObject object, String parentId) {
      if (object == null || ids.containsKey(object)) {
        return;
      }
      if (full()) {
        truncated = true;
        return;
      }

      String id = UUID.randomUUID().toString();
      ids.put(object, id);
      collected.add(object);
      String label = label(object);
      elements.put(
          id,
          new ModelElement(
              id,
              object.eClass().getName(),
              label,
              metamodelName(object),
              safeUri(object),
              parentId,
              attributes(object)));

      for (EObject other : correspondingObjects(object)) {
        collect(other, null);
        String otherId = ids.get(other);
        if (otherId == null) {
          continue;
        }
        String key = id.compareTo(otherId) < 0 ? id + "|" + otherId : otherId + "|" + id;
        if (correspondenceKeys.add(key)) {
          correspondences.add(new Correspondence(id, otherId, label, label(other)));
        }
      }

      // After the limit, collect() only records that the remaining contents are left out.
      for (EObject child : object.eContents()) {
        collect(child, id);
      }
    }

    List<ModelReference> references() {
      List<ModelReference> references = new ArrayList<>();
      for (EObject source : collected) {
        for (EReference reference : source.eClass().getEAllReferences()) {
          for (EObject target : targets(source, reference)) {
            String targetId = ids.get(target);
            if (targetId != null) {
              references.add(
                  new ModelReference(
                      ids.get(source), targetId, reference.getName(), reference.isContainment()));
            }
          }
        }
      }
      return List.copyOf(references);
    }

    private Iterable<EObject> correspondingObjects(EObject object) {
      if (correspondenceModel == null) {
        return List.of();
      }
      try {
        Object result =
            correspondenceModel
                .getClass()
                .getMethod("getCorrespondingEObjects", EObject.class)
                .invoke(correspondenceModel, object);
        if (result instanceof Iterable<?> iterable) {
          List<EObject> objects = new ArrayList<>();
          for (Object item : iterable) {
            if (item instanceof EObject eObject) {
              objects.add(eObject);
            }
          }
          return objects;
        }
      } catch (ReflectiveOperationException e) {
        log.debug("Could not read correspondences: {}", e.toString());
      }
      return List.of();
    }

    /**
     * The targets of a reference as stored: proxies are neither resolved nor returned, since
     * resolving would change the live model and could load further resources. Derived references
     * are left out, since reading them computes; a reference that cannot be read counts as empty.
     */
    private static List<EObject> targets(EObject source, EReference reference) {
      if (reference.isDerived()) {
        return List.of();
      }
      try {
        if (!source.eIsSet(reference)) {
          return List.of();
        }
        Object value = source.eGet(reference, false);
        if (value instanceof List<?> list) {
          return list.stream()
              .filter(EObject.class::isInstance)
              .map(EObject.class::cast)
              .filter(target -> !target.eIsProxy())
              .toList();
        }
        return value instanceof EObject target && !target.eIsProxy() ? List.of(target) : List.of();
      } catch (RuntimeException e) {
        log.debug("Could not read reference {}: {}", reference.getName(), e.toString());
        return List.of();
      }
    }

    /**
     * The attributes in declaration order. Derived attributes are left out, since reading them
     * computes, and so is an attribute whose value cannot be read or converted to a string.
     */
    private static List<ModelAttribute> attributes(EObject object) {
      List<ModelAttribute> attributes = new ArrayList<>();
      for (EAttribute attribute : object.eClass().getEAllAttributes()) {
        if (attribute.isDerived()) {
          continue;
        }
        try {
          attributes.add(
              new ModelAttribute(
                  attribute.getName(),
                  attribute.getEAttributeType().getName(),
                  attribute.isMany(),
                  object.eIsSet(attribute) ? attributeValue(object, attribute) : null));
        } catch (RuntimeException e) {
          log.debug("Could not read attribute {}: {}", attribute.getName(), e.toString());
        }
      }
      return List.copyOf(attributes);
    }

    private static Object attributeValue(EObject object, EAttribute attribute) {
      Object value = object.eGet(attribute);
      if (attribute.isMany() && value instanceof List<?> list) {
        return list.stream()
            .map(item -> EcoreUtil.convertToString(attribute.getEAttributeType(), item))
            .toList();
      }
      return EcoreUtil.convertToString(attribute.getEAttributeType(), value);
    }

    private static String label(EObject object) {
      EStructuralFeature nameFeature = object.eClass().getEStructuralFeature("name");
      if (nameFeature instanceof EAttribute && object.eIsSet(nameFeature)) {
        Object value = object.eGet(nameFeature);
        if (value != null && !String.valueOf(value).isBlank()) {
          return object.eClass().getName() + " " + value;
        }
      }
      return object.eClass().getName();
    }

    private static String metamodelName(EObject object) {
      if (object.eClass().getEPackage() == null) {
        return "unknown";
      }
      String name = object.eClass().getEPackage().getName();
      return name != null ? name : object.eClass().getEPackage().getNsPrefix();
    }

    private static String safeUri(EObject object) {
      try {
        return EcoreUtil.getURI(object).toString();
      } catch (RuntimeException e) {
        return object.eClass().getName();
      }
    }
  }

  private static String safeMessage(Exception e) {
    return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
  }
}
