# Feature Specification: Inconsistency Comments (Conversation Thread)

**Feature Branch**: `006-inconsistency-comments` (none created)

**Created**: 2026-11-23

**Status**: Extracted (as-built)

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. All HTTP paths are served below the context path `/api` (`remote/src/main/resources/application.yaml:4`).

> **Revised 2026-11-24** after an independent review against the code at 06856f2: narrowed overstated test claims, fixed the author length limit, withdrew FR-006 (not as-built), and added the exact resolution-comment format, check order and error format.

> **Updated 2026-12-01** to backend main fa9c47f: added comment tags (User Story 3, FR-007 to FR-009, entity, `mentions` in the API) and the transactional save of resolution and comment, with the decisions of 2026-12-01 noted where main differs.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Discuss an inconsistency with colleagues (Priority: P1)

Team members who look at the same inconsistency in the Hub write comments to agree on the right answer. Every member sees the full thread in chronological order, regardless of browser or device, because comments are stored on the server.

**Why this priority**: Collaborative resolution is the reason the Hub persists inconsistencies.

**Independent Test**: Add a comment to an inconsistency and read the thread.

**Acceptance Scenarios**:

1. **Given** an inconsistency, **When** a client posts `{author, body}`, **Then** HTTP 201 returns the stored comment with id, inconsistency id, author, body and creation time. *(partly covered: `InconsistencyCatalogIntegrationTest.listFiltersByStateAndSupportsCommentsAndViewUpdates` asserts status, `author` and `body`, `InconsistencyCatalogIntegrationTest.java:62-64`; `InconsistencyParkResolveIntegrationTest.parkResolveAndCommentRoundTrip` asserts the status only, `InconsistencyParkResolveIntegrationTest.java:81-86`; `id`, `inconsistencyId` and `createdAt` are not asserted)* Since main fa9c47f the response also contains `mentions` (User Story 3).
2. **Given** comments exist, **When** a client lists the thread, **Then** all comments of that inconsistency are returned oldest first. *(partly covered: same tests list a single comment and assert its `body` only, so the order is not exercised, `InconsistencyCatalogIntegrationTest.java:66-69`, `InconsistencyParkResolveIntegrationTest.java:88-91`)*
3. **Given** no author or a blank author, **When** a client posts a comment, **Then** the author is stored as `anonymous`. *(not covered by tests)*
4. **Given** an existing inconsistency and a JSON request whose `body` field is missing or blank, **When** a client posts, **Then** HTTP 400 `Comment body is required` is returned. *(not covered by tests)*
5. **Given** an unknown inconsistency id, **When** a client lists or posts comments, **Then** HTTP 404 is returned; for posts this is checked before the body (`modules/vsums/usecases/InconsistencyUseCases.java:149-152`). *(not covered by tests)*

---

### User Story 2 - See the resolution in the thread (Priority: P2)

When a resolution is recorded (feature 005), the thread automatically gets a comment by the resolver summarizing the selected choice and the resolution message.

**Why this priority**: Keeps the decision visible next to the discussion.

**Independent Test**: Record a resolution and list the comments.

**Acceptance Scenarios**:

1. **Given** an inconsistency, **When** a resolution `{resolvedBy, choice, comment}` is recorded, **Then** a comment authored by the trimmed `resolvedBy` is appended, in any state of the inconsistency. Its body is `Resolved this inconsistency.\nResolver: <resolvedBy>\nSelected choice: <choice>`, followed by `\nResolution message: <comment>` only for a non-blank comment, with no trailing newline (`modules/vsums/usecases/InconsistencyUseCases.java:183-204`). *(not covered by tests; the resolution call is covered by `InconsistencyCatalogIntegrationTest` without asserting the comment)* Since main fa9c47f the comment is saved in the same transaction as the resolution, and tags anywhere in the generated body (resolver, choice and message) are stored with it (`modules/vsums/usecases/InconsistencyUseCases.java:319,337-346`, main fa9c47f). *(tags in the message covered: `CommentMentionsControllerTest.resolutionCommentsStoreTagsFromTheResolutionMessage`, `CommentMentionsControllerTest.java:103-121`, main fa9c47f)*

---

### User Story 3 - Tag users and metamodel experts in a comment (Priority: P2)

*Added in main fa9c47f (issue #4).* A team member writes `@name` in a comment to address a colleague, or `@metamodel` to address everyone who declared knowledge of that metamodel (feature 007). The server finds the tags when the comment is saved and returns, with every comment, whom each tag reaches.

**Why this priority**: Brings the right experts into the discussion of an inconsistency.

**Independent Test**: Sign in two users, let one select a metamodel, post a comment with a user tag and a metamodel tag, and list the thread.

**Acceptance Scenarios**:

1. **Given** users `ada` (knows `model`) and `grace`, **When** a client posts a body containing `@grace`, `@Model`, the email address `ada@model.example` and `@nobody`, **Then** HTTP 201 returns exactly two `mentions` in order of first appearance: `{kind: USER, name: grace, label: <display name>, users: [grace]}` and `{kind: METAMODEL, name: model, users: [ada]}`; the email address and the unknown name are no tags. *(covered: `CommentMentionsControllerTest.commentsStoreUserAndMetamodelTagsAndExpandMetamodelsToUsers`, `CommentMentionsControllerTest.java:48-74`, main fa9c47f)*
2. **Given** a comment without tags, **When** it is posted or listed, **Then** `mentions` is empty. *(covered: same test, `CommentMentionsControllerTest.java:76-89`, main fa9c47f)*
3. **Given** a stored metamodel tag, **When** another user later selects that metamodel, **Then** the next listing includes that user in `users`. *(covered: same test, `CommentMentionsControllerTest.java:91-99`, main fa9c47f)*

[Decided 2026-12-01: `@` tags users and `#` tags metamodels; the recipients of a metamodel tag are saved at posting time and returned together with the current ones (`usersAtPosting`, `usersNow`); how recipients are shown follows an installation setting (`names` by default, `count` or `none`); tags send no notification (joint 004 FR-030).] — main differs: one `@` namespace for users and metamodels, recipients only computed at read time, always shown as names.

---

### Edge Cases

- Comments can be added in every state (OPEN, RESOLVED, FAILED). (`modules/vsums/usecases/InconsistencyUseCases.java:148-162`)
- Author and body are trimmed. The body is stored as unbounded text. The author column has no length, so the JPA default VARCHAR(255) applies; this also holds for `resolvedBy`, which becomes the author of resolution comments. Longer authors probably fail at insert and yield 400 through the generic exception handler. (`modules/vsums/usecases/InconsistencyUseCases.java:153-159`, `modules/vsums/model/entities/InconsistencyComment.java:25,27-28`, `modules/vsums/model/entities/OpenInconsistency.java:56`, `config/GlobalExceptionHandler.java:36-41`; derived from code, not tested)
- The resolution comment starts with `Resolved this inconsistency.` even when the inconsistency is still OPEN or is FAILED, because a resolution can be recorded in any state (feature 005). (`modules/vsums/usecases/InconsistencyUseCases.java:171-207`)
- Comments with the same `createdAt` have no defined order; the whole thread is returned without pagination. (`modules/vsums/model/entities/InconsistencyCommentRepo.java:10`, `modules/vsums/usecases/InconsistencyUseCases.java:141-146`)
- A missing or unreadable request body yields 400 with a framework message instead of `Comment body is required`, a malformed `{id}` yields 400 instead of 404, and error bodies are the bare reason text, not JSON. (`modules/vsums/controller/InconsistencyController.java:87-94`, `config/GlobalExceptionHandler.java:29-41`)
- At 06856f2 the resolution and its comment were saved in two separate repository calls without a surrounding transaction, so a failed second save left the resolution without its comment (`modules/vsums/usecases/InconsistencyUseCases.java:190,204`). Since main fa9c47f `addComment` and `recordResolution` are transactional: a comment is saved with its tags, and a resolution with its comment, or nothing is saved (`modules/vsums/usecases/InconsistencyUseCases.java:249,319`, main fa9c47f; derived from code, not tested).
- The author is free text supplied by the client and not linked to a user profile; anyone can post under any name. [NEEDS CLARIFICATION: should comments be bound to the signed-in user (feature 007)? Code: `modules/vsums/usecases/dtos/CreateInconsistencyCommentRequest.java:3-7` takes `author` from the body; `HUB-E2E-DEMO.md:61-68` presents comments as coming from signed-in users `demo`/`tejas`.]
- Comments cannot be edited or deleted; there is no endpoint for it.
- Comments reference the inconsistency only by id, without a database foreign key; they are not removed when anything else is deleted. (`modules/vsums/model/entities/InconsistencyComment.java:23`)
- Recording several resolutions appends several resolution comments.
- Tag syntax (main fa9c47f): a tag is `@` followed by an existing username or knowledge-catalog metamodel name, matched case-insensitively; the longest name wins (`@ada.lovelace` is not `@ada`). The `@` must not follow a letter, digit, `_`, `@`, `.`, `+`, `%` or `-`, so email addresses are ignored, and the name must end the token, although trailing sentence punctuation is allowed. Unknown names are ignored silently; repeated tags are stored once. (`modules/users/model/services/MentionService.java:49-52,99-117,172-214`, main fa9c47f; covered by `MentionServiceTest`, main fa9c47f)
- Tags are found only when a comment is saved: a user who signs up later is not tagged in older comments. A stored tag keeps the canonical username or metamodel name. (`modules/vsums/usecases/InconsistencyUseCases.java:263-298`, main fa9c47f)
- A username and a metamodel with the same name: the user wins, so the metamodel cannot be tagged. New usernames equal to a metamodel name are refused (feature 007), so this happens only for a metamodel that appears after the user. (`modules/users/model/services/MentionService.java:182-190`, main fa9c47f; covered: `MentionServiceTest.anExistingUserKeepsTheNameWhenAMetamodelLaterAppearsUnderIt`) [Decided 2026-12-01: `#` tags metamodels, so no name collision and no reserved usernames (joint 004 FR-030, joint 001 FR-020).] — main differs.
- If two usernames differ only in case (possible, feature 007), only the first in username order can be tagged. (`modules/users/model/services/MentionService.java:175-177,223-225`, main fa9c47f; derived from code, not tested) [Decided 2026-12-01: usernames are unique regardless of case (joint 001 FR-025).] — main differs: the unique constraint is case-sensitive.
- Caching (main fa9c47f): candidate names and labels are cached; the cache is dropped after the commit that creates a user or changes a display name, and rebuilt at the latest after 30 s so that new metamodels appear. The users a metamodel tag reaches are looked up on every read, so they follow later knowledge changes. (`modules/users/model/services/MentionService.java:43-47,70-97,119-170,216-221`, `modules/users/usecases/UserProfileUseCases.java:82-109`, main fa9c47f)
- Model knowledge becomes visible: any client can learn who selected a metamodel by posting a metamodel tag and reading `users`; no comment endpoint checks identity. Posted comments cannot be deleted. (`modules/users/model/services/MentionService.java:216-221`, main fa9c47f; derived from code) [Decided 2026-12-01: what recipients are shown follows an installation setting `names` (default), `count` or `none` (joint 004 FR-030).] — main differs: always names.
- Tags do not notify anyone. (main fa9c47f; no notification code exists)
- Tag rows reference the comment only by id, without a foreign key. (`modules/vsums/model/entities/InconsistencyCommentMention.java:24-26`, main fa9c47f)

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST store a comment for an existing inconsistency with trimmed author (default `anonymous`), trimmed body and creation time, and return it with HTTP 201. (`modules/vsums/controller/InconsistencyController.java:48-55`, `modules/vsums/usecases/InconsistencyUseCases.java:148-162`)
- **FR-002**: System MUST reject a missing or blank body with HTTP 400. (`modules/vsums/usecases/InconsistencyUseCases.java:150-152`)
- **FR-003**: System MUST return HTTP 404 for comments on an unknown inconsistency. (`modules/vsums/usecases/InconsistencyUseCases.java:142,149,359-362`)
- **FR-004**: System MUST list the comments of an inconsistency ordered by creation time ascending. (`modules/vsums/usecases/InconsistencyUseCases.java:141-146`, `modules/vsums/model/entities/InconsistencyCommentRepo.java:10`)
- **FR-005**: System MUST append a resolution summary comment authored by the resolver whenever a resolution is recorded. (`modules/vsums/usecases/InconsistencyUseCases.java:192-204`) Since main fa9c47f in the same transaction as the resolution (FR-009).
- **FR-006**: *Withdrawn (not as-built).* Comments are not attributed to an authenticated user; the author is the client-supplied text (see Edge Cases). [NEEDS CLARIFICATION: not implemented; author is client-supplied. Should comments be attributed to the authenticated user?] (`modules/vsums/usecases/InconsistencyUseCases.java:153-155`)
- **FR-007**: *Added in main fa9c47f.* System MUST find the tags in the body of every saved comment, posted or automatic resolution comment (syntax in Edge Cases), and store each distinct tag with kind (USER or METAMODEL), canonical name and position of first appearance. (`modules/vsums/usecases/InconsistencyUseCases.java:263-298`, `modules/users/model/services/MentionService.java:99-117`, main fa9c47f) [Decided 2026-12-01: `@` tags users and `#` tags metamodels; the users a metamodel tag reaches are saved at posting time as part of the decision record (joint 004 FR-030).] — main differs: one `@` namespace, recipients not saved.
- **FR-008**: *Added in main fa9c47f.* System MUST return with each comment, on POST and GET, `mentions: [{kind, name, label, users[]}]` in stored order: for a user tag the display name (else the username) as label and `[username]`; for a metamodel tag the catalog label and the usernames of everyone who currently selected that metamodel, sorted by username. (`modules/vsums/usecases/InconsistencyUseCases.java:202-240,287-297`, `modules/users/model/services/MentionService.java:119-144,216-221`, `modules/users/model/entities/AppUserRepo.java:17-21`, main fa9c47f) [Decided 2026-12-01: return the recipients at posting time together with the current ones (`usersAtPosting`, `usersNow`); show recipients per installation setting `names`, `count` or `none` (joint 004 FR-030).] — main differs: current recipients only, always as names.
- **FR-009**: *Added in main fa9c47f.* System MUST save a comment together with its tags, and a recorded resolution together with its resolution comment, in one transaction. (`modules/vsums/usecases/InconsistencyUseCases.java:249,319`, main fa9c47f)

### Key Entities *(include if feature involves data)*

- **Inconsistency comment** (table `inconsistency-comments`): id, inconsistency id, author (VARCHAR(255) by JPA default), body (unbounded text), created at. (`modules/vsums/model/entities/InconsistencyComment.java:15-31`)
- **Comment tag** (table `inconsistency-comment-mentions`, main fa9c47f): id, comment id (no foreign key), kind (`USER` or `METAMODEL`, stored as text), target name (canonical username or metamodel name), position (integer, not null, default 0). Created by `ddl-auto: update`; there are no migrations. (`modules/vsums/model/entities/InconsistencyCommentMention.java:19-43`, main fa9c47f) [Decided 2026-12-01: a metamodel tag also stores the usernames it reached at posting time (joint 004 FR-030).] — main differs.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A posted comment is returned with HTTP 201 and the posted `author` and `body`, and the listed thread contains a comment with that `body` (from `InconsistencyCatalogIntegrationTest.java:57-69`, `InconsistencyParkResolveIntegrationTest.java:81-91`). The author in the listed thread is not asserted.
- **SC-002**: DRAFT – A comment posted in one browser is visible in another browser on the next refresh (manual check `HUB-E2E-DEMO.md:61-68`).
- **SC-003**: DRAFT – Threads with 500 comments load in under 500 ms.
- **SC-004**: A body with a user tag, a metamodel tag in another letter case, an email address and an unknown name yields exactly the two tags in order, and a metamodel tag lists a user who selected the metamodel after posting (`CommentMentionsControllerTest.java:48-100`, main fa9c47f).

## Assumptions

- Clients refresh to see new comments; there is no notification or push mechanism. Tags (main fa9c47f) do not notify either.
- The thread is ordered by server time of creation.

## API Contract (as built)

| Method | Path | Request | Response | Status codes | Source |
|---|---|---|---|---|---|
| GET | `/api/v1/inconsistencies/{id}/comments` | – | `[{id, inconsistencyId, author, body, createdAt, mentions[]}]` | 200; 404 | `modules/vsums/controller/InconsistencyController.java:62-66` (main fa9c47f) |
| POST | `/api/v1/inconsistencies/{id}/comments` | JSON `{author?, body}` | `{id, inconsistencyId, author, body, createdAt, mentions[]}` | 201; 400 blank body; 404 | `modules/vsums/controller/InconsistencyController.java:68-78` (main fa9c47f) |

`mentions` (main fa9c47f) is `[{kind: "USER"|"METAMODEL", name, label, users: [username]}]` (FR-008; `modules/vsums/usecases/dtos/InconsistencyCommentResponse.java:8-14`, `modules/vsums/usecases/dtos/CommentMentionResponse.java:10-11`, main fa9c47f). `createdAt` is an ISO-8601 string (`config/JacksonConfig.java:16`). Error bodies are the bare reason text, not JSON; any other exception (malformed `{id}`, missing or unreadable request body) yields 400 with the exception message (`config/GlobalExceptionHandler.java:29-41`).

**Discrepancies with `VitruviusServer-openapi.yaml`**: none found for status codes and shapes (`VitruviusServer-openapi.yaml:314-362`, `794-819`). The OpenAPI does not mention the default author `anonymous` or the automatic resolution comments. Since main fa9c47f the OpenAPI documents `mentions` and `CommentMentionResponse` (`VitruviusServer-openapi.yaml:820-844`, main fa9c47f); it does not say that metamodel tags list the current recipients.
