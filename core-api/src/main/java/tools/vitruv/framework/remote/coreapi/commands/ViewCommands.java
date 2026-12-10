package tools.vitruv.framework.remote.coreapi.commands;

import java.util.UUID;

/**
 * Opens views on a VSUM, commits changes made in them, propagates these changes and closes them.
 * Resource sets and changes are JSON as serialized by EMF. Refusals because of an open
 * inconsistency or a busy VSUM are runtime exceptions that carry the HTTP status 409, a full
 * propagation queue one with 503.
 */
public interface ViewCommands {

  /**
   * Opens a view on the selected objects and returns it as JSON: its {@code id} and its {@code
   * resourceSet}. Uses up the selector and closes earlier views of the same VSUM.
   *
   * @throws IllegalArgumentException if there is no selector with the given id or no object is
   *     selected
   */
  String open(OpenView view);

  /**
   * Commits a changed resource set to a view and returns the resulting change as JSON, or {@code
   * []} if nothing changed.
   *
   * @throws IllegalArgumentException if there is no view with the given id
   */
  String commit(UUID viewId, String resourceSetJson);

  /**
   * Updates a view from its VSUM, stores a snapshot of it and returns its resource set as JSON.
   *
   * @throws IllegalArgumentException if there is no view with the given id
   */
  String refresh(UUID viewId);

  /**
   * Starts propagating a view's changes in the background and returns the id of the task. A given
   * resource set is committed first, on the same thread.
   *
   * @param resourceSetJson the resource set to commit first; {@code null} or blank for none
   * @throws IllegalArgumentException if there is no view with the given id
   */
  UUID startUpdate(UUID viewId, String resourceSetJson);

  /** Closes a view; does not fail if there is none with the given id. */
  void close(UUID viewId);
}
