# Feature Specification: User Profiles, Profile Tokens and Known Metamodels

**Feature Branch**: `007-user-profiles` (none created)

**Created**: 2026-11-23

**Status**: Extracted (as-built)

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. All HTTP paths are served below the context path `/api` (`remote/src/main/resources/application.yaml:4`).

> **Revised 2026-11-24** after an independent review against the code at 06856f2: corrected the US2 rationale (other users' selections are not exposed), narrowed overstated test claims, and added metamodel-name normalisation, check order, error format and the missing discrepancies.

> **Updated 2026-12-01** to backend main fa9c47f: added the 409 for usernames equal to a metamodel name, the exposure of model knowledge through metamodel tags in comments (feature 006) and the mention-cache refresh on sign-in, with the decisions of 2026-12-01 noted where main differs.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Sign in with a username and keep a profile token (Priority: P1)

A person opens the web app and signs in with a username (plus optional display name and email). On first sign-in the server creates the profile and issues a secret profile token, which the browser keeps and sends with later requests for that profile. A later sign-in with the same token updates display name, email and last-login time.

**Why this priority**: Gives users a stable identity for the Hub and for metamodel knowledge.

**Independent Test**: Sign in a new user, read the profile with and without the token, and sign in again with the token.

**Acceptance Scenarios**:

1. **Given** an unknown username, **When** the client signs in, **Then** a profile is created and the response contains a new `profileToken`. *(covered: `UserProfileControllerTest.signInIssuesATokenThenRequiresItToUpdateAndRead`)*
2. **Given** a profile, **When** the client reads it without token, **Then** HTTP 401 is returned; with the correct token the full profile including email is returned. *(covered: same test)*
3. **Given** a profile, **When** the client signs in again with the correct token and a new display name, **Then** the display name is updated and the same token is echoed. *(covered: same test)*
4. **Given** an existing profile, **When** someone signs in without token or with a wrong token, **Then** HTTP 401 is returned and the profile is unchanged. *(covered: `UserProfileControllerTest.signInDoesNotResetAnExistingProfileWithoutTheCurrentToken`)*
5. **Given** the shared demo account `demo` (matched case-insensitively), **When** someone signs in without the current token (no token or a wrong one), **Then** a new token is issued, the old one stops working, and the new one grants access. *(covered: `UserProfileControllerTest.sharedDemoSignInReclaimsTheTokenWhenTheBrowserHasNone`)*
6. **Given** a missing or blank username, **When** the client signs in, **Then** HTTP 400 `Username is required` is returned. *(not covered by tests)*
7. *Added in main fa9c47f.* **Given** an unknown username that equals a knowledge-catalog metamodel name in any letter case (e.g. `Model`), **When** the client signs in, **Then** HTTP 409 `Username is reserved by a metamodel: <username>` is returned and no profile is created (`modules/users/usecases/UserProfileUseCases.java:53-59`, main fa9c47f). Existing profiles are not checked. *(covered: `CommentMentionsControllerTest.aMetamodelNameCannotBecomeAUsername`, `CommentMentionsControllerTest.java:123-130`, main fa9c47f; the message is not asserted)* [Decided 2026-12-01: no username is reserved; metamodel tags use `#` (joint 001 FR-020, joint 004 FR-030).] — main differs.

---

### User Story 2 - Declare which metamodels I know (Priority: P2)

A signed-in user selects the metamodels (Ecore packages such as `amalthea`, `ascet`, `model`) they are familiar with, so that the Hub can show the signed-in user which inconsistencies involve metamodels they know. At 06856f2 other users' selections were not exposed: the user list returns empty `metamodels`, and reading a profile requires that user's own token (`modules/users/usecases/UserProfileUseCases.java:104-109,209-220`). Since main fa9c47f a comment can tag a metamodel, and every comment response lists the usernames of everyone who selected it (feature 006 FR-008), so any client can learn who knows a metamodel (`modules/users/model/services/MentionService.java:216-221`, main fa9c47f). This also lets a comment address the experts of a metamodel; there is still no automatic routing or notification. [Decided 2026-12-01: what a metamodel tag shows of its recipients follows an installation setting `names` (default), `count` or `none`; the name search never returns model knowledge (joint 004 FR-030, joint 001 FR-024).] — main differs: always names.

**Why this priority**: Supports matching inconsistencies to the user's own knowledge; not needed for modelling.

**Independent Test**: List available metamodels, then replace the user's selection with valid, duplicate and invalid names.

**Acceptance Scenarios**:

1. **Given** provider folders with `.ecore` files, **When** the client lists knowledge metamodels, **Then** each distinct Ecore package name (lower case) is returned once with a capitalized label, providers in alphabetical folder order. *(partly covered: `KnowledgeMetamodelCatalogTest.listsIndividualPackagesNotProviderFolders` calls the package-private `listAvailable(Path)` on a fixture with neither duplicates nor upper-case names, so de-duplication and lower-casing are not exercised; `…readsPackageNameFromEcore` covers name and label; the endpoint is not tested, `KnowledgeMetamodelCatalogTest.java:17-38`)*
2. **Given** a valid token, **When** the client sets `["model","model","model2"]`, **Then** the stored selection is `["model","model2"]` (deduplicated, sorted). *(partly covered: `UserProfileControllerTest.metamodelUpdatesReplaceDedupeRejectAndClear`; the input is already in order, so sorting is not exercised, `UserProfileControllerTest.java:122-127`)*
3. **Given** a selection containing an unknown name, **When** the client updates, **Then** HTTP 400 `Unknown metamodel: <name>` is returned and the previous selection stays unchanged. *(partly covered: same test asserts status 400 and the unchanged selection; the message and a mix of known and unknown names are not tested, `UserProfileControllerTest.java:136-143`)*
4. **Given** no or a wrong token, **When** the client updates metamodels, **Then** HTTP 401 is returned. *(covered: same test)*
5. **Given** an empty list, **When** the client updates, **Then** the selection is cleared. *(covered: same test)*
6. **Given** a valid token, **When** the client sends a name in another case or with surrounding spaces (e.g. `" Model "`), **Then** it is stored as the lower-case catalog name; **When** `metamodels` is missing or null, **Then** the selection is cleared; **When** the list contains `null`, **Then** HTTP 400 `Unknown metamodel: null` is returned. (`modules/users/model/services/KnowledgeMetamodelCatalog.java:60-70`, `modules/users/usecases/UserProfileUseCases.java:121-126`) *(not covered by tests)*

---

### User Story 3 - See who else uses the Hub (Priority: P3)

Anyone can list all users with username, display name, creation and last-login time; emails, metamodel selections and tokens are not exposed in the list. [Decided 2026-12-01: no list of all users; signed-in users get a name search `GET /api/v1/users?query=<text>` returning at most 10 matches with username and display name only, for `@` autocomplete (joint 001 FR-024).] — main differs: unauthenticated full list.

**Why this priority**: Directory for collaboration; low risk.

**Independent Test**: Create a profile and list users.

**Acceptance Scenarios**:

1. **Given** a profile with email and metamodels, **When** the client lists users, **Then** the entry has `email: null`, `metamodels: []` and `profileToken: null`, ordered by username. *(partly covered: `UserProfileControllerTest.signInIssuesATokenThenRequiresItToUpdateAndRead` lists a single user without metamodel selections, so hiding selections and the ordering are not exercised, `UserProfileControllerTest.java:45,63-68`)*

---

### Edge Cases

- A user who loses the token can never sign in again under that username; there is no recovery or reset (except for `demo`). [NEEDS CLARIFICATION: `VitruviusServer-openapi.yaml:511` says "Sign-in replaces the token when the caller does not send the current one, so a returning user can sign in again"; code (`modules/users/usecases/UserProfileUseCases.java:58-66`) and test `signInDoesNotResetAnExistingProfileWithoutTheCurrentToken` only allow that for `demo`.]
- There are no passwords. [NEEDS CLARIFICATION: `HUB-E2E-DEMO.md:11-16` lists accounts with passwords (`demo`/`demo`, a second user with a password); no password field exists in `modules/users/usecases/dtos/UpsertUserRequest.java:3-7` or `modules/users/model/entities/AppUser.java:21-45`. Possibly handled only in the frontend.]
- Anyone can take over the `demo` profile (and lock out the previous holder) by signing in as `demo`, in any letter case, without a token or with any wrong token. (`modules/users/usecases/UserProfileUseCases.java:59-65,81-83`)
- Reading or updating a profile looks the user up before checking the token: an unknown username yields 404 even without a token, and a blank username in the path yields 400 `Username is required`. (`modules/users/usecases/UserProfileUseCases.java:106-107,117-118,152-155,188-191`)
- Profiles without a stored token hash (e.g. rows created before tokens existed) can never sign in again, except `demo`. (`modules/users/usecases/UserProfileUseCases.java:63-66,163-166`)
- The `username` unique constraint is case-sensitive, while lookup is case-insensitive. Concurrent first sign-ins of `Ada` and `ada` could create two rows, after which the lookup would fail. Username, display name and email are VARCHAR(255) by JPA default. (`modules/users/model/entities/AppUser.java:28-33`, `modules/users/model/entities/AppUserRepo.java:9`; derived from code, not tested) Unchanged in main fa9c47f (`modules/users/model/entities/AppUser.java:27-28`, main fa9c47f); comment tags assume case-insensitive uniqueness, so of two such rows only the first in username order can be tagged (feature 006). [Decided 2026-12-01: usernames are unique regardless of case, enforced by the database (joint 001 FR-025).] — main differs.
- Since main fa9c47f, a sign-in that creates a user or changes the display name refreshes the comment-tag cache after the commit; email and login time do not. (`modules/users/usecases/UserProfileUseCases.java:82-109`, `modules/users/model/services/MentionService.java:81-93`, main fa9c47f; covered: `UserProfileUseCasesTest`, main fa9c47f)
- Since main fa9c47f, the 409 for a reserved username is checked only when a profile is created: a profile created earlier, or before the metamodel appeared, keeps its name and then hides the metamodel from tags (feature 006). (`modules/users/usecases/UserProfileUseCases.java:53-59`, main fa9c47f)
- Route ordering: `GET /api/v1/users/knowledge-metamodels` takes precedence over `GET /api/v1/users/{username}`, so a user named `knowledge-metamodels` cannot be read with that exact path. Path matching is case-sensitive while lookup is not, so another letter case (e.g. `Knowledge-Metamodels`) reaches the user. (`modules/users/controller/UserProfileController.java:47-58`, `modules/users/model/entities/AppUserRepo.java:9`; derived from code, not tested)
- Error bodies are the bare reason text, not JSON; a missing or unreadable JSON body yields 400 with the exception message. (`config/GlobalExceptionHandler.java:29-41`)
- Usernames are trimmed and matched case-insensitively; the stored spelling is the one from the first sign-in. (`modules/users/usecases/UserProfileUseCases.java:49-51,188-193`)
- On sign-in with a valid token an omitted email is set to null (email is overwritten on every sign-in). (`modules/users/usecases/UserProfileUseCases.java:85-94`)
- Tokens do not expire. Only a SHA-256 hash of the token is stored; comparison is constant-time. (`modules/users/usecases/UserProfileUseCases.java:163-186`)
- The profile token protects only the profile endpoints. No other endpoint (VSUMs, views, tasks, Hub, comments) checks a token or identity; there is no security filter in the application. [NEEDS CLARIFICATION: intended scope of authentication; `modules/users/controller/UserProfileController.java:20-25` documents tokens for profiles only; `config/CorsConfig.java:36-43` already allows an `Authorization` header that nothing reads.]
- Knowledge metamodel names come from the first `<ecore:EPackage … name="…">` in each `.ecore` file (regex, lower-cased); results are cached per folder until file names, sizes or modification times change. (`modules/users/model/services/KnowledgeMetamodelCatalog.java:30-32,91-148`)

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST create a profile on first sign-in for a non-blank username and return a newly generated 32-byte random token (hex) once. (`modules/users/usecases/UserProfileUseCases.java:47-57,69-79,172-176`) Since main fa9c47f except for usernames equal to a metamodel name (FR-010).
- **FR-002**: System MUST store only the SHA-256 hash of the token. (`modules/users/usecases/UserProfileUseCases.java:76,178-186`, `modules/users/model/entities/AppUser.java:40-41`)
- **FR-003**: On sign-in of an existing user with a matching token, System MUST update display name (default: username), email (blank → null) and last-login time and echo the token. (`modules/users/usecases/UserProfileUseCases.java:59-62,85-94`)
- **FR-004**: On sign-in of an existing user without a matching token, System MUST reject with HTTP 401, except for username `demo`, for which it MUST issue a new token. (`modules/users/usecases/UserProfileUseCases.java:63-66,81-83`)
- **FR-005**: System MUST require the matching `X-Profile-Token` header to read a profile or update its metamodels (else HTTP 401) and return HTTP 404 for unknown usernames; the 404 check comes first. (`modules/users/usecases/UserProfileUseCases.java:104-118,152-161`)
- **FR-006**: System MUST list all users ordered by username without email, metamodels and token. (`modules/users/usecases/UserProfileUseCases.java:99-102,209-220`) [Decided 2026-12-01: replaced by a name search for signed-in users (joint 001 FR-024).] — main differs.
- **FR-007**: System MUST list available knowledge metamodels as distinct lower-case Ecore package names with capitalized labels, collected from `ecore-models` of all provider folders. (`modules/users/model/services/KnowledgeMetamodelCatalog.java:43-45,72-105`)
- **FR-008**: System MUST replace a user's metamodel selection with the canonical, deduplicated list (names trimmed and lower-cased, then matched against the catalog; a missing or null `metamodels` counts as empty), reject unknown names with HTTP 400 before changing anything, and return the selection sorted. (`modules/users/usecases/UserProfileUseCases.java:111-150,222-226`, `modules/users/model/services/KnowledgeMetamodelCatalog.java:60-70`)
- **FR-009**: System MUST accept the `X-Profile-Token` header in cross-origin requests from the configured development origins. (`config/CorsConfig.java:27-53`)
- **FR-010**: *Added in main fa9c47f.* System MUST refuse to create a profile whose trimmed username equals a knowledge-catalog metamodel name, ignoring case, with HTTP 409 `Username is reserved by a metamodel: <username>`, so that a comment tag names one thing only. (`modules/users/usecases/UserProfileUseCases.java:53-59`, `modules/users/model/services/KnowledgeMetamodelCatalog.java:85-95`, main fa9c47f) [Decided 2026-12-01: no username is reserved; metamodels are tagged with `#` (joint 001 FR-020, joint 004 FR-030).] — main differs.

### Key Entities *(include if feature involves data)*

- **User profile** (table `users`): id, unique username, display name, email, created at, last login at, token hash, known metamodels. (`modules/users/model/entities/AppUser.java:21-45`)
- **Known metamodel** (table `user-metamodels`): link user ↔ Ecore package name, unique per user. (`modules/users/model/entities/UserMetamodel.java:16-31`)
- **Knowledge metamodel**: `{name, label}` derived from provider Ecore files, not stored. (`modules/users/model/services/KnowledgeMetamodelCatalog.java:40-41`)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A profile read or metamodel update without a token, or with a wrong or replaced token, returns 401 (tested in `UserProfileControllerTest.java:47-48,99-100,117-120,152-156`).
- **SC-002**: Tokens have 256 bits of randomness (32 random bytes, `modules/users/usecases/UserProfileUseCases.java:172-176`).
- **SC-003**: For the unit-test fixture (a temporary folder with providers `AmaltheaAscet` and `SystemRootVsum`), the knowledge metamodels are exactly `amalthea`, `ascet`, `model` in this order (`KnowledgeMetamodelCatalogTest.java:28-37`). The repository's test catalog `remote/src/test/resources/vsum-providers` holds `model` and `model2` instead.
- **SC-004**: DRAFT – A user who lost the token can regain access through a documented recovery path. (not met as-built: no recovery exists except for `demo`, see Edge Cases)

## Assumptions

- The browser stores the token (e.g. local storage); the server has no session or cookie.
- The user module is meant for a trusted research/demo environment (shared `demo` account; CORS allows port 5173 on localhost, `192.168.*.*`, `10.*.*.*` and `172.*.*.*`, which also covers public 172.x addresses outside the private 172.16–172.31 range, `config/CorsConfig.java:29-35`). CORS restricts browsers only, not other clients.

## API Contract (as built)

| Method | Path | Request | Response | Status codes | Source |
|---|---|---|---|---|---|
| POST | `/api/v1/users/session` | JSON `{username, displayName?, email?}`; header `X-Profile-Token` optional | `{id, username, displayName, email, createdAt, lastLoginAt, metamodels[], profileToken}` | 200; 400 blank username; 401 token mismatch; 409 username reserved by a metamodel (main fa9c47f, FR-010) | `modules/users/controller/UserProfileController.java:34-40` |
| GET | `/api/v1/users` | – | `[{id, username, displayName, email:null, createdAt, lastLoginAt, metamodels:[], profileToken:null}]` | 200 | `modules/users/controller/UserProfileController.java:42-45` |
| GET | `/api/v1/users/knowledge-metamodels` | – | `[{name, label}]` | 200 | `modules/users/controller/UserProfileController.java:47-50` |
| GET | `/api/v1/users/{username}` | header `X-Profile-Token` | profile (token null) | 200; 401; 404 | `modules/users/controller/UserProfileController.java:52-58` |
| PUT | `/api/v1/users/{username}/metamodels` | header `X-Profile-Token`; JSON `{metamodels:[...]}` | profile (token null) | 200; 400 unknown metamodel; 401; 404 | `modules/users/controller/UserProfileController.java:60-67` |

**Discrepancies with `VitruviusServer-openapi.yaml` and docs**:

- Sign-in description in OpenAPI (`VitruviusServer-openapi.yaml:511`) contradicts the code for every user except `demo` (see Edge Cases).
- OpenAPI declares `username` required (`VitruviusServer-openapi.yaml:931`) but documents no 400 response for sign-in; the code returns 400 for a blank username.
- `HUB-E2E-DEMO.md:11-16` describes password accounts; the backend has no passwords.
- `HUB-E2E-DEMO.md:16,64` asks to "sign up" a second user; there is no sign-up endpoint, the first sign-in creates the profile (`modules/users/usecases/UserProfileUseCases.java:51-57`).
- OpenAPI documents no 409 for sign-in (`VitruviusServer-openapi.yaml:508-529`, main fa9c47f), although main fa9c47f returns it for usernames equal to a metamodel name (FR-010).
- OpenAPI says `email` is "Omitted from GET /api/v1/users" (`VitruviusServer-openapi.yaml:973`); the code returns the field with value `null` (`modules/users/usecases/UserProfileUseCases.java:214`).
