package tools.vitruv.framework.remote.coreapi.commands;

/**
 * A VSUM to create.
 *
 * @param metamodelName the name of the metamodel (VSUM provider) to create it from
 * @param name its name
 * @param description its description
 */
public record CreateVsum(String metamodelName, String name, String description) {}
