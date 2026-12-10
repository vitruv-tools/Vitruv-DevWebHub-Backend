package tools.vitruv.framework.remote.coreapi.commands;

/**
 * The new name and description of a VSUM; both replace the stored values, also when null.
 *
 * @param name its new name
 * @param description its new description
 */
public record UpdateVsum(String name, String description) {}
