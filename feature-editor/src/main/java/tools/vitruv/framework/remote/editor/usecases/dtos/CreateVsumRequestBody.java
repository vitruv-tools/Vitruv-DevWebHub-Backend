package tools.vitruv.framework.remote.editor.usecases.dtos;

/** Request body for creating a VSUM. */
public record CreateVsumRequestBody(String metamodelName, String name, String description) {}
