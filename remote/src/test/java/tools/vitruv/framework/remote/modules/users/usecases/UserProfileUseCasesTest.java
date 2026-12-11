package tools.vitruv.framework.remote.modules.users.usecases;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import tools.vitruv.framework.remote.identityapi.events.UserProfileChanged;
import tools.vitruv.framework.remote.modules.users.model.entities.AppUser;
import tools.vitruv.framework.remote.modules.users.model.entities.AppUserRepo;
import tools.vitruv.framework.remote.modules.users.model.services.KnowledgeMetamodelCatalog;
import tools.vitruv.framework.remote.modules.users.usecases.dtos.UpsertUserRequest;

class UserProfileUseCasesTest {

  private static final String ALICE = "alice";
  private static final String TOKEN = "secret-token";

  private AppUserRepo appUserRepo;
  private ApplicationEventPublisher eventPublisher;
  private UserProfileUseCases useCases;

  @BeforeEach
  void setUp() {
    appUserRepo = mock(AppUserRepo.class);
    eventPublisher = mock(ApplicationEventPublisher.class);
    useCases =
        new UserProfileUseCases(appUserRepo, mock(KnowledgeMetamodelCatalog.class), eventPublisher);
    when(appUserRepo.save(any(AppUser.class))).thenAnswer(call -> call.getArgument(0));
  }

  @Test
  void creatingAUserPublishesAProfileChange() {
    when(appUserRepo.findByUsernameIgnoreCase(ALICE)).thenReturn(Optional.empty());

    useCases.signIn(new UpsertUserRequest(ALICE, "Alice", null), null);

    verify(eventPublisher).publishEvent(new UserProfileChanged(ALICE));
  }

  @Test
  void signingInWithTheSameDisplayNamePublishesNothing() throws NoSuchAlgorithmException {
    when(appUserRepo.findByUsernameIgnoreCase(ALICE))
        .thenReturn(Optional.of(existingAlice("Alice")));

    useCases.signIn(new UpsertUserRequest(ALICE, "Alice", "new@example.org"), TOKEN);

    verify(eventPublisher, never()).publishEvent(any(Object.class));
  }

  @Test
  void changingTheDisplayNamePublishesAProfileChange() throws NoSuchAlgorithmException {
    when(appUserRepo.findByUsernameIgnoreCase(ALICE))
        .thenReturn(Optional.of(existingAlice("Alice")));

    useCases.signIn(new UpsertUserRequest(ALICE, "Alice Smith", null), TOKEN);

    verify(eventPublisher).publishEvent(new UserProfileChanged(ALICE));
  }

  private static AppUser existingAlice(String displayName) throws NoSuchAlgorithmException {
    AppUser user = new AppUser();
    user.setUsername(ALICE);
    user.setDisplayName(displayName);
    byte[] digest =
        MessageDigest.getInstance("SHA-256").digest(TOKEN.getBytes(StandardCharsets.UTF_8));
    user.setProfileTokenHash(HexFormat.of().formatHex(digest));
    return user;
  }
}
