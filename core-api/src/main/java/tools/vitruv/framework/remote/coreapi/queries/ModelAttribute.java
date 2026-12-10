package tools.vitruv.framework.remote.coreapi.queries;

/**
 * An attribute of a model element.
 *
 * @param name the attribute's name
 * @param type the name of its declared Ecore data type, e.g. {@code EString}
 * @param many whether it is multi-valued
 * @param value the value in Ecore's string form: a {@code String}, a {@code List<String>} if
 *     {@code many}; null if the attribute is unset
 */
public record ModelAttribute(String name, String type, boolean many, Object value) {}
