package tools.vitruv.framework.remote.coreapi.queries;

import java.util.UUID;

/**
 * The stored description of a VSUM.
 *
 * @param id the VSUM's id
 * @param name its name
 * @param description its description
 * @param metamodelName the name of the metamodel (VSUM provider) it was created from
 */
public record VsumSummary(UUID id, String name, String description, String metamodelName) {}
