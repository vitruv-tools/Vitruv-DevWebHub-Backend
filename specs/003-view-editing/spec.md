# Feature Specification: View Retrieval and Model Editing

**Feature Branch**: `003-view-editing` (none created)

**Created**: 2026-11-23

**Status**: Extracted (as-built)

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. All HTTP paths are served below the context path `/api` (`remote/src/main/resources/application.yaml:4`).

> **Revised 2026-11-24** after an independent review against the code at 06856f2: propagation moved from apply-update to the PUT commit, the commit's disk writes, payload formats and stale-view behaviour were added, the unknown-object-id case was corrected, and overstated test claims were narrowed.

> **Updated 2026-12-01** to backend main fa9c47f: behaviour unchanged; main uses Vitruv 4.0.2 instead of 4.0.2-SNAPSHOT, so javap evidence is marked "checked on 06856f2", and the file-write fix proposed in open PR #42 is noted.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Select model elements and open a view (Priority: P1)

A modeller picks a view type of a VSUM, receives the selectable root elements, chooses some of them and opens a view. The view content is returned as a JSON resource set that the editor can display and modify.

**Why this priority**: Viewing a model is the entry point of all editing.

**Independent Test**: Create a VSUM, create a selector for view type `default`, open a view on the `System` element and compare the returned resource set with a fixture.

**Acceptance Scenarios**:

1. **Given** a VSUM based on `SystemRootVsum`, **When** the client creates a selector for view type `default`, **Then** the response contains a selector id and two selectable objects, each with a generated object id (`_id`) and an `eClass` of the template metamodel. *(covered: `VsumControllerTest.test` asserts the count and the `eClass` prefix of both objects; `ViewControllerTest.test` parses the selector id and one object's `_id`; `_id` is not asserted for every object, `VsumControllerTest.java:82-86`, `ViewControllerTest.java:111-115`)*
2. **Given** a selector and one selected object id, **When** the client opens a view, **Then** the response contains a new view id and the view's resource set, equal to the expected initial fixture. *(covered: `ViewControllerTest.test`)*
3. **Given** the VSUM has an OPEN inconsistency (feature 005), **When** the client opens a view, **Then** the request is rejected with HTTP 409. *(not covered by tests)*
4. **Given** another view of the same VSUM is still registered, **When** the client opens a new view, **Then** the older views of that VSUM are closed first. *(not covered by tests)*

---

### User Story 2 - Commit edits and propagate them synchronously (Priority: P1)

The modeller edits the view in the client and submits the modified resources. During this commit the server derives the changes by comparing states and propagates them through the VSUM's consistency rules, which also saves the models to VSUM storage. On request (apply-update) it then refreshes the view from the VSUM, stores a snapshot and returns the updated view content. (`modules/vsums/model/services/ViewService.java:231-233,300-301`; per javap of `tools.vitruv.framework.views` 4.0.2-SNAPSHOT [checked on 06856f2], `IdentityMappingViewType.commitViewChanges` calls `ChangeableViewSource.propagateChange` and `BasicView.update()` only calls `ViewCreatingViewType.updateView`; the code itself speaks of "commit-time reactions", `modules/vsums/controller/ViewController.java:79-81`)

**Why this priority**: This is the core editing loop.

**Independent Test**: Commit a modified resource set, call apply-update, and compare the result with the expected fixture.

**Acceptance Scenarios**:

1. **Given** an open view, **When** the client commits a modified resource set, **Then** the derived change is propagated through the VSUM and the response is HTTP 200 with the serialized derived change (a JSON object, see Payload formats) or `[]` if nothing changed. (`modules/vsums/model/services/ViewService.java:231-233`, `modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:112-117`) *(covered: `ViewControllerTest.test` checks status 200 only)*
2. **Given** committed changes, **When** the client calls apply-update, **Then** the view is refreshed from the VSUM (no propagation), a snapshot of the view is stored, and the updated resource set is returned (equal to the fixture). (`modules/vsums/model/services/ViewService.java:300-328`) *(covered: `ViewControllerTest.test` checks the returned resource set only; storing the snapshot is not asserted, `ViewControllerTest.java:53-61`)*
3. **Given** a committed resource that matches no resource of the open view (neither full URI nor last path segment), **When** the client commits, **Then** the request fails with HTTP 400 and `Cannot match committed resource to open view: <uri>`, where `<uri>` is the server-side file URI after the id transformation; the resource has already been written to disk (see Edge Cases). (`modules/vsums/model/services/ViewService.java:204-207`, `common/utils/json/deserializer/ResourceSetDeserializer.java:42-49`) *(not covered by tests)*
4. **Given** committing or propagating the change throws a runtime exception (rejection by the view type or a failing consistency rule), **When** the client commits, **Then** the request fails with HTTP 400 and a message starting with `Changes rejected:`; `Error`s such as `AssertionError` are not wrapped. (`modules/vsums/model/services/ViewService.java:231-236`) *(not covered by tests)*

---

### User Story 3 - Close a view and reopen it later (Priority: P2)

The modeller closes a view. Reopening the VSUM later, even after it was unloaded from memory, shows the last propagated state.

**Why this priority**: Resource cleanup and continuity of work.

**Independent Test**: Close a view, reopen it, unload the VSUM, reopen again and compare with the propagated state.

**Acceptance Scenarios**:

1. **Given** an open view, **When** the client closes it, **Then** HTTP 200 is returned. *(covered: `ViewControllerTest.test`)*
2. **Given** a closed view after a propagated update, **When** the client opens a new view of the same VSUM, **Then** the content equals the previously propagated state. *(covered: `ViewControllerTest.test`)*
3. **Given** the VSUM was evicted from memory, **When** a view is opened again, **Then** the content still contains the propagated state. Two mechanisms can provide it: the commit already saved the propagated models to VSUM storage (per javap of `tools.vitruv.framework.vsum` 4.0.2-SNAPSHOT [checked on 06856f2], `VirtualModelImpl.propagateChange` calls `save()`), and the stored snapshot is replayed on load (feature 008, `modules/vsums/model/manager/VsumManager.java:77,145-160`). *(covered: `ViewControllerTest.test` with a string-containment check that does not distinguish the two mechanisms, `ViewControllerTest.java:82-87`)*

---

### Edge Cases

- Unknown view type name when creating a selector → HTTP 400 `View type not found: <name>`. (`modules/vsums/model/services/ViewService.java:118-121`)
- Unknown or already used selector id → HTTP 400 `Selector not found: <id>`; a selector is consumed when a view is opened. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:63-67,92`)
- Empty `selectedObjectIds` → HTTP 400 `No selected objects found for selector: <selectorId>`. An unknown object id maps to `null`, and Vitruv rejects it with HTTP 400 `given object null must be contained in the selector elements`. By then all other views of the VSUM have already been closed, and the selector stays registered. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:69-78,87,89`, `modules/vsums/model/services/ViewService.java:154-156`; per javap of `tools.vitruv.framework.views` 4.0.2-SNAPSHOT [checked on 06856f2], `AbstractViewSelection.setSelected` → `checkIsSelectable` → `checkState`) A missing `selectorId` or `selectedObjectIds` fails with a `NullPointerException` and HTTP 400 (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:63,69`, `modules/vsums/model/manager/SelectorManager.java:21`) (derived from code, not run). [NEEDS CLARIFICATION: should unknown ids be rejected before the other views are closed? `VitruviusServer-openapi.yaml:665-681` declares all three fields nullable and says nothing about unknown ids.]
- Selectors that are never used to open a view stay in memory indefinitely (no expiry). Evicting or deleting the VSUM does not remove its selectors; opening a view with such a selector uses the evicted in-memory VSUM. A selector is consumed only by a successful open. (`modules/vsums/model/manager/SelectorManager.java:21,43-55`, `modules/vsums/model/manager/VsumManager.java:91-114`, `modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:80,89,92`)
- The `vsumId` in the open-view request only selects the routing strategy (internal or proxied VSUM, feature 009); the VSUM actually used is the one the selector belongs to. (`modules/vsums/usecases/ViewUseCases.java:62-65`, `modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:80`) *Since spec 006 PR 2.2 there is no proxied VSUM; the `vsumId` is not used.*
- Opening a view closes every other open view of the same VSUM, so two users cannot hold views of one VSUM at the same time. This also closes a view on which an async propagation task is RUNNING or WAITING_USER_INTERACTION; only an OPEN inconsistency blocks the open (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:81-87`). [NEEDS CLARIFICATION: intended single-editor-per-VSUM policy or workaround? Code comment says it drops stale views after failed closes (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:86-87`); no documentation states the policy.]
- Commit, update or close on an unknown view id → HTTP 400 `View not found: <id>` (commit/update); close of an unknown id succeeds silently. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:136-146`, `modules/vsums/model/manager/ViewManager.java:59-63`)
- A synchronous commit whose consistency rules ask the user a question does not reach the user. apply-update cannot ask, because it does not propagate.
  - **No async task active anywhere on the server:** the question goes to `TestUserInteraction` from Vitruv's test utilities, which has no prepared answers and throws `AssertionError` (per javap of `tools.vitruv.change.testutils.integration` 4.0.2-SNAPSHOT [checked on 06856f2], `TestUserInteraction$ResultProvider.requireMatchingInteraction`). As an `Error` it is not wrapped as `Changes rejected:` (`modules/vsums/model/services/ViewService.java:234` catches `RuntimeException` only). The HTTP status depends on how Spring handles `Error`s, likely 400 through `config/GlobalExceptionHandler.java:36-41` (derived from code, not run).
  - **Exactly one async task active:** the question is attached to that task, possibly one of another VSUM, and the HTTP request blocks until the question is answered.
  - **Two or more async tasks active:** the commit fails with `UnsupportedOperationException`.
  
  (`modules/vsums/async/VitruviusInteractionResultProvider.java:22-23,95-103`, `modules/vsums/async/PropagationTaskRegistry.java:73-84`, `modules/vsums/async/ServerInteractionResultProvider.java:43-49`)
  
  [NEEDS CLARIFICATION: intended behaviour? `ASYNC-PROPAGATION.md:73` says sync propagation "auto-confirms via TestUserInteraction"; the OpenAPI text for the commit (`VitruviusServer-openapi.yaml:150`) says nothing about interactions.]
- A synchronous update after the VSUM record was deleted outside the API (or concurrently) still returns the resource set but stores no snapshot. Deletion through the API closes the VSUM's views first, so a later update fails with `View not found`. (`modules/vsums/model/services/ViewService.java:309-316`, `modules/vsums/model/manager/VsumManager.java:91-92`)
- A synchronous commit via PUT saves the propagated models to VSUM storage but stores no snapshot; only apply-update stores one. (`modules/vsums/model/services/ViewService.java:183-239,300-328`; per javap of `tools.vitruv.framework.vsum` 4.0.2-SNAPSHOT [checked on 06856f2], `VirtualModelImpl.propagateChange` calls `save()`)
- Deserializing a commit body saves every submitted resource as JSON to its resolved file URI before the resources are matched:
  - `/example.model` and `/example.model2` resolve to the VSUM's live model files, which are overwritten with JSON.
  - Other relative URIs resolve below the VSUM folder; `..` segments are not rejected.
  - Absolute URIs are used as given.
  - Unmatched resources are written and only then rejected with 400.
  - If the subsequent propagation does not save that model again (for example because there is no change or the change is rejected), the file stays JSON. On the next load, `VsumManager` treats non-XMI storage as corrupt and quarantines it (`modules/vsums/model/manager/VsumManager.java:116-130`).
  
  (`common/utils/json/deserializer/ResourceSetDeserializer.java:41-49`, `common/utils/json/IdTransformation.java:78-103`, `common/utils/json/JsonMapper.java:50`) (derived from code, not run)
  
  [NEEDS CLARIFICATION: defect and security risk (unauthenticated file write outside the VSUM folder; live model file replaced by JSON). Is writing to disk during deserialization intended, and which URIs may a client submit?]
  
  Unchanged in main fa9c47f. A fix is proposed in open PR #42 (`fix/resource-set-file-write`, commit 70768bf, based on main fa9c47f): resources stay in memory, and URIs with `..`, backslashes, a non-`file` scheme or a path outside the VSUM folder are rejected with 400 `Invalid resource URI: <uri>`. It differs from joint 002 FR-026 in five points: absolute `file:` URIs inside the VSUM folder are accepted (FR-026: relative only); URIs are not checked against the resources of the open view; the error is bare text, not code `INVALID_RESOURCE_URI`; URIs that the id transformation leaves relative (`temp`, anything containing `cache`) pass unchecked, but are never written; the legacy copy `common/json/deserializer/ResourceSetDeserializer.java` is unchanged (joint 005 FR-015 deletes it).
- Commit does not refresh the view; after propagation the view is only marked outdated. A second commit before apply-update is compared against the pre-commit view state, so the earlier changes are derived and propagated again. (`modules/vsums/model/services/ViewService.java:193-194`; per javap of `tools.vitruv.framework.views` 4.0.2-SNAPSHOT [checked on 06856f2], `IdentityMappingViewType.commitViewChanges` applies the change to a copied resource set and `BasicView.finishedChangePropagation` only sets the outdated flag) (derived from code, not run)
- Synchronous commit and apply-update do not check for an OPEN inconsistency. A view left open by a parked async task can therefore still be committed synchronously, bypassing the Hub. The check exists only on open and on async start. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:81,108-130`, `modules/vsums/async/AsyncPropagationService.java:57,86-94`)

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST create a selector for a VSUM and view type name, assign a random id to the selector and to each selectable element, and return `{id, selectableObjects}` where `selectableObjects` is always a JSON array. (`modules/vsums/usecases/ViewUseCases.java:41-50`, `modules/vsums/model/services/ViewService.java:117-143`)
- **FR-002**: System MUST keep selectors in memory until a view is opened successfully with them; failed opens, VSUM eviction and VSUM deletion do not remove them. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:46,92`, `modules/vsums/model/manager/VsumManager.java:91-114`)
- **FR-003**: System MUST open a view for the selected elements of a selector and return `{id, resourceSet}`, where `resourceSet` is a JSON copy of the view's resources. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:62-102`, `modules/vsums/model/services/ViewService.java:153-167`)
- **FR-004**: System MUST reject opening a view with HTTP 409 while the VSUM has an OPEN inconsistency. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:80-85`)
- **FR-005**: System MUST close and unregister all other views of the same VSUM before opening a new one. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:86-87`, `modules/vsums/model/manager/ViewManager.java:74-80`)
- **FR-006**: System MUST accept modified resources for an open view and match each submitted resource to the view by URI or by last URI segment. View resources that are not submitted stay unchanged, and resources cannot be added or deleted. System MUST derive changes by state comparison and propagate them through the VSUM's consistency rules, saving the models to VSUM storage. (`modules/vsums/model/services/ViewService.java:183-239,346-367`; per javap of the Vitruv 4.0.2-SNAPSHOT [checked on 06856f2] jars, `IdentityMappingViewType.commitViewChanges` calls `ChangeableViewSource.propagateChange`, and `VirtualModelImpl.propagateChange` calls `save()`)
- **FR-007**: System MUST return the serialized derived change on commit as a JSON object (see Payload formats), or the JSON array `[]` if no change was detected. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:108-121`, `common/utils/json/serializer/VitruviusChangeSerializer.java:25-48`)
- **FR-008**: System MUST report any runtime exception thrown while committing or propagating the derived change (rejection by the view type or a failing consistency rule) with a message prefixed `Changes rejected:`; `Error`s are not wrapped. (`modules/vsums/model/services/ViewService.java:231-236`)
- **FR-009**: System MUST, on apply-update, refresh the view from the VSUM (`view.update()`, which does not propagate), store a snapshot of the view (view type, Java instance type names of the root objects' classes, resource set, timestamp) and return the updated resource set. (`modules/vsums/model/services/ViewService.java:300-328`; per javap of `tools.vitruv.framework.views` 4.0.2-SNAPSHOT [checked on 06856f2], `BasicView.update()` only calls `ViewCreatingViewType.updateView`)
- **FR-010**: System MUST close and unregister a view on request; closing an unknown view id is a no-op. (`modules/vsums/model/manager/ViewManager.java:59-69`)
- **FR-011**: System MUST route selector, view, commit, update and close operations to the external Vitruv server when the id belongs to the proxied VSUM (feature 009). (`modules/vsums/usecasesimpls/UseCasesStrategySelectorImpl.java:49-55`) *Removed by spec 006 PR 2.2 (Vitruv-Server bridge, feature 009).*

### Key Entities *(include if feature involves data)*

- **Selector**: transient choice set for one view type of one VSUM; maps generated object ids to model elements. (`modules/vsums/model/wrapper/SelectorWrapper.java:27-33`)
- **View**: transient editable projection of a VSUM with an id and a copied resource set. (`modules/vsums/model/wrapper/ViewWrapper.java:21-26`)
- **Resource set (JSON)**: array of `{uri, content}` resources used for view content, commits and results; encoding under Payload formats. (`common/utils/json/serializer/ResourceSetSerializer.java:31-39`, `VitruviusServer-openapi.yaml:131,150`)
- **View snapshot (view update)**: persisted result of a propagation, see feature 008. (`modules/vsums/model/entities/ViewUpdate.java:32-59`)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: For the `SystemRootVsum` test provider, a selector offers exactly 2 selectable objects (from `VsumControllerTest.test`).
- **SC-002**: Open → commit → apply-update → close → reopen yields resource sets equal to the fixtures `INITIAL` and `FIRST_UPDATE_RESPONSE`; after evict → reopen the resource set contains `FIRST_UPDATE_RESPONSE` (string containment). (from `ViewControllerTest.test`, `ViewControllerTest.java:43,61,76,87`)
- **SC-003**: Configuration, not an outcome: maximum request size 100 MB for multipart uploads (`remote/src/main/resources/application.yaml:15-16`); no other request-size limit is configured for JSON bodies.
- **SC-004**: DRAFT – Opening a view of a VSUM with 1,000 elements responds in under 2 s.
- **SC-005**: DRAFT – Target, not as-built: a commit on a view that was implicitly closed by another user's open returns a clear not-found status instead of 400.

## Assumptions

- The client sends the modified view resources on commit (state-based change derivation, not change recording); only submitted resources are compared (`modules/vsums/model/services/ViewService.java:201-213`).
- Clients call apply-update after every commit before committing again; the server does not enforce this (see Edge Cases).
- Views, selectors and their ids live in memory only; a restart invalidates them.
- No authorization: any client can commit to any open view id it knows.

## API Contract (as built)

| Method | Path | Request | Response | Status codes | Source |
|---|---|---|---|---|---|
| POST | `/api/v1/vsums/{vsumId}/view-types/{viewTypeName}/selectors` | – | JSON `{id, selectableObjects:[{_id, eClass, ...}]}` (string built by hand) | 200; 400 unknown VSUM/view type | `modules/vsums/controller/VsumController.java:104-107` |
| POST | `/api/v1/views` | JSON `{vsumId, selectorId, selectedObjectIds:[uuid]}` | JSON `{id, resourceSet:[{uri, content}]}` | 200; 400 selector/selection errors (including unknown object ids); 409 open inconsistency | `modules/vsums/controller/ViewController.java:42-45` |
| PUT | `/api/v1/views/{viewId}` | JSON resource set (`application/json` required) | Derives and **propagates** the change; returns the JSON object of the derived change, or `[]` | 200; 400 unknown view, malformed body, unmatched resource, rejected or failed propagation | `modules/vsums/controller/ViewController.java:56-59`, `modules/vsums/model/services/ViewService.java:183-239` |
| POST | `/api/v1/views/{viewId}/apply-update` | – | Refreshes the view (no propagation) and returns the JSON resource set | 200; 400 unknown view or update failure (e.g. closed view) | `modules/vsums/controller/ViewController.java:70-73`, `modules/vsums/model/services/ViewService.java:300-328` |
| DELETE | `/api/v1/views/{viewId}` | – | empty | 200 (also for unknown id); 400 close failure | `modules/vsums/controller/ViewController.java:101-104` |

The async variant `POST /api/v1/views/{viewId}/apply-update/async` is specified in feature 004.

Error bodies are the plain exception message (400) or the reason of a `ResponseStatusException`. The 409 on open reads `VSUM has an open inconsistency; resolve it in the Hub before opening this VSUM again`. (`config/GlobalExceptionHandler.java:29-41`, `modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:82-84`) Because the generic handler catches every `Exception`, framework errors such as an unsupported Content-Type or HTTP method are likely answered with 400 instead of 415/405 (`config/GlobalExceptionHandler.java:36-41`) (derived from code, not run).

### Payload formats

- **Resource set:** JSON array of `{"uri": <string>, "content": <emfjson resource>}`. (`common/utils/json/serializer/ResourceSetSerializer.java:31-39`)
  - `uri` is relative to the VSUM storage folder (e.g. `/example.model`); the file names `example.model` and `example.model2` are hard-coded and always map to the VSUM folder (`common/utils/json/IdTransformation.java:27,50-70,85-90`).
  - In `content`, `eClass` is `<nsURI>#//<EClass>` and `_id` is the EMF URI fragment (`/` for the root, `//@components.0` for contained objects).
  - Objects without `_id` are accepted on commit as new objects. (`common/utils/json/JsonMapper.java:59-60`, fixtures in `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/controller/ViewControllerTest.java:130-180`)
- **Selector:** `{"id": "<uuid>", "selectableObjects": [...]}`, built by string concatenation; a JSON object result is wrapped in `[...]`. Each entry is a full copy (`EcoreUtil.copyAll`) of a selectable root element including its contents, with `_id` set to a generated UUID. The controller declares no `produces` type, so Spring chooses the Content-Type, likely `text/plain` (derived from code, not run). (`modules/vsums/usecases/ViewUseCases.java:41-50`, `modules/vsums/model/services/ViewService.java:126-140`, `modules/vsums/controller/VsumController.java:104-107`)
- **Open view:** `{"id": "<uuid>", "resourceSet": <resource set>}`. (`modules/vsums/usecases/ViewUseCases.java:62-65`)
- **Commit result:** `[]` (an array) when no change was derived. Otherwise a JSON **object** `{"changeType": "COMPOSITE", "vChanges": [<change>, ...]}`, where each inner change is serialized by the same rules; a transactional change becomes `{"changeType": "TRANSACTIONAL", "eChanges": <emfjson resource of the EChanges>, "uInteractions": [...]}`. (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:112-117`, `common/utils/json/serializer/VitruviusChangeSerializer.java:25-48`, `common/utils/json/ChangeType.java`)

**Discrepancies with `VitruviusServer-openapi.yaml`**:

- Selector response: OpenAPI declares `200` with schema `string` and media type `*/*` (`VitruviusServer-openapi.yaml:120-126`); the code returns a JSON object (built as a string, no explicit content type).
- OpenAPI documents no 400/409 responses for these operations (`VitruviusServer-openapi.yaml:128-205`); the code returns 409 on open with an OPEN inconsistency and 400 for all other errors.
- OpenAPI calls the commit result "an array of eChanges, vChanges, and uInteractions" (`VitruviusServer-openapi.yaml:150`); the code returns the array `[]` for no change, otherwise a JSON object `{changeType, vChanges}` (see Payload formats).
- OpenAPI says apply-update "Applies updates synchronously (blocks until propagation completes)" (`VitruviusServer-openapi.yaml:190`); propagation actually completes during PUT, and apply-update only refreshes the view (FR-006, FR-009).
- OpenAPI declares `vsumId`, `selectorId` and `selectedObjectIds` nullable (`VitruviusServer-openapi.yaml:665-681`); a missing `selectorId` or `selectedObjectIds` fails with 400 (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:63,69`) (derived from code, not run).
- `ViewControllerTest.test` asserts that `GET /v1/views/{viewId}` returns 4xx after closing; no GET endpoint for views exists, so this assertion is satisfied by the missing route rather than by the close (`remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/controller/ViewControllerTest.java:67-69`).
