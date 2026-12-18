package tools.vitruv.framework.remote.hub.usecases.dtos;

/** Request body for adding a comment to an inconsistency. */
public record CreateInconsistencyCommentRequest(String author, String body) {}
