package tools.vitruv.framework.remote.identityapi;

import java.util.List;

/** Read access to the users, implemented by identity. */
public interface UserDirectory {

  /** All users, sorted by username. */
  List<UserRef> allOrderedByUsername();

  /** Usernames of everyone who knows the metamodel, sorted by username. */
  List<String> usernamesKnowing(String metamodelName);
}
