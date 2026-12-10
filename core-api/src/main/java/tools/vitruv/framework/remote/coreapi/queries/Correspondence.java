package tools.vitruv.framework.remote.coreapi.queries;

/**
 * A Vitruvius correspondence between two collected elements.
 *
 * @param sourceId the element whose correspondences were read
 * @param targetId the corresponding element
 * @param sourceLabel the source's label
 * @param targetLabel the target's label
 */
public record Correspondence(
    String sourceId, String targetId, String sourceLabel, String targetLabel) {}
