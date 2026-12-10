package tools.vitruv.framework.remote.coreapi.queries;

import java.util.List;

/**
 * Elements of a VSUM with their references and correspondences.
 *
 * @param viewTypeName the view type whose selectable objects the traversal started from
 * @param elements the collected elements in traversal order
 * @param references the non-derived references between collected elements, proxies left out; per
 *     source in declaration order, multi-valued ones in the order of their targets
 * @param correspondences the correspondences between collected elements, each pair once
 * @param truncated whether the traversal stopped at the element limit
 */
public record ModelGraph(
    String viewTypeName,
    List<ModelElement> elements,
    List<ModelReference> references,
    List<Correspondence> correspondences,
    boolean truncated) {}
