# Feature Specification: Model Persistence, Storage Recovery and State Replay

**Feature Branch**: `008-model-persistence` (none created)

**Created**: 2026-11-23

**Status**: Extracted (as-built)

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. This feature has no HTTP endpoints of its own; it defines how data behind features 001–007 is stored.

> **Revised 2026-11-24** after an independent review against the code at 06856f2: corrected when snapshots are written and how replay works, added the post-restart blocking of VSUMs with an OPEN inconsistency and its reconciliation on Hub list/get, specified the snapshot format and detection heuristics, withdrew FR-012 as a requirement, and corrected overstated test-coverage claims.

> **Updated 2026-12-01** to backend main fa9c47f: tests now use an in-memory H2 database, and the comment-tag table of feature 006 is listed.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - My models survive a server restart (Priority: P1)

A modeller propagates changes, the server is restarted (or the VSUM is unloaded), and the next time the VSUM is opened the last propagated state is shown.

**Why this priority**: Losing models would make the server unusable for real work.

**Independent Test**: Propagate a change, evict the VSUM from memory, open a view again and compare.

**Acceptance Scenarios**:

1. **Given** a propagated update, **When** the VSUM is evicted and a view is reopened, **Then** the view content contains the propagated state. *(covered: `ViewControllerTest.test`)*
2. **Given** a VSUM is accessed for the first time after start, **When** it is loaded, **Then** its model folder is resolved, the provider initializes the virtual model from that folder, and the most recent stored view snapshot is replayed (FR-008). *(executed but not asserted: in `ViewControllerTest.test` the reload after `evictVsum` runs the replay, but the models are already on disk, so the replay diff is empty and nothing is committed; the test cannot tell replay from disk persistence (derived from code, not run); `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/controller/ViewControllerTest.java:82-87`, `modules/vsums/model/services/ViewService.java:215-218`)*
3. **Given** replay triggers consistency questions and the provider forwards the server's interaction bridge (feature 002), **When** replay runs, **Then** questions are answered automatically with defaults instead of waiting for a user. *(default answers covered: `StateReplayInteractionResultProviderTest`, `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/async/StateReplayInteractionResultProviderTest.java:21-54`; the routing to these answers during replay, `modules/vsums/async/VitruviusInteractionResultProvider.java:95-98`, and replay itself are not covered)*
4. **Given** an OPEN inconsistency whose propagation task was lost by a server restart, **When** the VSUM is opened in the editor before anyone lists or gets inconsistencies, **Then** opening a view and starting an async update fail with HTTP 409. The first `GET /api/v1/inconsistencies` (any `state`) or `GET /api/v1/inconsistencies/{id}` sets every OPEN row whose task is unknown to FAILED with the message `Propagation task lost after server restart. Go to the editor, apply an update, and park a new inconsistency.`, which unblocks the VSUM; opening the editor alone does not trigger this reconciliation (see feature 005). (`modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:81-84`, `modules/vsums/async/AsyncPropagationService.java:57-61`, `modules/vsums/usecases/InconsistencyUseCases.java:41-42,63-64,126-139`, `modules/vsums/controller/InconsistencyController.java:21-31`) *(not covered by tests)*

---

### User Story 2 - A damaged model folder does not block the VSUM (Priority: P2)

If model files on disk are corrupted (e.g. JSON written into an XMI model file, unreadable XML, or an incomplete pair of model files), the server sets the damaged folder aside and continues with a clean folder instead of failing every request.

**Why this priority**: Recovery from earlier bugs and crashes during development and demos.

**Independent Test**: Place damaged files in a storage folder and resolve/load the VSUM.

**Acceptance Scenarios**:

1. **Given** a model file (`.model`, `.model2`, `.xmi`, up to depth 3) whose first non-blank character is `{` or `[`, **When** the storage path is resolved, **Then** the folder is moved to `.corrupt/<folder>-<UTC yyyyMMdd-HHmmss>` and a fresh folder path is returned. *(partly covered: detection only for `example.model` at depth 1 starting with `{`, `VsumStorageHealthTest.detectsJsonWrittenIntoModelFile`; the move to `.corrupt/` by `VsumStoragePathResolverTest.quarantinesJsonModelFolderAndReturnsFreshPath`, which does not assert the timestamp format; `.model2`, `.xmi`, depth 2–3 and `[` not covered; `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/model/manager/VsumStorageHealthTest.java:19-24`, `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/model/manager/VsumStoragePathResolverTest.java:55-69`)*
2. **Given** only one of `example.model` / `example.model2` exists, **When** the VSUM loads, **Then** the two model files, the correspondence/model index files and the consistency metadata are deleted and all stored view snapshots of the VSUM are discarded. *(detection and deletion of `example.model` covered: `VsumStorageHealthTest.detectsIncompleteModelPair`, `VsumStorageHealthTest.java:35-41`; deletion of the index files and metadata and the discarding of snapshots not covered)*
3. **Given** initialization fails with an XML parse error, **When** the VSUM loads, **Then** the folder is quarantined and initialization is retried once with a fresh folder. *(detection covered: `VsumStorageHealthTest.recognizesPrologParseErrors`; retry not covered)*
4. **Given** replay fails with a dangling-proxy error, **When** the VSUM loads, **Then** stored snapshots of that VSUM are deleted and loading continues. *(detection covered: `VsumStorageHealthTest.recognizesDanglingProxyErrors`)*

---

### User Story 3 - Stable model folders per VSUM (Priority: P3)

Each VSUM keeps its models in its own folder below the storage root, named after metamodel and id, so administrators can back up or inspect them.

**Why this priority**: Operability.

**Independent Test**: Resolve paths for new and legacy folders.

**Acceptance Scenarios**:

1. **Given** no folder exists, **When** the path is resolved, **Then** `<storageRoot>/<metamodelName without whitespace>-<vsumId>` is returned; resolution does not create this folder, only the storage root (`modules/vsums/model/manager/VsumStoragePathResolver.java:34-50`). *(covered: `VsumStoragePathResolverTest.createsDeterministicFolderWhenNoneExists`, which asserts that the folder does not exist, `VsumStoragePathResolverTest.java:51`)*
2. **Given** only legacy folders that start with that prefix (random suffix), **When** the path is resolved, **Then** the most recently modified one is reused; an exact-name folder is preferred if present. *(partly covered: exact-name preference by `VsumStoragePathResolverTest.prefersStableFolderOverLegacyRandomSuffix`, reuse of a single legacy folder by `…reusesExistingFolderWithRandomSuffix`; the choice among several legacy folders is not covered, `VsumStoragePathResolverTest.java:20-28`)*
3. **Given** model URIs inside the VSUM folder, **When** resource sets are sent to or received from clients, **Then** URIs of the known model files `example.model` and `example.model2`, and relative URIs on input, are converted between storage-absolute and folder-relative form; root-change URIs in changes are converted only on input (FR-011). *(unit-level transformation covered: `IdTransformationTest`; the serializers are not tested directly)*

---

### Edge Cases

- Replay runs every time a VSUM is loaded: it opens a view of the latest stored snapshot, derives a state-based diff between the stored resource set and that view, and commits and propagates it only if the diff is not empty; then it updates and closes the replay view. It runs on the request thread that loads the VSUM, before the VSUM is cached. Questions are answered with defaults (confirmation = no, text = empty, first choice, no multi-selection), which can differ from the answers the user gave originally, and the defaults reach reactions only if the provider forwards the server's interaction bridge (feature 002). After a quarantine (User Story 2) the provider starts from a fresh folder while the snapshots are kept, so replay is the only path that restores the last state (derived from code, not run; `modules/vsums/model/manager/VsumManager.java:71-79,128-129`). [NEEDS CLARIFICATION: is replay needed when intact models are already on disk (the diff is then empty), and are default answers safe? Code: `modules/vsums/model/services/ViewService.java:57-78,200-218`, `modules/vsums/async/StateReplayInteractionResultProvider.java:16-68`, `VsumProvider/src/main/java/vitruv/tools/framework/remote/vsumprovider/VsumProvider.java:16-19`; no documentation describes replay.]
- Repair of incomplete model pairs uses the fixed file names `example.model` / `example.model2` of the template providers; other providers are never repaired. The same two names are hard-coded for URI conversion (`common/utils/json/IdTransformation.java:27`). SystemRootVsumProvider contains its own method `repairIncompleteModelPair` (seen with `javap` on `remote/src/test/resources/vsum-providers/SystemRootVsum/vsum-provider.jar`; behaviour not checked). [NEEDS CLARIFICATION: generalisation intended? `modules/vsums/model/manager/VsumStorageHealth.java:17-18,41-52`.]
- Failure detection works on exception messages anywhere in the cause chain, case-insensitively: a dangling proxy is recognised by `dangling object`, `eproxyuri` or `should not contain proxies`; an XML parse failure by `content is not allowed in prolog`, `premature end of file`, `saxparseexception`, or a `SAXParseException` in the chain (`modules/vsums/model/manager/VsumStorageHealth.java:69-84,86-104`). JSON detection reads the first non-whitespace character of `.model`, `.model2` and `.xmi` files (extension case-insensitive) up to depth 3 below the folder (`modules/vsums/model/manager/VsumStorageHealth.java:54-67,106-123`).
- Non-dangling replay errors are logged and ignored; the VSUM loads without the replayed state. (`modules/vsums/model/manager/VsumManager.java:145-160`)
- Snapshots are written per call, not per propagation: each `POST /api/v1/views/{viewId}/apply-update` stores a full copy of the view content, even when nothing changed, and the async flow stores one after the commit, after the update and when parking (FR-010). The synchronous commit `PUT /api/v1/views/{viewId}` propagates the change but stores no snapshot. Snapshots are never pruned except by the repair rules above or VSUM deletion. (`modules/vsums/controller/ViewController.java:56-73`, `modules/vsums/model/services/ViewService.java:233,260-328`; propagation inside the commit: Vitruv `IdentityMappingViewType.commitViewChanges` calls `ChangeableViewSource.propagateChange`, checked with `javap` on tools.vitruv.framework.views 4.0.2-SNAPSHOT)
- [NEEDS CLARIFICATION: do the snapshot stored right after an async commit and the one stored at park time contain the committed changes? Both serialize the server-side view before `view.update()`, and Vitruv applies a commit to view resources copied into a new resource set, so they may hold the pre-commit state (derived from code, not run; `modules/vsums/async/AsyncPropagationService.java:80-83`, `modules/vsums/usecases/PropagationTaskUseCases.java:114`, `modules/vsums/model/services/ViewService.java:244-253`).]
- Loaded VSUMs are cached in memory without limit or eviction policy; they are only evicted after certain propagation errors or by deletion. Eviction only removes the cache entry and does not dispose the virtual model: a task still running keeps using the old instance while the next access loads a second instance on the same folder (derived from code, not run). (`modules/vsums/model/manager/VsumManager.java:50,107-114`, `modules/vsums/async/AsyncPropagationService.java:95-110`)
- Concurrent first access to the same VSUM may initialize it twice (check-then-put on a concurrent map without locking; derived from code, not run). (`modules/vsums/model/manager/VsumManager.java:62-81`)
- Inconsistency rows are persistent but their propagation tasks live in memory only; after a restart a VSUM with an OPEN row stays blocked until the next Hub list or get reconciles it (User Story 1, scenario 4; `modules/vsums/async/PropagationTaskRegistry.java:13`, `modules/vsums/usecases/InconsistencyUseCases.java:126-139`).
- Runtime schema management is `ddl-auto: update`, without migrations; tests use `create-drop`. At 06856f2 tests used a separate Postgres database (`remote/src/main/resources/application.yaml:24`, `remote/src/main/resources/application-test.yaml:21,24`); since main fa9c47f they use an in-memory H2 database in PostgreSQL mode, so no database server is needed (`remote/src/main/resources/application-test.yaml:17-25`, `remote/pom.xml:136-140`, main fa9c47f). Test results on H2 may differ from Postgres, e.g. in case-sensitivity of unique constraints (not checked).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST persist VSUM records, view snapshots, inconsistencies, comments, users and user metamodels in PostgreSQL (database `vitruvius-server`, connection from environment variables). (`remote/src/main/resources/application.yaml:18-25`, entities in `modules/*/model/entities/`)
- **FR-002**: System MUST store model files of each VSUM on disk below the configured storage root (`./vsum-storage`). (`remote/src/main/resources/application.yaml:45`, `modules/vsums/model/manager/VsumManager.java:167-180`)
- **FR-003**: System MUST resolve the model folder as `<metamodel without whitespace>-<id>`, reusing the newest legacy folder with that prefix if the exact folder does not exist. (`modules/vsums/model/manager/VsumStoragePathResolver.java:30-50`)
- **FR-004**: System MUST quarantine folders containing JSON in model files to `.corrupt/` with a UTC timestamp suffix and continue with a fresh folder. (`modules/vsums/model/manager/VsumStoragePathResolver.java:55-81`, `modules/vsums/model/manager/VsumStorageHealth.java:54-67,106-123`)
- **FR-005**: System MUST repair an incomplete `example.model`/`example.model2` pair by deleting model and metadata files and discarding the VSUM's snapshots. (`modules/vsums/model/manager/VsumManager.java:133-143`, `modules/vsums/model/manager/VsumStorageHealth.java:41-52`)
- **FR-006**: System MUST retry initialization once with a fresh folder after an XML parse failure, after quarantining the old folder; parse failures are recognised by exception-message heuristics (see Edge Cases). (`modules/vsums/model/manager/VsumManager.java:116-131`, `modules/vsums/model/manager/VsumStorageHealth.java:86-104`)
- **FR-007**: System MUST load VSUMs lazily on first access and cache them in memory. (`modules/vsums/model/manager/VsumManager.java:62-82`)
- **FR-008**: After loading and before caching the VSUM, System MUST replay the latest view snapshot: open a view of the same view type with the root elements selected by class, derive a state-based diff between the stored resource set and that view, commit and propagate it only if it is not empty, then update and close the view. Questions during replay get automatic default answers when the provider forwards the server's interaction bridge. (`modules/vsums/model/services/ViewService.java:57-78,200-218`, `modules/vsums/model/manager/VsumManager.java:76-79`, `modules/vsums/async/VitruviusInteractionResultProvider.java:95-98`, `VsumProvider/src/main/java/vitruv/tools/framework/remote/vsumprovider/VsumProvider.java:16-19`)
- **FR-009**: System MUST discard all snapshots of a VSUM when replay fails with a dangling-proxy error, and continue loading on any replay error; dangling proxies are recognised by exception-message heuristics (see Edge Cases). (`modules/vsums/model/manager/VsumManager.java:145-160`, `modules/vsums/model/manager/VsumStorageHealth.java:69-84`)
- **FR-010**: System MUST store a view snapshot (view type, root element class names, resource set, timestamp) on each `POST /api/v1/views/{viewId}/apply-update`, after an async commit, after an async update and when parking an inconsistency, skipping it if the view is closed (async commit and park) or the VSUM record no longer exists. The stored resource set is the serialized server-side view, not the submitted request body, as a JSON array of `{uri, content}` with folder-relative URIs. A synchronous commit (`PUT /api/v1/views/{viewId}`) stores no snapshot. (`modules/vsums/model/services/ViewService.java:244-253,260-328`, `modules/vsums/async/AsyncPropagationService.java:80-83`, `modules/vsums/usecases/PropagationTaskUseCases.java:114`, `common/utils/json/serializer/ResourceSetSerializer.java:35`)
- **FR-011**: System MUST convert model URIs between storage-absolute and VSUM-relative form when serializing and deserializing resource sets, and when deserializing changes. The known model files `example.model` and `example.model2` are mapped by file name, other relative URIs are resolved against the VSUM folder, and URIs containing `cache` are left unchanged. Root-change URIs are not converted when changes are serialized: `allToLocal` has no callers and the change serializer gets no transformation. (`common/utils/json/IdTransformation.java:27,37-139`, `common/utils/json/JsonMapper.java:39-52`, `common/utils/json/deserializer/VitruviusChangeDeserializer.java:59`)
- **FR-012**: *Withdrawn as a requirement (not as-built)*: it described a limitation rather than a capability; the content (in-memory-only state lost on restart) is kept under Assumptions.

### Key Entities *(include if feature involves data)*

- **View snapshot / view update** (table `view-updates` + `view_updates_selected_objects_eclasses`): VSUM reference (cascade delete), view type name, selected root element class names, encoded resource set (JSON array of `{uri, content}` with folder-relative URIs, example in `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/controller/ViewControllerTest.java:161-181`), timestamp. (`modules/vsums/model/entities/ViewUpdate.java:32-59`, `common/utils/json/serializer/ResourceSetSerializer.java:35`)
- **Model folder**: per-VSUM directory with provider-specific model files, `vsum/` index files and `consistencymetadata/`.
- **Quarantine folder**: `<storageRoot>/.corrupt/<folder>-<timestamp>`.
- All entities share a UUID primary key and table-per-class inheritance. (`common/entities/BaseEntity.java:23-29`)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: After eviction, reopening a VSUM shows the last propagated state (from `ViewControllerTest.test`).
- **SC-002**: Verification (not an outcome): all 4 path-resolution tests and 5 storage-health tests pass (from `VsumStoragePathResolverTest`, `VsumStorageHealthTest`).
- **SC-003**: Configuration fact (not an outcome of this feature): log files roll at 10 MB with 50 archive files kept (`remote/src/main/resources/application.yaml:33-36`).
- **SC-004**: DRAFT – Snapshot storage per VSUM is bounded (e.g. last 100 snapshots kept) (target, not met as-built: snapshots are never pruned, `modules/vsums/model/services/ViewService.java:287,325`).
- **SC-005**: DRAFT – A damaged model folder never causes more than one failed request before recovery.

## Assumptions

- The storage root is local disk of the server process; no shared or remote file system is assumed.
- Backups are done outside the server (`README.md:47-52`, `scripts/backup-vsum-data.ps1`).
- Model folder layout and file names are defined by the providers (feature 002), except that the server hard-codes `example.model` / `example.model2` for repair and URI conversion (`modules/vsums/model/manager/VsumStorageHealth.java:17-18`, `common/utils/json/IdTransformation.java:27`).
- In-memory-only state (selectors, views, propagation tasks, loaded VSUMs) is not stored in the database and is lost on restart (formerly FR-012; `modules/vsums/model/manager/SelectorManager.java:21`, `modules/vsums/model/manager/ViewManager.java:23`, `modules/vsums/async/PropagationTaskRegistry.java:13`, `modules/vsums/model/manager/VsumManager.java:50`).

## API Contract (as built)

This feature exposes no endpoints. Its data is written, read or affected through:

| Method | Path | Relation | Source |
|---|---|---|---|
| POST | `/api/v1/views/{viewId}/apply-update` | writes a view snapshot | `modules/vsums/controller/ViewController.java:70-73` |
| POST | `/api/v1/views/{viewId}/apply-update/async` | writes snapshots on commit and update | `modules/vsums/controller/ViewController.java:87-92` |
| POST | `/api/v1/tasks/{taskId}/inconsistent` | writes a snapshot at park time | `modules/vsums/controller/PropagationTaskController.java:35-38` |
| GET | `/api/v1/inconsistencies/{id}/view-updates` | reads snapshot summaries | `modules/vsums/controller/InconsistencyController.java:65-68` |
| GET | `/api/v1/vsums/{vsumId}/view-types` | first access loads the VSUM: storage resolution, quarantine, repair, replay | `modules/vsums/controller/VsumController.java:92-95`, `modules/vsums/model/manager/VsumManager.java:62-82` |
| POST | `/api/v1/vsums/{vsumId}/view-types/{viewTypeName}/selectors` | first access loads the VSUM (as above) | `modules/vsums/controller/VsumController.java:104-107`, `modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:43-44` |
| DELETE | `/api/v1/vsums/{vsumId}` | deletes the record and, by cascade, its snapshots | `modules/vsums/controller/VsumController.java:81-84`, `modules/vsums/model/entities/ViewUpdate.java:40-42` |
| GET | `/api/v1/inconsistencies`, `/api/v1/inconsistencies/{id}` | set OPEN rows whose task was lost to FAILED (User Story 1, scenario 4) | `modules/vsums/controller/InconsistencyController.java:21-31`, `modules/vsums/usecases/InconsistencyUseCases.java:126-139` |

**Discrepancies with docs**: `ASYNC-PROPAGATION.md:9` says the Postgres schema was not modified by the async work; the entities `OpenInconsistency`, `InconsistencyComment`, `AppUser` and `UserMetamodel` add tables (`modules/vsums/model/entities/OpenInconsistency.java:17-18`, `modules/vsums/model/entities/InconsistencyComment.java:15-16`, `modules/users/model/entities/AppUser.java:21-22`, `modules/users/model/entities/UserMetamodel.java:16-20`). Of these, only `OpenInconsistency` belongs to the async work; the others come from the comment and user-profile features. Main fa9c47f adds the table `inconsistency-comment-mentions` for comment tags (feature 006; `modules/vsums/model/entities/InconsistencyCommentMention.java:19-20`, main fa9c47f). `ASYNC-PROPAGATION.md:16` itself names the table `open-inconsistencies`, contradicting its own line 9, and calls the snapshot table `view_updates`, while the code uses `view-updates` (`modules/vsums/model/entities/ViewUpdate.java:33`).
