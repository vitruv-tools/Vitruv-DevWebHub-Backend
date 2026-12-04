# Feature Specification: Asynchronous Change Propagation with User Interactions

**Feature Branch**: `004-async-propagation` (none created)

**Created**: 2026-11-23

**Status**: Extracted (as-built)

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. All HTTP paths are served below the context path `/api` (`remote/src/main/resources/application.yaml:4`).
>
> **Revised 2026-11-24** after an independent review against the code at 06856f2. Corrected: sync-mode interactions (FR-011, Edge Cases), `result` encoding, state after an answer, failure semantics, test-coverage claims; added missing edge cases and discrepancies; FR-014 withdrawn. FR ids are kept stable because the joint specs trace to them, so some FRs still bundle several obligations.
>
> **Updated 2026-12-01** to backend main fa9c47f: behaviour unchanged; main uses Vitruv 4.0.2 instead of 4.0.2-SNAPSHOT, so javap evidence is marked "checked on 06856f2".

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Propagate edits without blocking (Priority: P1)

A modeller clicks "Update" in the editor. The client sends the modified view content in one request and immediately receives a task id; it polls the task until propagation has finished and then shows the updated view content.

**Why this priority**: Propagation can take long and can pause for user input; a non-blocking request is the prerequisite for user interactions.

**Independent Test**: Start an async update with and without a commit body and poll the task until COMPLETED.

**Acceptance Scenarios**:

1. **Given** an open view with changes already committed, **When** the client starts an async update without body, **Then** HTTP 202 with `{taskId}` is returned and polling eventually yields state COMPLETED with `result` = a JSON **string** that contains the serialized resource set (a JSON array once parsed). *(covered: `AsyncPropagationControllerTest.asyncApplyUpdateCompletesWithResult`)*
2. **Given** an open view, **When** the client starts an async update with the modified resource set as body, **Then** commit and propagation both run in the background task and the task ends COMPLETED with a result. *(completion covered: `AsyncPropagationControllerTest.asyncApplyUpdateWithCommitBodyCompletesWithResult`; that the commit runs in the background is shown by `AsyncPropagationCommitSnapshotTest.hubSnapshotSeesSubmittedModelWhileCommitIsBlocked`)*
3. **Given** the VSUM has an OPEN inconsistency, **When** the client starts an async update, **Then** HTTP 409 is returned and no task is created. *(409 covered: `InconsistencyParkResolveIntegrationTest.asyncUpdateBlockedWhileOpenInconsistencyExists`; "no task created" follows from `modules/vsums/async/AsyncPropagationService.java:57-64` but is not asserted)*
3a. **Given** a body that cannot be deserialised or whose resources do not match the open view, **When** the client starts an async update, **Then** HTTP 202 is returned and the task later ends FAILED (not 400). *(not covered by tests; `modules/vsums/model/services/ViewService.java:186-191,204-207`)*
4. **Given** an unknown task id, **When** the client polls, **Then** HTTP 404 is returned. *(not covered by tests)*

---

### User Story 2 - Answer questions raised by consistency rules (Priority: P1)

During propagation, a consistency rule of the provider asks the user a question (confirmation, notification, free text, single choice, multiple choice). The task pauses in state WAITING_USER_INTERACTION and exposes the question; the client shows a dialog and submits the answer; propagation resumes. Several questions can follow each other.

**Why this priority**: Interactive consistency preservation is the central research feature of the server.

**Independent Test**: Trigger a rule that asks a question, answer it via the API and check the final state and result. Depends on User Story 1 (async start).

**Acceptance Scenarios**:

1. **Given** a running task whose rule asks for confirmation, **When** the client polls, **Then** the state is WAITING_USER_INTERACTION and `interaction` contains `eClass` (`…#//ConfirmationUserInteraction`) and `message`. *(REST bridge only: `AsyncPropagationInteractionControllerTest.userInteractionRoundTripThroughRestApi` registers a task directly and asks from a hand-written worker thread; no consistency rule or async start is involved. No real confirmation rule is tested.)*
2. **Given** a waiting confirmation, **When** the client submits `confirmed: true` (or `false`), **Then** HTTP 204 is returned, the task state becomes RUNNING at once, the worker resumes, and the task completes with the result for the chosen branch. *(REST bridge only, synthetic worker: `AsyncPropagationInteractionControllerTest.userInteractionRoundTripThroughRestApi`, `…declinedConfirmationCompletesWithAlternateResult`)*
3. **Given** an Entity added under Root in a `SystemRootVsum`, **When** the task pauses, **Then** `interaction.choices` is `["Plain Component","Server","Device"]` and answering with `selectedIndex` completes the task. *(covered: `SystemRootEntityInteractionPropagationTest.entityInsertInRootPromptsForComponentType`)*
4. **Given** a Link added under Root without protocols, **When** the task asks for a new protocol name and the client submits a text, **Then** the task completes. *(covered: `SystemRootLinkProtocolInteractionPropagationTest.rootLinkInsertWithNoProtocolsPromptsForNewProtocolName`)*
5. **Given** a free-text question with an input validator, **When** the client submits invalid text, **Then** the state becomes RUNNING at once, then returns to WAITING_USER_INTERACTION with the same question and `interaction.validationError` holding the validator message (or `Invalid input. Please try again.` if the validator gives none); a valid retry completes the task. A poll right after the 204 can therefore see RUNNING. *(covered: `SystemRootLinkSpeedInteractionPropagationTest.invalidSpeedShowsValidationErrorAndAllowsRetry` for the validator message; the fallback message is not covered; the RUNNING step: `AsyncTaskStatusInteractionTest.setInteractionResponseLeavesWaitingStateBeforeWorkerWakesUp`)*
6. **Given** a task that is not waiting, **When** the client submits an interaction, **Then** HTTP 409 is returned. *(covered: `AsyncPropagationInteractionControllerTest.submitInteractionWhenNotWaitingReturnsConflict`)*

---

### User Story 3 - Learn why propagation failed (Priority: P2)

If propagation throws an error, the task ends in state FAILED with an error message; a linked OPEN inconsistency is set to FAILED.

**Why this priority**: Users need feedback; recovery is manual.

**Independent Test**: Start an async update whose commit is rejected and poll until FAILED. Depends on User Story 1 (async start).

**Acceptance Scenarios**:

1. **Given** a task whose commit or update throws, **When** the client polls, **Then** state is FAILED, `completedAt` is set and `error` holds the exception message (or the exception class name). *(not covered end-to-end; state transition covered by `AsyncTaskStatusStateTest.failTransitionsToFailed`, `PropagationTaskRegistryTest.completeAndFailUpdateTerminalState`)*
2. **Given** the failure message contains `already recording` or `Changes rejected`, **When** the task fails, **Then** the VSUM is unloaded from memory and all its views are closed, so the next access reloads it from storage. `Changes rejected` is produced for every exception thrown while the view changes are committed, including reactions running at commit (`modules/vsums/model/services/ViewService.java:232-236`), so eviction is the normal outcome of a failed commit; malformed or unmatched bodies fail without eviction (ViewService.java:186-191,204-207). "Cleanly" is not guaranteed: if the commit succeeded and the failure came later, the snapshot stored after the commit is the latest one and is replayed with default answers on the next load (feature 008). *(not covered by tests)*

---

### Edge Cases

- Thread-pool saturation: propagation runs on a pool with 2 core threads, up to 4 threads and a queue of 50 (`config/PropagationExecutorConfig.java:13-22`, `remote/src/main/resources/application.yaml:48-52`). A task waiting for a user answer blocks its thread without timeout (`modules/vsums/async/AsyncTaskStatus.java:104-118`). Because extra threads are only started when the queue is full, two waiting tasks are enough to make all further async updates wait in the queue in state RUNNING. When pool and queue are full, the request thread runs the propagation itself (caller-runs policy), so the "async" request blocks; if that propagation asks a question, the request blocks forever, because the task id is returned only after the run (`modules/vsums/async/AsyncPropagationService.java:66-67`) and no endpoint lists tasks, so nobody can answer. [NEEDS CLARIFICATION: expected maximum number of parked/waiting tasks and whether waits need a timeout; `ASYNC-PROPAGATION.md:7` promises an immediate `taskId` return.]
- Tasks are never removed from memory; the configured `task-ttl-hours: 24` is not used anywhere. [NEEDS CLARIFICATION: `VitruviusServer-openapi.yaml:407-408` documents 404 for "expired" tasks, but `config/PropagationProperties.java:10,22-24` is the only reference to the TTL and `modules/vsums/async/PropagationTaskRegistry.java:57-59` (`removeTask`) is only called from tests.]
- `result` and `interaction` in the status are only filled while the task's view is still registered; after the view is closed (e.g. a parked task that completed, feature 005) a COMPLETED task has `result: null`. (`modules/vsums/usecases/PropagationTaskUseCases.java:136-149`, `modules/vsums/async/AsyncPropagationService.java:87-94`)
- State INCONSISTENT exists in the API but is only set by a deprecated method that production code reaches only through an exception that itself requires state INCONSISTENT; in practice the state is never reported. (`modules/vsums/async/AsyncTaskState.java:11`, `modules/vsums/async/AsyncTaskStatus.java:70-80,109-111`, `modules/vsums/async/AsyncPropagationService.java:95-98`)
- Interactions triggered outside a task thread (e.g. during a synchronous `PUT /views/{id}` or `apply-update`) depend on how many async tasks are active (RUNNING or WAITING) on the whole server (`modules/vsums/async/VitruviusInteractionResultProvider.java:95-103`, `modules/vsums/async/PropagationTaskRegistry.java:65-84`, `modules/vsums/async/ServerInteractionResultProvider.java:43-56`):
  - **0 active**: the question goes to `TestUserInteraction` from Vitruv's test utilities with no answers configured; it throws `AssertionError("An unexpected … occurred")` and the synchronous request fails. Contrary to the class comment (`VitruviusInteractionResultProvider.java:12-14`) and `ASYNC-PROPAGATION.md:73`, nothing is auto-confirmed.
  - **exactly 1 active**: the question is attached to that unrelated task: it overwrites the task's pending question, and the request thread blocks until someone answers via that task.
  - **2 or more active**: the rule fails with `User interactions are not supported in synchronous change propagation mode`.
  [NEEDS CLARIFICATION: intended behaviour of questions in synchronous propagation.]
- During replay of stored snapshots (feature 008) questions are answered automatically: confirmation = false, text = empty, single choice = index 0, multiple choice = none, notifications acknowledged. (`modules/vsums/async/StateReplayInteractionResultProvider.java:16-68`; covered: `StateReplayInteractionResultProviderTest`)
- Starting an async update for an unknown view id → HTTP 400 `View not found: <id>`. (`modules/vsums/async/AsyncPropagationService.java:51-54`)
- Submitting malformed interaction JSON → HTTP 400 `Invalid interaction JSON: …`; submitting when the task's view is gone → HTTP 404. (`modules/vsums/usecases/PropagationTaskUseCases.java:53-63`)
- The answer is not checked against the question type (e.g. a text answer to a choice question); the cast happens in the worker and fails the task. [NEEDS CLARIFICATION: no validation in `modules/vsums/usecases/PropagationTaskUseCases.java:44-66`; OpenAPI (`VitruviusServer-openapi.yaml:413`) only says "EMF JSON for a UserInteraction subtype".] A body `null` deserialises to no answer, is accepted with 204, and the worker then fails with a NullPointerException (`AsyncTaskStatus.java:106-116`). *(derived from code, not tested)*
- Concurrent answers: the "is waiting" check and the hand-over to the worker are separate steps (`modules/vsums/usecases/PropagationTaskUseCases.java:47,65`, `modules/vsums/async/AsyncTaskStatus.java:125-131`), so two simultaneous answers can both get 204; the later one overwrites the earlier or is taken as the answer to the next question. *(derived from code, not tested)*
- Stuck workers: if the task's view is closed (`DELETE /views/{id}`) or its VSUM is evicted by another task's failure while the task waits for an answer, the task stays WAITING_USER_INTERACTION with `interaction: null`; answers get 404 ("View not found for task"), the wait has no timeout and there is no cancel endpoint, so the worker thread is lost until restart (`modules/vsums/model/manager/VsumManager.java:107-110`, `modules/vsums/model/manager/ViewManager.java:74-80`, `modules/vsums/usecases/PropagationTaskUseCases.java:53-56`, `modules/vsums/async/AsyncTaskStatus.java:106-108`). This adds to the pool saturation above.
- No concurrency guard: nothing prevents two async tasks on the same view or VSUM at the same time; the only check is the OPEN-inconsistency check (`modules/vsums/async/AsyncPropagationService.java:56-64`).
- Only `Exception` is caught in the worker: a `java.lang.Error` (e.g. the `AssertionError` above, or out-of-memory) leaves the task RUNNING forever. If marking the linked inconsistency RESOLVED throws after the task was completed, the task is switched from COMPLETED to FAILED (`modules/vsums/async/AsyncPropagationService.java:84-85,99-106`, `modules/vsums/async/AsyncTaskStatus.java:45-50`).
- Scope: async propagation works only for VSUMs hosted by this server. Views served through the external Vitruv-server bridge (feature 009) are not registered locally, so the async start returns 400 `View not found` (`modules/vsums/usecasesimpls/UseCasesStrategySelectorImpl.java:49-55`, `modules/vsums/async/AsyncPropagationService.java:51-54`). *Removed by spec 006 PR 2.2 (Vitruv-Server bridge, feature 009).*
- Path parameters that are not UUIDs, and all unhandled exceptions, yield HTTP 400 with the raw exception message as plain-text body (`config/GlobalExceptionHandler.java:36-41`).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: For a view of a VSUM hosted by this server, System MUST start propagation in the background and return HTTP 202 with a new task id; the return is immediate only while the worker pool or its queue has room (otherwise the request runs the propagation itself, see Edge Cases). (`modules/vsums/controller/ViewController.java:87-92`, `modules/vsums/async/AsyncPropagationService.java:50-68`, `config/PropagationExecutorConfig.java:20`)
- **FR-002**: System MUST reject starting async propagation with HTTP 409 while the view's VSUM has an OPEN inconsistency. (`modules/vsums/async/AsyncPropagationService.java:56-61`)
- **FR-003**: When a non-blank resource set is supplied, System MUST store it on the task, commit it and store a view snapshot on the background thread before propagating. (`modules/vsums/async/AsyncPropagationService.java:73-82`)
- **FR-004**: System MUST refresh the view from the VSUM (no propagation: consistency rules run during the commit of FR-003, because Vitruv's `IdentityMappingViewType.commitViewChanges` calls `ChangeableViewSource.propagateChange`, verified with javap on framework.views 4.0.2-SNAPSHOT [checked on 06856f2]; without a body the task only refreshes the view after an earlier PUT commit), store a snapshot, set the task COMPLETED with the resulting resource set, set a linked OPEN inconsistency to RESOLVED, and close the view if the task had been parked. (`modules/vsums/async/AsyncPropagationService.java:83-94`, `modules/vsums/usecases/InconsistencyUseCases.java:107-113`)
- **FR-005**: When the worker throws an `Exception`, System MUST set the task FAILED with the error message (or the exception class name), set a linked OPEN inconsistency to FAILED, and unload the VSUM if the message contains `already recording` or `Changes rejected` (the latter is produced by every failure while committing view changes). `Error`s are not caught (task stays RUNNING); a failure after completion switches the task from COMPLETED to FAILED (Edge Cases). (`modules/vsums/async/AsyncPropagationService.java:99-110`, `modules/vsums/model/services/ViewService.java:232-236`)
- **FR-006**: System MUST report task id, view id, state (RUNNING, WAITING_USER_INTERACTION, COMPLETED, FAILED; INCONSISTENT is declared but unreachable), created/completed timestamps as ISO-8601 strings, error, pending interaction, and `result` as a JSON-encoded **string** holding the serialized resource set (clients must parse it separately); and return HTTP 404 for unknown tasks. (`modules/vsums/usecases/PropagationTaskUseCases.java:39-42,124-161`, `modules/vsums/usecases/dtos/PropagationTaskStatusResponse.java:9-18`, `config/JacksonConfig.java:12-18`)
- **FR-007**: System MUST expose a pending interaction as `{eClass: "<nsURI>#//<Type>", message, choices?, validationError?}`. Title, button texts, notification type and window modality of the Vitruv question are not exposed. (`modules/vsums/usecases/PropagationTaskUseCases.java:138-142,163-177`)
- **FR-008**: System MUST pause the worker for confirmation, notification, free-text, single-choice and multiple-choice questions until an answer is submitted. (`modules/vsums/async/ServerInteractionResultProvider.java:58-194`)
- **FR-009**: For free-text questions with a validator, System MUST re-ask on invalid input and expose the validation message, without failing the task. (`modules/vsums/async/ServerInteractionResultProvider.java:110-139`)
- **FR-010**: System MUST accept an answer only while the task is WAITING_USER_INTERACTION (else 409), reject a body that cannot be read as a user-interaction object (400), hand the answer to the worker, set the state to RUNNING at once, and answer HTTP 204. The state check and the hand-over are not atomic (Edge Cases). (`modules/vsums/usecases/PropagationTaskUseCases.java:44-66`, `modules/vsums/async/AsyncTaskStatus.java:125-131`)
- **FR-011**: System MUST select the interaction strategy per question: automatic defaults during snapshot replay; the task bridge on a task thread or while at least one async task is active; otherwise `TestUserInteraction` with no prepared answers, which throws `AssertionError`, so the question fails (no auto-confirmation). (`modules/vsums/async/VitruviusInteractionResultProvider.java:22-23,95-103`)
- **FR-012**: System MUST run propagation on a dedicated worker pool whose size is configurable (default 2 core / 4 max workers, queue of 50) and run a task on the requesting thread when pool and queue are full. (`config/PropagationExecutorConfig.java:13-23`, `config/PropagationProperties.java:12-25`)
- **FR-013**: System MUST keep task state in memory only. (`modules/vsums/async/PropagationTaskRegistry.java:13`)
- **FR-014**: *Withdrawn (not as-built).* Task expiry is configured (`remote/src/main/resources/application.yaml:52`) but not implemented; see Edge Cases ("Tasks are never removed") and SC-005. [NEEDS CLARIFICATION: should tasks expire after the configured TTL?]

### Key Entities *(include if feature involves data)*

- **Propagation task**: in-memory record of one async propagation: task id, view id, state, timestamps, result, error, pending interaction, last answer, validation error, committed resource set, parked flag. (`modules/vsums/async/AsyncTaskStatus.java:10-29`)
- **User interaction**: question/answer object of the Vitruvius interaction model (Confirmation, Notification, FreeText, MultipleChoiceSingleSelection, MultipleChoiceMultiSelection). (`modules/vsums/async/ServerInteractionResultProvider.java:68,90,115,152,179`)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: In the controller tests, tasks reach COMPLETED within 50 polls at 100 ms (≈5 s); the SystemRoot interaction tests allow 120 polls at 100 ms (`AsyncPropagationControllerTest`, `AsyncPropagationInteractionControllerTest.pollUntilState`, `SystemRootInteractionPropagationTestSupport.java:205`). These are test timeouts, not measured response times; "202 immediately" is not measured.
- **SC-002**: With the default configuration, 2 propagations run in parallel; further tasks queue, and a 3rd and 4th worker start only once 50 tasks are queued; beyond that the requesting thread runs the task (`remote/src/main/resources/application.yaml:49-51`, `config/PropagationExecutorConfig.java:16-20`). This is configuration, not a measured outcome.
- **SC-003**: An invalid free-text answer leads to a re-prompt with `validationError`, not to a FAILED task (from `SystemRootLinkSpeedInteractionPropagationTest.invalidSpeedShowsValidationErrorAndAllowsRetry`).
- **SC-004**: DRAFT – Task status polling responds in under 100 ms.
- **SC-005**: DRAFT – Tasks older than 24 h are removed from memory (would implement the configured `task-ttl-hours`).

## Assumptions

- Clients poll; there is no push channel (WebSocket/SSE) in the code.
- The web client sends the resource set in the async call so that reactions fired during commit can ask questions (`ASYNC-PROPAGATION.md:91-99`).
- Answers are trusted: there is no check that the answering user is the one who started the task (no authentication, feature 007).

## API Contract (as built)

| Method | Path | Request | Response | Status codes | Source |
|---|---|---|---|---|---|
| POST | `/api/v1/views/{viewId}/apply-update/async` | optional JSON resource set (raw string) | `{taskId}` | 202 (also for a malformed or unmatched body, which then fails the task); 400 unknown or externally hosted view, non-UUID id; 409 OPEN inconsistency | `modules/vsums/controller/ViewController.java:87-92` |
| GET | `/api/v1/tasks/{taskId}` | – | `{taskId, viewId, state, createdAt, completedAt, error, interaction, result}`; timestamps ISO-8601; `result` is a JSON-encoded string | 200; 404 unknown task; 400 non-UUID id | `modules/vsums/controller/PropagationTaskController.java:20-23` |
| POST | `/api/v1/tasks/{taskId}/interaction` | JSON user-interaction object, e.g. `{eClass, message, confirmed}` / `{…, selectedIndex}` / `{…, text}` | empty | 204; 400 malformed JSON; 404 task or view missing; 409 not waiting | `modules/vsums/controller/PropagationTaskController.java:25-29` |

Error responses carry the message as plain text, not JSON (`config/GlobalExceptionHandler.java:29-41`).

`POST /api/v1/tasks/{taskId}/inconsistent` (park) is specified in feature 005.

**Discrepancies with `VitruviusServer-openapi.yaml` and docs**:

- OpenAPI describes the async endpoint as only for already committed changes and declares no request body (`VitruviusServer-openapi.yaml:207-225`); the code accepts an optional resource-set body and commits it in the task (`modules/vsums/controller/ViewController.java:87-92`), as `ASYNC-PROPAGATION.md:93-99` describes.
- OpenAPI documents no 400/409 for the async start; the code returns both.
- OpenAPI says to poll "until state is COMPLETED or FAILED" (`VitruviusServer-openapi.yaml:210,391`) and lists state INCONSISTENT; INCONSISTENT is effectively unreachable (see Edge Cases).
- OpenAPI says "expired" tasks return 404 (`VitruviusServer-openapi.yaml:407-408`); no expiry is implemented.
- OpenAPI documents no 400 for the interaction submit (`VitruviusServer-openapi.yaml:429-435`); the code returns 400 for malformed JSON.
- OpenAPI describes `interaction` as the "pending Vitruv user interaction (EMF JSON)" (`VitruviusServer-openapi.yaml:732`); the code returns a reduced map without title, button texts, notification type or modality (`modules/vsums/usecases/PropagationTaskUseCases.java:163-177`).
- `ASYNC-PROPAGATION.md:72-73` says the task bridge is used only on the worker thread and that synchronous propagation auto-confirms via `TestUserInteraction`; the code also uses the bridge whenever any async task is active (`modules/vsums/async/VitruviusInteractionResultProvider.java:99`), and `TestUserInteraction` without prepared answers throws instead of confirming (see FR-011).
- `ASYNC-PROPAGATION.md:9` states "Postgres schema was not modified"; the async/Hub work added the tables `open-inconsistencies` and `inconsistency-comments` (`modules/vsums/model/entities/OpenInconsistency.java:17-18`, `modules/vsums/model/entities/InconsistencyComment.java:15-16`).
