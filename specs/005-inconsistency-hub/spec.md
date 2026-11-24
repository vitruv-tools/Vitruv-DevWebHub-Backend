# Feature Specification: Inconsistency Hub – Park, Inspect and Resolve

**Feature Branch**: `005-inconsistency-hub` (none created)

**Created**: 2026-11-23

**Status**: Extracted (as-built)

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. All HTTP paths are served below the context path `/api` (`remote/src/main/resources/application.yaml:4`).

> **Revised 2026-11-24** after an independent review against the code at 06856f2: corrected overstated and false test-coverage claims (RESOLVED is set by the test itself), narrowed the lock scope, added lock-breaking paths, re-prompts, payload and error formats, and fixed imprecise claims.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Park an unanswered question as an inconsistency (Priority: P1)

While propagation waits for an answer (feature 004), the modeller decides not to answer now (e.g. closes the dialog). The pending question is recorded as an OPEN inconsistency of the VSUM, together with a snapshot of the model. The background task keeps waiting so that the question can be answered later, possibly by someone else.

**Why this priority**: Turns a blocking dialog into a shared, persistent work item; this is the core of the Hub.

**Independent Test**: Bring a task to WAITING_USER_INTERACTION, park it, and verify the OPEN record and the model snapshot.

**Acceptance Scenarios**:

1. **Given** a task in WAITING_USER_INTERACTION, **When** the client parks it, **Then** HTTP 200 returns an inconsistency with state OPEN, the task id, the view id, the VSUM name, the question as `interaction` (format: API Contract) and its message as `title`/`message`. *(partly covered: `InconsistencyParkResolveIntegrationTest.parkResolveAndCommentRoundTrip` asserts only `state` and `taskId`, `InconsistencyParkResolveIntegrationTest.java:65-67`)*
2. **Given** a parked task, **When** the client polls the task, **Then** it is still WAITING_USER_INTERACTION (the worker is not aborted). *(covered: `AsyncTaskStatusInteractionTest.parkAsInconsistencyKeepsWorkerWaiting`, `PropagationTaskRegistryTest.parkAsInconsistencyKeepsWaitingStateWhileMarkInconsistentIsTerminal`)*
3. **Given** a VSUM that already has an OPEN inconsistency from another task, **When** a second task of that VSUM is parked, **Then** HTTP 409 is returned. *(covered: `InconsistencyParkResolveIntegrationTest.secondOpenInconsistencyForSameVsumIsRejected`)*
4. **Given** a VSUM with an OPEN inconsistency, **When** anyone starts an async update or opens a view of that VSUM, **Then** HTTP 409 is returned. Synchronous commit and `apply-update` on views that are already open are not blocked (see FR-004). *(async update covered: `InconsistencyParkResolveIntegrationTest.asyncUpdateBlockedWhileOpenInconsistencyExists`; open view not covered)*
5. **Given** a task that is not waiting, **When** the client parks it, **Then** HTTP 409 is returned. *(not covered by tests; no-op on the task covered by `AsyncTaskStatusStateTest.parkAsInconsistencyIsNoOpWhenNotWaiting`)*

---

### User Story 2 - Browse the inconsistency catalog (Priority: P1)

A team member opens the Hub and sees OPEN inconsistencies by default, and can filter for RESOLVED, FAILED or ALL to see history. Each entry shows the VSUM, its metamodel and the Ecore packages of that metamodel (all packages of the provider, not only those the question touches; see FR-009).

**Why this priority**: Discovery of work items is required before resolving them.

**Independent Test**: Store OPEN and RESOLVED records and list them with each filter.

**Acceptance Scenarios**:

1. **Given** one OPEN (with live task) and one RESOLVED record, **When** the client lists without filter, **Then** only the OPEN one is returned. *(covered: `InconsistencyCatalogIntegrationTest.listFiltersByStateAndSupportsCommentsAndViewUpdates`)*
2. **Given** the same data, **When** the client lists with `state=RESOLVED` or `state=ALL`, **Then** 1 resp. 2 records are returned, newest first. *(partly covered: same test asserts the counts only; the newest-first order is not asserted, `InconsistencyCatalogIntegrationTest.java:48-55`)*
3. **Given** an unknown state value, **When** the client lists, **Then** HTTP 400 `Unknown state '<x>'; use OPEN, RESOLVED, FAILED, or ALL` is returned. *(not covered by tests)*
4. **Given** an OPEN record whose task no longer exists in memory (e.g. after restart), **When** the client lists or reads inconsistencies, **Then** the record is first set to FAILED with `resolvedAt` set and the message `Propagation task lost after server restart. …` (`modules/vsums/usecases/InconsistencyUseCases.java:115-124,130-139`). *(not covered by tests)*

---

### User Story 3 - Inspect the model around an inconsistency (Priority: P2)

A team member opens an inconsistency and sees the affected model (snapshot), the correspondences between models, and the list of earlier view updates ("commits") of that VSUM.

**Why this priority**: Context is needed to answer correctly, but the answer can be given without it.

**Independent Test**: Park a task and request model snapshot, context and view updates.

**Acceptance Scenarios**:

1. **Given** a parked inconsistency, **When** the client requests the model snapshot, **Then** HTTP 200 returns a non-empty encoded resource set with a note explaining its origin. *(partly covered: `InconsistencyParkResolveIntegrationTest.parkResolveAndCommentRoundTrip` asserts only a non-empty `encodedResourceSet`; the note is not asserted, `InconsistencyParkResolveIntegrationTest.java:72-74`)*
2. **Given** a task whose commit is still running, **When** the client requests the model snapshot, **Then** the submitted (committed) resource set is shown. *(covered: `AsyncPropagationCommitSnapshotTest.hubSnapshotSeesSubmittedModelWhileCommitIsBlocked`)*
3. **Given** the question names an entity (`entity 'X'` / `component "X"`) that is missing under a `Root` element of the snapshot, **When** the snapshot is returned, **Then** an entity named X (with only a `name` attribute) is added to the first such `Root` for display. The enrichment is applied on every read of the snapshot, using the stored `message` (`modules/vsums/usecases/InconsistencyModelSnapshotEnricher.java:21-24,56-79`, `modules/vsums/usecases/InconsistencyUseCases.java:324`). *(partly covered: `InconsistencyModelSnapshotEnricherTest` calls the enricher directly and only with the `entity '…'` form, `InconsistencyModelSnapshotEnricherTest.java:39,60`; the `component "…"` form and enrichment through the endpoint are not covered)*
4. **Given** an OPEN inconsistency, **When** the client requests the context, **Then** empty element and correspondence lists are returned with a note that correspondences are unavailable while propagation is paused. *(not covered by tests)*
5. **Given** a RESOLVED or FAILED inconsistency, **When** the client requests the context, **Then** up to 250 model elements are returned with parent links, roles (source/target/context) and correspondence edges. Traversal starts at the selectable root elements of the VSUM's first view type and follows contents and correspondences; elements reached through a correspondence may belong to other models and have no parent (`modules/vsums/usecases/InconsistencyVisualizationUseCases.java:66-69,103-108,157-158`). *(not covered by tests)*
6. **Given** an inconsistency, **When** the client lists its view updates, **Then** all stored view snapshots of its VSUM are summarized, newest first. *(covered with empty result: `InconsistencyCatalogIntegrationTest`)*

---

### User Story 4 - Resolve from the Hub and record the decision (Priority: P1)

A team member answers the parked question from the Hub using the same answer endpoint as the editor (feature 004). Propagation resumes and, when it completes, the inconsistency becomes RESOLVED and the VSUM is unlocked. The Hub additionally records who resolved it, which choice was made and an optional comment.

**Why this priority**: Closing the loop is the purpose of the Hub.

**Independent Test**: Park, answer via the task endpoint, verify RESOLVED; then record the resolution metadata.

**Acceptance Scenarios**:

1. **Given** a parked inconsistency, **When** the client submits the answer to the task, **Then** the worker finishes, the record becomes RESOLVED with `resolvedAt`, it disappears from the default list and appears under `state=RESOLVED` (`modules/vsums/async/AsyncPropagationService.java:84-85`, `modules/vsums/usecases/InconsistencyUseCases.java:107-113`). *(partly covered: `InconsistencyParkResolveIntegrationTest.parkResolveAndCommentRoundTrip` runs a hand-written worker thread instead of `AsyncPropagationService` and then calls `inconsistencyUseCases.markResolvedByTaskId` itself, `InconsistencyParkResolveIntegrationTest.java:56-60,106-107`; the automatic transition to RESOLVED, `resolvedAt` and closing the view are not covered)*
2. **Given** an inconsistency, **When** the client records a resolution with `resolvedBy`, `choice` and `comment`, **Then** these fields are stored, `resolvedAt` is set if empty, and a comment summarizing the resolution is added to the thread. *(partly covered: `InconsistencyCatalogIntegrationTest` asserts the response fields only; the record already had `resolvedAt`, so "set if empty" is not exercised, `InconsistencyCatalogIntegrationTest.java:39-40,80-83`; auto-comment not asserted)*
3. **Given** `resolvedBy` or `choice` is missing or blank, **When** the client records a resolution, **Then** HTTP 400 is returned. *(not covered by tests)*
4. **Given** propagation fails after the answer, **When** the task fails, **Then** the record becomes FAILED with `resolvedAt` set and the error as message (`modules/vsums/async/AsyncPropagationService.java:104-106`, `modules/vsums/usecases/InconsistencyUseCases.java:115-124`). *(not covered by tests)*
5. **Given** a parked inconsistency whose propagation asks another question after the answer (a further prompt or a retry after invalid text input), **When** the answer is submitted, **Then** the task returns to WAITING_USER_INTERACTION, the record stays OPEN, and the next answer is submitted to the same task (`modules/vsums/async/ServerInteractionResultProvider.java:114-139`, `modules/vsums/async/AsyncTaskStatus.java:90-93`, `ASYNC-PROPAGATION.md:167`). *(not covered by tests)*

---

### Edge Cases

- Recording a resolution does not change the state and is allowed in any state; on an OPEN item it sets `resolvedAt` while the item stays OPEN. [NEEDS CLARIFICATION: should recording a resolution require state RESOLVED or trigger the answer? Code: `modules/vsums/usecases/InconsistencyUseCases.java:171-207` has no state check; `HUB-E2E-DEMO.md:34` says it records "resolved timestamp"; the endpoint is missing in `VitruviusServer-openapi.yaml`.]
- After a restart, OPEN records cannot be answered because tasks are in memory; the code marks them FAILED on the next list/get. [NEEDS CLARIFICATION: `ASYNC-PROPAGATION.md:173` and `HUB-E2E-DEMO.md:80-86` say such rows "may remain OPEN"; code reconciles them to FAILED (`modules/vsums/usecases/InconsistencyUseCases.java:130-139`).]
- A later completion or failure of the task overwrites a `resolvedAt` set by recording a resolution. (`modules/vsums/usecases/InconsistencyUseCases.java:110,118`)
- Reconciliation runs on list and get, and therefore also on park, whose response is built through get. It does not run on context, model, comments or view-updates requests. (`modules/vsums/usecases/InconsistencyUseCases.java:41-66`, `modules/vsums/usecases/PropagationTaskUseCases.java:121`)
- Parking the same task again returns the existing OPEN record, but captures the model snapshot again, overwrites the stored one and stores an additional view update; it is not free of side effects. (`modules/vsums/usecases/InconsistencyUseCases.java:85-88`, `modules/vsums/usecases/PropagationTaskUseCases.java:104-115`)
- The lock can become permanent. If the parked view is closed (`DELETE /api/v1/views/{viewId}` is not blocked) or the VSUM is evicted after another task fails, answers to the task return 404 `View not found for task: …`. The item stays OPEN and keeps the VSUM blocked (409) until a server restart (then FAILED on the next list/get) or VSUM deletion. The worker thread stays blocked as well (feature 004 Edge Cases). `ASYNC-PROPAGATION.md:164` requires clients to leave the server view open. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:136-137`, `modules/vsums/async/AsyncPropagationService.java:107-110`, `modules/vsums/usecases/PropagationTaskUseCases.java:53-56`) [NEEDS CLARIFICATION: should the server protect the parked view from closing, or release the item when its view disappears?]
- The one-OPEN-per-VSUM rule is a check followed by an insert, without a database constraint or lock; the entity comment says only that at most one OPEN row "should" exist. Two concurrent parks of different tasks of one VSUM could both succeed. (`modules/vsums/usecases/InconsistencyUseCases.java:77-100`, `modules/vsums/model/entities/OpenInconsistency.java:14`; derived from code, not tested)
- `title` has no column length, so the JPA default VARCHAR(255) applies, and the title is the full question text. A question longer than 255 characters probably cannot be stored, and the park request then fails with 400 through the generic exception handler. (`modules/vsums/model/entities/OpenInconsistency.java:33`, `modules/vsums/usecases/PropagationTaskUseCases.java:99`, `config/GlobalExceptionHandler.java:36-41`; derived from code, not tested)
- Failure to capture the model snapshot while parking is ignored; the record is created without snapshot. (`modules/vsums/usecases/PropagationTaskUseCases.java:104-118`)
- Model snapshot source order: (1) resource set committed by the OPEN task, (2) live open view of an OPEN item, (3) snapshot captured at park time, (4) latest stored view update of the VSUM, (5) for OPEN items: 404; (6) for closed items: live view if still registered, else 404. (`modules/vsums/usecases/InconsistencyUseCases.java:214-298`)
- `snapshotTimestamp` is the request time for sources 1, 2 and 6, the park time (`createdAt`) for source 3 and the view-update timestamp for source 4. For source 4 the note contains the suffix ` View type '<name>'.` twice. (`modules/vsums/usecases/InconsistencyUseCases.java:226,242,257,284,309-310,340`)
- Source 2 serializes the live parked view while the worker thread waits on it, although code comments elsewhere avoid live access while propagation is parked (`modules/vsums/usecases/InconsistencyUseCases.java:232-248,267`, `modules/vsums/usecases/InconsistencyVisualizationUseCases.java:46`). Whether this read is safe is not tested.
- Context element ids are random per request and not stable across calls; element order follows the selector's hash map and is not stable either. Roles are a heuristic on the element's EPackage name: contains `amalthea` or `system`, or equals `model` → source; contains `ascet`, `root` or `model2` → target; otherwise context. (`modules/vsums/usecases/InconsistencyVisualizationUseCases.java:103,143,223-240`, `modules/vsums/model/services/ViewService.java:135`)
- Context for a RESOLVED/FAILED item loads the VSUM and creates a selector on the live model; load or selector errors return an empty context with a note, not an error. (`modules/vsums/usecases/InconsistencyVisualizationUseCases.java:58-83`)
- Deleting the VSUM sets its OPEN inconsistency to FAILED with `resolvedAt` and the message `VSUM deleted while inconsistency was still open` (feature 001). (`modules/vsums/model/manager/VsumManager.java:92-98`)
- `involvedMetamodels` is derived from the `.ecore` package names in the provider folder of the VSUM's metamodel, independent of the question; errors yield an empty list. (`modules/vsums/usecases/InconsistencyUseCases.java:398-404`, `modules/users/model/services/KnowledgeMetamodelCatalog.java:47-55`)

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST park a WAITING_USER_INTERACTION task as an OPEN inconsistency of its VSUM, storing VSUM id/name, task id, view id, title (question message or `Pending user interaction`), message, question payload and creation time. (`modules/vsums/usecases/PropagationTaskUseCases.java:72-122`, `modules/vsums/usecases/InconsistencyUseCases.java:68-101`)
- **FR-002**: System MUST keep the worker waiting after parking so that a later answer resumes propagation. (`modules/vsums/async/AsyncTaskStatus.java:56-64`)
- **FR-003**: System MUST allow at most one OPEN inconsistency per VSUM and reject a second one from another task with HTTP 409. (`modules/vsums/usecases/InconsistencyUseCases.java:77-83`)
- **FR-004**: System MUST reject opening a view (`POST /api/v1/views`) and starting an async update (`POST /api/v1/views/{viewId}/apply-update/async`) for a VSUM with an OPEN inconsistency (HTTP 409). Synchronous commit (`PUT /api/v1/views/{viewId}`), synchronous `POST …/apply-update` and closing on views that are already open, including the parked view, are not blocked. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:80-85,108,127,136-137`, `modules/vsums/async/AsyncPropagationService.java:56-61`, `modules/vsums/controller/ViewController.java:56,70,101`)
- **FR-005**: System MUST capture a model snapshot (committed resource set, else current view content), enrich it with the entity named in the question, store it with the view type, and also store a view update. (`modules/vsums/usecases/PropagationTaskUseCases.java:104-115`, `modules/vsums/usecases/InconsistencyModelSnapshotEnricher.java:28-86`)
- **FR-006**: System MUST list inconsistencies filtered by state (default OPEN; OPEN, RESOLVED, FAILED, ALL, case-insensitive), newest first, and reject unknown states with HTTP 400. (`modules/vsums/usecases/InconsistencyUseCases.java:41-57,364-372`)
- **FR-007**: System MUST return a single inconsistency by id or HTTP 404. (`modules/vsums/usecases/InconsistencyUseCases.java:63-66,359-362`)
- **FR-008**: Before list and get (and so also when building the park response), System MUST set OPEN records whose task is unknown to FAILED with `resolvedAt` and an explanatory message. (`modules/vsums/usecases/InconsistencyUseCases.java:115-124,130-139`, `modules/vsums/usecases/PropagationTaskUseCases.java:121`)
- **FR-009**: System MUST include in each inconsistency response the VSUM metamodel name and, as `involvedMetamodels`, all Ecore package names of that metamodel's provider folder (not only the packages touched by the question). (`modules/vsums/usecases/InconsistencyUseCases.java:374-404`, `modules/users/model/services/KnowledgeMetamodelCatalog.java:47-55`)
- **FR-010**: System MUST return a model snapshot with VSUM, metamodel, view type, timestamp, origin note and encoded resource set, following the source order in Edge Cases, and enrich it on every read with the entity named in the stored message. (`modules/vsums/usecases/InconsistencyUseCases.java:214-343`)
- **FR-011**: System MUST return an empty context with a note for OPEN items and, otherwise, a graph of at most 250 elements with correspondence edges. (`modules/vsums/usecases/InconsistencyVisualizationUseCases.java:35,42-125`)
- **FR-012**: System MUST list summaries (id, VSUM id, view type, root element types, timestamp, resource-set length) of all view updates of the inconsistency's VSUM, newest first. The root element types in `selectedObjectEClassNames` are Java instance type names of the root EClasses, not EClass names. (`modules/vsums/usecases/InconsistencyUseCases.java:164-169,416-428`, `modules/vsums/model/services/ViewService.java:267-269`)
- **FR-013**: When the task of an OPEN item completes, System MUST set it RESOLVED with timestamp and close the parked view; when it fails, set it FAILED with timestamp and the error. (`modules/vsums/async/AsyncPropagationService.java:84-94,105-106`, `modules/vsums/usecases/InconsistencyUseCases.java:107-124`)
- **FR-014**: System MUST record resolver, choice and optional comment for an inconsistency, require non-blank resolver and choice (HTTP 400), set `resolvedAt` if empty, and append a resolution comment authored by the resolver. (`modules/vsums/usecases/InconsistencyUseCases.java:171-207`)
- **FR-015**: When the task of an OPEN item asks a further question after an answer, System MUST keep the item OPEN and accept the next answer through the same task. (`modules/vsums/async/ServerInteractionResultProvider.java:114-139`, `modules/vsums/async/AsyncTaskStatus.java:90-93`, `modules/vsums/usecases/PropagationTaskUseCases.java:44-66`)

### Key Entities *(include if feature involves data)*

- **Inconsistency** (table `open-inconsistencies`): VSUM id/name, task id, view id, title, message, question JSON, model snapshot + view type name, state (OPEN, RESOLVED, FAILED), created/resolved timestamps, resolver, choice, resolution comment. (`modules/vsums/model/entities/OpenInconsistency.java:17-63`, `modules/vsums/model/entities/OpenInconsistencyState.java:3-7`)
- **Inconsistency context**: transient graph of model elements `{id, displayName, eClassName, metamodelName, uri, role, parentId}` and correspondence edges `{sourceId, targetId, sourceLabel, targetLabel}`. (`modules/vsums/usecases/dtos/InconsistencyContextResponse.java:9-37`)
- **View update summary**: metadata of a stored view snapshot (feature 008). (`modules/vsums/usecases/dtos/ViewUpdateSummaryResponse.java:7-15`)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Park → answer from Hub → task completes → default list empty and RESOLVED list contains the item. Only partly evidenced: `InconsistencyParkResolveIntegrationTest.parkResolveAndCommentRoundTrip` sets RESOLVED by calling `markResolvedByTaskId` itself (`InconsistencyParkResolveIntegrationTest.java:106-107`); the automatic transition (`modules/vsums/async/AsyncPropagationService.java:84-85`) is not tested.
- **SC-002**: A second park for the same VSUM returns 409; an async update during an OPEN item returns 409 (from `InconsistencyParkResolveIntegrationTest`).
- **SC-003**: Context graphs contain at most 250 elements (`modules/vsums/usecases/InconsistencyVisualizationUseCases.java:35`).
- **SC-004**: DRAFT – No OPEN item stays visible as OPEN after its task is lost (all Hub endpoints reconcile, not only list/get). (not met as-built: only list, get and park reconcile, see FR-008)
- **SC-005**: DRAFT – Model snapshot endpoint responds in under 1 s for a snapshot of 1 MB.

## Assumptions

- Answers and resolution metadata are not tied to authenticated users; `resolvedBy` is free text (feature 007).
- The snapshot enrichment and the role heuristic target the template metamodels (`Root`/`Entity`) and the AmaltheaAscet example provider; other providers get unenriched snapshots.
- The Hub UI answers through `POST /api/v1/tasks/{taskId}/interaction` (`ASYNC-PROPAGATION.md:166`) and records metadata through `POST …/resolution` (`HUB-E2E-DEMO.md:34,54-55`). The order of the two calls is not documented and cannot be verified in this repository; the server does not enforce an order.

## API Contract (as built)

| Method | Path | Request | Response | Status codes | Source |
|---|---|---|---|---|---|
| POST | `/api/v1/tasks/{taskId}/inconsistent` | – | Inconsistency | 200; 404 task/view missing; 409 not waiting or VSUM already has another OPEN item | `modules/vsums/controller/PropagationTaskController.java:35-38` |
| GET | `/api/v1/inconsistencies?state=` | query `state` optional | `[Inconsistency]` | 200; 400 unknown state | `modules/vsums/controller/InconsistencyController.java:21-26` |
| GET | `/api/v1/inconsistencies/{id}` | – | Inconsistency | 200; 404 | `modules/vsums/controller/InconsistencyController.java:28-31` |
| GET | `/api/v1/inconsistencies/{id}/context` | – | `{inconsistencyId, vsumId, vsumName, metamodelName, viewTypeName, note, elements[], correspondences[]}` | 200; 404 | `modules/vsums/controller/InconsistencyController.java:33-36` |
| GET | `/api/v1/inconsistencies/{id}/model` | – | `{inconsistencyId, vsumId, vsumName, metamodelName, viewTypeName, snapshotTimestamp, note, encodedResourceSet}` | 200; 404 no snapshot; 500 live view unreadable | `modules/vsums/controller/InconsistencyController.java:38-41` |
| POST | `/api/v1/inconsistencies/{id}/resolution` | JSON `{resolvedBy, choice, comment?}` | Inconsistency | 200; 400 missing fields; 404 | `modules/vsums/controller/InconsistencyController.java:57-63` |
| GET | `/api/v1/inconsistencies/{id}/view-updates` | – | `[{id, vsumId, viewTypeName, selectedObjectEClassNames[], timestamp, resourceSetLength}]` | 200; 404 | `modules/vsums/controller/InconsistencyController.java:65-68` |

Inconsistency = `{id, vsumId, taskId, viewId, vsumName, metamodelName, title, message, interaction{}, state, createdAt, resolvedAt, resolvedBy, resolutionChoice, resolutionComment, involvedMetamodels[]}` (`modules/vsums/usecases/dtos/OpenInconsistencyResponse.java:10-27`). Comment endpoints: feature 006.

**Payload formats**:

- `interaction` is `{eClass: "<nsURI>#//<EClass name>", message?, choices?}` (`choices` only for single- and multi-selection questions), or `{}` if no question was pending. Unlike the task status, it carries no `validationError`. (`modules/vsums/usecases/PropagationTaskUseCases.java:86-88,163-177`)
- `encodedResourceSet` is a JSON string whose content is a JSON array of resources `[{uri, content: {eClass, …}}]` (same format as `POST /api/v1/views`); clients must parse it separately. (`VitruviusServer-openapi.yaml:925-927`, `modules/vsums/usecases/InconsistencyModelSnapshotEnricher.java:44-61`)
- Context `elements[]` and `correspondences[]` use the field names under Key Entities; `viewTypeName` is null for empty contexts. (`modules/vsums/usecases/dtos/InconsistencyContextResponse.java:19-36`, `modules/vsums/usecases/InconsistencyVisualizationUseCases.java:199-210`)
- Timestamps are ISO-8601 strings. (`config/JacksonConfig.java:16`)
- Errors: the body is the bare reason text (for example `Unknown state 'x'; use OPEN, RESOLVED, FAILED, or ALL`), not a JSON object. Every other exception, such as a malformed `{id}` or an unreadable request body, yields 400 with the exception message instead of 404 or 500. (`config/GlobalExceptionHandler.java:29-41`)

**Discrepancies with `VitruviusServer-openapi.yaml` and docs**:

- `POST /api/v1/inconsistencies/{id}/resolution` is implemented and tested but missing in the OpenAPI file; it is mentioned in `HUB-E2E-DEMO.md:34`.
- OpenAPI describes `/model` as "the latest persisted view resource set" (`VitruviusServer-openapi.yaml:295`); the code prefers the in-memory committed resource set and the live view, and may answer 500.
- OpenAPI describes `/context` as returning elements and correspondences (`VitruviusServer-openapi.yaml:273`); for OPEN items (the main Hub use case) the code always returns empty lists.
- OpenAPI has no 400 for an unknown `state` value (`VitruviusServer-openapi.yaml:227-247`).
- `ASYNC-PROPAGATION.md:62` says `GET /v1/inconsistencies` returns "open inconsistencies only"; the code supports state filters (as `ASYNC-PROPAGATION.md:198` and OpenAPI describe).
- Restart behaviour: docs say rows stay OPEN (`ASYNC-PROPAGATION.md:173`, `HUB-E2E-DEMO.md:80-86`); code sets them FAILED.
- `HUB-E2E-DEMO.md:74-76` says to reopen the VSUM and see **Update** blocked; the code already rejects reopening the view with 409 (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:80-85`).
- OpenAPI documents 404 for park only as "Task not found" (`VitruviusServer-openapi.yaml:456-457`); the code also returns 404 when the task's view is gone (`modules/vsums/usecases/PropagationTaskUseCases.java:81-84`).
- OpenAPI describes `involvedMetamodels` as packages "involved in this inconsistency" (`VitruviusServer-openapi.yaml:788-790`); the code returns all packages of the metamodel's provider (FR-009).
- OpenAPI names the view-update field `selectedObjectEClassNames` (`VitruviusServer-openapi.yaml:834-837`); it holds Java instance type names (`modules/vsums/model/services/ViewService.java:267-269`).
