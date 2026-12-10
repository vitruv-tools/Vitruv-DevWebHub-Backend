package tools.vitruv.framework.remote.coreapi.queries;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads the view snapshots saved for a VSUM after each update. */
public interface SnapshotQueries {

  /** Returns summaries of the VSUM's snapshots, newest first. */
  List<SnapshotSummary> summaries(UUID vsumId);

  /** Returns the VSUM's newest snapshot, or empty if it has none. */
  Optional<Snapshot> latest(UUID vsumId);
}
