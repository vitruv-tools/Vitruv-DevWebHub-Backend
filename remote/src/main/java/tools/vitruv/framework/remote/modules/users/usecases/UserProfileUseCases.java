package tools.vitruv.framework.remote.modules.users.usecases;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.framework.remote.identityapi.events.UserProfileChanged;
import tools.vitruv.framework.remote.modules.users.model.entities.AppUser;
import tools.vitruv.framework.remote.modules.users.model.entities.AppUserRepo;
import tools.vitruv.framework.remote.modules.users.model.entities.UserMetamodel;
import tools.vitruv.framework.remote.modules.users.model.services.KnowledgeMetamodelCatalog;
import tools.vitruv.framework.remote.modules.users.usecases.dtos.UpdateMetamodelsRequest;
import tools.vitruv.framework.remote.modules.users.usecases.dtos.UpsertUserRequest;
import tools.vitruv.framework.remote.modules.users.usecases.dtos.UserProfileResponse;

/** Use cases for user profiles: sign-in with profile tokens, listing, and metamodel selection. */
@Service
@RequiredArgsConstructor
public class UserProfileUseCases {

  public static final String PROFILE_TOKEN_HEADER = "X-Profile-Token";

  /** Shared local Hub login from the frontend (`demo` / `demo`). */
  static final String SHARED_DEMO_USERNAME = "demo";

  private static final SecureRandom RANDOM = new SecureRandom();

  private final AppUserRepo appUserRepo;
  private final KnowledgeMetamodelCatalog knowledgeMetamodelCatalog;
  private final ApplicationEventPublisher eventPublisher;

  /**
   * Creates a profile on first sign-in and returns a secret token. Later sign-ins must present that
   * token. A missing or wrong token does not reissue it or overwrite a normal profile. The shared
   * {@code demo} login is the exception: any browser that signs in as demo may reclaim the token,
   * because that account is a public local fallback, not a private identity.
   */
  @Transactional
  public UserProfileResponse signIn(UpsertUserRequest request, String presentedToken) {
    String username = requireUsername(request.username());
    Instant now = Instant.now();
    Optional<AppUser> existing = appUserRepo.findByUsernameIgnoreCase(username);
    if (existing.isEmpty()) {
      // Usernames and metamodel names share one namespace, so "@name" always means one thing.
      if (knowledgeMetamodelCatalog.canonicalName(username) != null) {
        throw new ResponseStatusException(
            HttpStatus.CONFLICT, "Username is reserved by a metamodel: " + username);
      }
      AppUser user = new AppUser();
      user.setUsername(username);
      user.setCreatedAt(now);
      return saveWithNewToken(user, request, username, now);
    }
    AppUser user = existing.get();
    if (tokenMatches(user, presentedToken)) {
      return toResponse(saveSignIn(user, request, username, now), presentedToken);
    }
    if (isSharedDemo(username)) {
      return saveWithNewToken(user, request, username, now);
    }
    throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Profile token is required");
  }

  private UserProfileResponse saveWithNewToken(
      AppUser user, UpsertUserRequest request, String username, Instant now) {
    String issued = newToken();
    user.setProfileTokenHash(hash(issued));
    return toResponse(saveSignIn(user, request, username, now), issued);
  }

  /** Saves the sign-in and announces the change only if the user is new or their label changed. */
  private AppUser saveSignIn(
      AppUser user, UpsertUserRequest request, String username, Instant now) {
    boolean labelChanged = applySignInFields(user, request, username, now);
    AppUser saved = appUserRepo.save(user);
    if (labelChanged) {
      eventPublisher.publishEvent(new UserProfileChanged(saved.getUsername()));
    }
    return saved;
  }

  private static boolean isSharedDemo(String username) {
    return SHARED_DEMO_USERNAME.equalsIgnoreCase(username);
  }

  /**
   * Returns whether the profile changed for other modules: true for a new user (no display name
   * yet) or when the display name changed. Email and login time do not affect tags.
   */
  private static boolean applySignInFields(
      AppUser user, UpsertUserRequest request, String username, Instant now) {
    final String previousDisplayName = user.getDisplayName();
    String newDisplayName = displayName(request.displayName(), username);
    user.setDisplayName(newDisplayName);
    user.setEmail(blankToNull(request.email()));
    user.setLastLoginAt(now);
    return !newDisplayName.equals(previousDisplayName);
  }

  /** Directory of display names. Email and metamodel selections stay off this list. */
  @Transactional(readOnly = true)
  public List<UserProfileResponse> list() {
    return appUserRepo.findAllByOrderByUsernameAsc().stream()
        .map(this::toDirectoryResponse)
        .toList();
  }

  /** Returns the full profile of the given user if the presented token matches. */
  @Transactional(readOnly = true)
  public UserProfileResponse get(String username, String presentedToken) {
    AppUser user = getOrThrow(username);
    requireToken(user, presentedToken);
    return toResponse(user, null);
  }

  /**
   * Replaces the user's known metamodels with the given catalog names if the presented token
   * matches; unknown names are rejected.
   */
  @Transactional
  public UserProfileResponse updateMetamodels(
      String username, UpdateMetamodelsRequest request, String presentedToken) {
    AppUser user = getOrThrow(username);
    requireToken(user, presentedToken);
    List<String> canonical = new ArrayList<>();
    LinkedHashSet<String> seen = new LinkedHashSet<>();
    List<String> requested = request.metamodels() == null ? List.of() : request.metamodels();
    for (String name : requested) {
      String canonicalName = knowledgeMetamodelCatalog.canonicalName(name);
      if (canonicalName == null) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown metamodel: " + name);
      }
      if (seen.add(canonicalName)) {
        canonical.add(canonicalName);
      }
    }

    // Keep rows that are still selected. Clearing and reinserting the same name
    // inserts before the old row is deleted and hits the unique constraint.
    List<UserMetamodel> current = user.getMetamodels();
    current.removeIf(row -> !seen.contains(row.getMetamodelName()));
    LinkedHashSet<String> kept = new LinkedHashSet<>();
    for (UserMetamodel row : current) {
      kept.add(row.getMetamodelName());
    }
    for (String name : canonical) {
      if (kept.contains(name)) {
        continue;
      }
      UserMetamodel row = new UserMetamodel();
      row.setUser(user);
      row.setMetamodelName(name);
      current.add(row);
    }
    return toResponse(appUserRepo.save(user), null);
  }

  private AppUser getOrThrow(String username) {
    return appUserRepo
        .findByUsernameIgnoreCase(requireUsername(username))
        .orElseThrow(
            () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found: " + username));
  }

  private static void requireToken(AppUser user, String presentedToken) {
    if (!tokenMatches(user, presentedToken)) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Profile token is required");
    }
  }

  private static boolean tokenMatches(AppUser user, String presentedToken) {
    if (user.getProfileTokenHash() == null || presentedToken == null || presentedToken.isBlank()) {
      return false;
    }
    byte[] expected = user.getProfileTokenHash().getBytes(StandardCharsets.UTF_8);
    byte[] actual = hash(presentedToken).getBytes(StandardCharsets.UTF_8);
    return MessageDigest.isEqual(expected, actual);
  }

  private static String newToken() {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    return HexFormat.of().formatHex(bytes);
  }

  private static String hash(String token) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }

  private static String requireUsername(String username) {
    if (username == null || username.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Username is required");
    }
    return username.trim();
  }

  private static String displayName(String displayName, String username) {
    if (displayName == null || displayName.isBlank()) {
      return username;
    }
    return displayName.trim();
  }

  private static String blankToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  private UserProfileResponse toDirectoryResponse(AppUser user) {
    return new UserProfileResponse(
        user.getId(),
        user.getUsername(),
        user.getDisplayName(),
        null,
        user.getCreatedAt(),
        user.getLastLoginAt(),
        List.of(),
        null);
  }

  private UserProfileResponse toResponse(AppUser user, String profileToken) {
    List<String> metamodels =
        user.getMetamodels().stream().map(UserMetamodel::getMetamodelName).sorted().toList();
    return new UserProfileResponse(
        user.getId(),
        user.getUsername(),
        user.getDisplayName(),
        user.getEmail(),
        user.getCreatedAt(),
        user.getLastLoginAt(),
        metamodels,
        profileToken);
  }
}
