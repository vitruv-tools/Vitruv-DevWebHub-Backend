package tools.vitruv.framework.remote.coreapi.commands;

import java.util.List;
import java.util.UUID;
import tools.vitruv.framework.remote.coreapi.queries.VsumSummary;

/** Creates, lists, changes and deletes VSUMs, and gives their view types and selectors. */
public interface VsumCommands {

  /** Stores a new VSUM and returns it with its id. */
  VsumSummary create(CreateVsum vsum);

  /**
   * Replaces the name and description of a VSUM and returns it.
   *
   * @throws IllegalArgumentException if there is no VSUM with the given id
   */
  VsumSummary update(UUID vsumId, UpdateVsum update);

  /** Deletes a VSUM with its open views; does not fail if there is none with the given id. */
  void delete(UUID vsumId);

  /** Returns all stored VSUMs, in no defined order. */
  List<VsumSummary> list();

  /**
   * Returns the names of the view types of a VSUM, sorted.
   *
   * @throws java.util.NoSuchElementException if there is no VSUM with the given id
   */
  List<String> viewTypes(UUID vsumId);

  /**
   * Creates a selector for a view type of a VSUM and returns it as JSON: its {@code id} and the
   * {@code selectableObjects} as serialized by EMF.
   *
   * @throws java.util.NoSuchElementException if there is no VSUM with the given id
   * @throws IllegalArgumentException if the VSUM has no view type with the given name
   */
  String createSelector(UUID vsumId, String viewTypeName);
}
