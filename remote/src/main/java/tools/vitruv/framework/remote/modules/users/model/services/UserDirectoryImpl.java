package tools.vitruv.framework.remote.modules.users.model.services;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.vitruv.framework.remote.identityapi.UserDirectory;
import tools.vitruv.framework.remote.identityapi.UserRef;
import tools.vitruv.framework.remote.modules.users.model.entities.AppUser;
import tools.vitruv.framework.remote.modules.users.model.entities.AppUserRepo;

/** Answers {@link UserDirectory} from the user table. */
@Service
@RequiredArgsConstructor
public class UserDirectoryImpl implements UserDirectory {

  private final AppUserRepo appUserRepo;

  @Override
  public List<UserRef> allOrderedByUsername() {
    return appUserRepo.findAllByOrderByUsernameAsc().stream()
        .map(user -> new UserRef(user.getUsername(), user.getDisplayName()))
        .toList();
  }

  @Override
  public List<String> usernamesKnowing(String metamodelName) {
    return appUserRepo.findAllKnowingMetamodel(metamodelName).stream()
        .map(AppUser::getUsername)
        .toList();
  }
}
