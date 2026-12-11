package tools.vitruv.framework.remote.identityapi;

/**
 * A metamodel a user can claim knowledge of.
 *
 * @param name the lower-case package name
 * @param label the name with its first letter capitalized
 */
public record KnowledgeMetamodelRef(String name, String label) {}
