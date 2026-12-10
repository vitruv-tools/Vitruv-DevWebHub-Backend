package tools.vitruv.framework.remote.coreapi.queries;

import java.util.List;

/**
 * An element of a model graph.
 *
 * @param id an id unique within the graph
 * @param className the name of the element's class
 * @param label the class name, followed by the value of a non-blank {@code name} attribute
 * @param metamodelName the name of the class's package, else its namespace prefix, else {@code
 *     unknown}
 * @param uri the element's URI, or its class name if it has none
 * @param parentId the id of the element whose contents it was collected from; null for elements
 *     reached as selectable or corresponding objects
 * @param attributes the non-derived attributes of the element's class in declaration order
 */
public record ModelElement(
    String id,
    String className,
    String label,
    String metamodelName,
    String uri,
    String parentId,
    List<ModelAttribute> attributes) {}
