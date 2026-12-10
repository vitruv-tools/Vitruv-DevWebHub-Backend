package tools.vitruv.framework.remote.coreapi.queries;

/**
 * A reference from one collected element to another.
 *
 * @param sourceId the referring element
 * @param targetId the referenced element
 * @param name the reference's name
 * @param containment whether it is a containment reference
 */
public record ModelReference(String sourceId, String targetId, String name, boolean containment) {}
