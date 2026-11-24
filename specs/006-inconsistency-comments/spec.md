# Feature Specification: Inconsistency Comments (Conversation Thread)

**Feature Branch**: `006-inconsistency-comments` (none created)

**Created**: 2026-11-23

**Status**: Extracted (as-built)

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. All HTTP paths are served below the context path `/api` (`remote/src/main/resources/application.yaml:4`).

> **Revised 2026-11-24** after an independent review against the code at 06856f2: narrowed overstated test claims, fixed the author length limit, withdrew FR-006 (not as-built), and added the exact resolution-comment format, check order and error format.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Discuss an inconsistency with colleagues (Priority: P1)

Team members who look at the same inconsistency in the Hub write comments to agree on the right answer. Every member sees the full thread in chronological order, regardless of browser or device, because comments are stored on the server.

**Why this priority**: Collaborative resolution is the reason the Hub persists inconsistencies.

**Independent Test**: Add a comment to an inconsistency and read the thread.

**Acceptance Scenarios**:

1. **Given** an inconsistency, **When** a client posts `{author, body}`, **Then** HTTP 201 returns the stored comment with id, inconsistency id, author, body and creation time. *(partly covered: `InconsistencyCatalogIntegrationTest.listFiltersByStateAndSupportsCommentsAndViewUpdates` asserts status, `author` and `body`, `InconsistencyCatalogIntegrationTest.java:62-64`; `InconsistencyParkResolveIntegrationTest.parkResolveAndCommentRoundTrip` asserts the status only, `InconsistencyParkResolveIntegrationTest.java:81-86`; `id`, `inconsistencyId` and `createdAt` are not asserted)*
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

1. **Given** an inconsistency, **When** a resolution `{resolvedBy, choice, comment}` is recorded, **Then** a comment authored by the trimmed `resolvedBy` is appended, in any state of the inconsistency. Its body is `Resolved this inconsistency.\nResolver: <resolvedBy>\nSelected choice: <choice>`, followed by `\nResolution message: <comment>` only for a non-blank comment, with no trailing newline (`modules/vsums/usecases/InconsistencyUseCases.java:183-204`). *(not covered by tests; the resolution call is covered by `InconsistencyCatalogIntegrationTest` without asserting the comment)*

---

### Edge Cases

- Comments can be added in every state (OPEN, RESOLVED, FAILED). (`modules/vsums/usecases/InconsistencyUseCases.java:148-162`)
- Author and body are trimmed. The body is stored as unbounded text. The author column has no length, so the JPA default VARCHAR(255) applies; this also holds for `resolvedBy`, which becomes the author of resolution comments. Longer authors probably fail at insert and yield 400 through the generic exception handler. (`modules/vsums/usecases/InconsistencyUseCases.java:153-159`, `modules/vsums/model/entities/InconsistencyComment.java:25,27-28`, `modules/vsums/model/entities/OpenInconsistency.java:56`, `config/GlobalExceptionHandler.java:36-41`; derived from code, not tested)
- The resolution comment starts with `Resolved this inconsistency.` even when the inconsistency is still OPEN or is FAILED, because a resolution can be recorded in any state (feature 005). (`modules/vsums/usecases/InconsistencyUseCases.java:171-207`)
- Comments with the same `createdAt` have no defined order; the whole thread is returned without pagination. (`modules/vsums/model/entities/InconsistencyCommentRepo.java:10`, `modules/vsums/usecases/InconsistencyUseCases.java:141-146`)
- A missing or unreadable request body yields 400 with a framework message instead of `Comment body is required`, a malformed `{id}` yields 400 instead of 404, and error bodies are the bare reason text, not JSON. (`modules/vsums/controller/InconsistencyController.java:87-94`, `config/GlobalExceptionHandler.java:29-41`)
- The resolution and its comment are saved in two separate repository calls without a surrounding transaction; if the second save fails, the resolution is stored without its comment. (`modules/vsums/usecases/InconsistencyUseCases.java:190,204`; derived from code, not tested)
- The author is free text supplied by the client and not linked to a user profile; anyone can post under any name. [NEEDS CLARIFICATION: should comments be bound to the signed-in user (feature 007)? Code: `modules/vsums/usecases/dtos/CreateInconsistencyCommentRequest.java:3-7` takes `author` from the body; `HUB-E2E-DEMO.md:61-68` presents comments as coming from signed-in users `demo`/`tejas`.]
- Comments cannot be edited or deleted; there is no endpoint for it.
- Comments reference the inconsistency only by id, without a database foreign key; they are not removed when anything else is deleted. (`modules/vsums/model/entities/InconsistencyComment.java:23`)
- Recording several resolutions appends several resolution comments.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST store a comment for an existing inconsistency with trimmed author (default `anonymous`), trimmed body and creation time, and return it with HTTP 201. (`modules/vsums/controller/InconsistencyController.java:48-55`, `modules/vsums/usecases/InconsistencyUseCases.java:148-162`)
- **FR-002**: System MUST reject a missing or blank body with HTTP 400. (`modules/vsums/usecases/InconsistencyUseCases.java:150-152`)
- **FR-003**: System MUST return HTTP 404 for comments on an unknown inconsistency. (`modules/vsums/usecases/InconsistencyUseCases.java:142,149,359-362`)
- **FR-004**: System MUST list the comments of an inconsistency ordered by creation time ascending. (`modules/vsums/usecases/InconsistencyUseCases.java:141-146`, `modules/vsums/model/entities/InconsistencyCommentRepo.java:10`)
- **FR-005**: System MUST append a resolution summary comment authored by the resolver whenever a resolution is recorded. (`modules/vsums/usecases/InconsistencyUseCases.java:192-204`)
- **FR-006**: *Withdrawn (not as-built).* Comments are not attributed to an authenticated user; the author is the client-supplied text (see Edge Cases). [NEEDS CLARIFICATION: not implemented; author is client-supplied. Should comments be attributed to the authenticated user?] (`modules/vsums/usecases/InconsistencyUseCases.java:153-155`)

### Key Entities *(include if feature involves data)*

- **Inconsistency comment** (table `inconsistency-comments`): id, inconsistency id, author (VARCHAR(255) by JPA default), body (unbounded text), created at. (`modules/vsums/model/entities/InconsistencyComment.java:15-31`)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A posted comment is returned with HTTP 201 and the posted `author` and `body`, and the listed thread contains a comment with that `body` (from `InconsistencyCatalogIntegrationTest.java:57-69`, `InconsistencyParkResolveIntegrationTest.java:81-91`). The author in the listed thread is not asserted.
- **SC-002**: DRAFT – A comment posted in one browser is visible in another browser on the next refresh (manual check `HUB-E2E-DEMO.md:61-68`).
- **SC-003**: DRAFT – Threads with 500 comments load in under 500 ms.

## Assumptions

- Clients refresh to see new comments; there is no notification or push mechanism.
- The thread is ordered by server time of creation.

## API Contract (as built)

| Method | Path | Request | Response | Status codes | Source |
|---|---|---|---|---|---|
| GET | `/api/v1/inconsistencies/{id}/comments` | – | `[{id, inconsistencyId, author, body, createdAt}]` | 200; 404 | `modules/vsums/controller/InconsistencyController.java:43-46` |
| POST | `/api/v1/inconsistencies/{id}/comments` | JSON `{author?, body}` | `{id, inconsistencyId, author, body, createdAt}` | 201; 400 blank body; 404 | `modules/vsums/controller/InconsistencyController.java:48-55` |

`createdAt` is an ISO-8601 string (`config/JacksonConfig.java:16`). Error bodies are the bare reason text, not JSON; any other exception (malformed `{id}`, missing or unreadable request body) yields 400 with the exception message (`config/GlobalExceptionHandler.java:29-41`).

**Discrepancies with `VitruviusServer-openapi.yaml`**: none found for status codes and shapes (`VitruviusServer-openapi.yaml:314-362`, `794-819`). The OpenAPI does not mention the default author `anonymous` or the automatic resolution comments.
