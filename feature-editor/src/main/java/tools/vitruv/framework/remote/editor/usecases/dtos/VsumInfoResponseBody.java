package tools.vitruv.framework.remote.editor.usecases.dtos;

import java.util.UUID;

/** Metadata of a VSUM. */
public record VsumInfoResponseBody(
    UUID id, String metamodelName, String name, String description) {}
