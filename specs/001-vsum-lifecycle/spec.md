# Feature Specification: VSUM Lifecycle Management

**Feature Branch**: `001-vsum-lifecycle` (none created)

**Created**: 2026-11-23

**Status**: Extracted (as-built)

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. All HTTP paths are served below the context path `/api` on port 8000 (`remote/src/main/resources/application.yaml:2-4`).

> **Revised 2026-11-24** after an independent review against the code at 06856f2: corrected the proxied-VSUM routing (FR-009), the error bodies and the outcome of deleting an unknown id, withdrew FR-010 as a requirement, and added the deletion side effects and races that the first extraction omitted.

> **Updated 2026-12-01** to backend main fa9c47f: behaviour unchanged; main uses Spring Boot 4.2.0 instead of 4.1.2, so the Spring Data evidence is marked "checked on 06856f2".

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Create and list VSUMs (Priority: P1)

A modeller creates a new Virtual Single Underlying Model (VSUM) by choosing a metamodel (the name of an installed VSUM provider), a display name and a description, and later sees all existing VSUMs in a list.

**Why this priority**: Every other capability (views, propagation, Hub) needs an existing VSUM.

**Independent Test**: Create a VSUM through the API and list VSUMs; the new record appears with the submitted values.

**Acceptance Scenarios**:

1. **Given** no VSUM exists, **When** the client lists VSUMs, **Then** an empty list is returned. *(covered: `VsumControllerTest.test`)*
2. **Given** an installed provider `SystemRootVsum`, **When** the client creates a VSUM with metamodel name, name and description, **Then** the response contains a generated id and the submitted metamodel name, name and description. *(covered: `VsumControllerTest.test`)*
3. **Given** one VSUM was created, **When** the client lists VSUMs, **Then** exactly that record is returned. *(covered: `VsumControllerTest.test`)*

---

### User Story 2 - Edit VSUM name and description (Priority: P2)

A modeller renames a VSUM or changes its description. The metamodel of a VSUM cannot be changed.

**Why this priority**: Housekeeping; not required for modelling itself.

**Independent Test**: Update an existing VSUM and verify the response and the list.

**Acceptance Scenarios**:

1. **Given** an existing VSUM, **When** the client sends a new name and description, **Then** the response shows the new values and the unchanged id and metamodel name. *(covered: `VsumControllerTest.test`)*
2. **Given** an unknown VSUM id, **When** the client sends an update, **Then** the request fails with HTTP 400 and the message `Vsum not found: <id>`. *(not covered by tests)*

---

### User Story 3 - Discover the view types of a VSUM (Priority: P2)

Before opening a view, a modeller asks which view types the VSUM offers.

**Why this priority**: Needed to open a view (feature 003), but only after a VSUM exists.

**Independent Test**: Request the view types of a VSUM created from the test provider.

**Acceptance Scenarios**:

1. **Given** a VSUM based on the test provider `SystemRootVsum`, **When** the client requests its view types, **Then** exactly one view type `default` is returned. *(covered: `VsumControllerTest.test`)*
2. **Given** a VSUM that has not been used since server start, **When** the client requests its view types, **Then** the VSUM is loaded from storage first (see feature 008) and the names are returned in case-sensitive string order. *(load covered: `VsumControllerTest.test` requests the view types of a freshly created, never-loaded VSUM, `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/controller/VsumControllerTest.java:77-80`; sorting not covered, the test provider has one view type)*

---

### User Story 4 - Delete a VSUM (Priority: P3)

A modeller deletes a VSUM that is no longer needed.

**Why this priority**: Cleanup only.

**Independent Test**: Delete a VSUM and verify it no longer appears in the list.

**Acceptance Scenarios**:

1. **Given** a VSUM with open views, **When** the client deletes it, **Then** its open views are closed, it is unloaded from memory, and its record is removed. *(not covered by tests)*
2. **Given** a VSUM with an OPEN inconsistency, **When** the client deletes it, **Then** the inconsistency is set to FAILED with the message `VSUM deleted while inconsistency was still open` and a resolved timestamp. *(not covered by tests)*
3. **Given** the fixed id of the externally proxied VSUM (feature 009), **When** the client deletes it, **Then** the request fails with HTTP 400 (`Vitruv-Server does not support deleting Vsums`). *(not covered by tests)* *Removed by spec 006 PR 2.2 (Vitruv-Server bridge, feature 009).*
4. **Given** an id for which no VSUM record exists, **When** the client deletes it, **Then** the request succeeds with HTTP 200 and an empty body, and no VSUM record changes (no existence check; Spring Data JPA `deleteById` is `findById(id).ifPresent(delete)`, checked in spring-data-jpa 4.1.2 [checked on 06856f2]; `modules/vsums/model/manager/VsumManager.java:91-101`). *(not covered by tests)*

---

### Edge Cases

- Creating a VSUM with a metamodel name for which no provider is installed is accepted; the failure only surfaces when the VSUM is first loaded: the provider lookup returns null and the request fails with HTTP 400 whose body is a `NullPointerException` message about `provider` (derived from code, not run; `modules/vsums/model/manager/VsumProviderManager.java:44`, `modules/vsums/model/manager/VsumManager.java:70,118-122`). [NEEDS CLARIFICATION: should creation validate the metamodel name against installed providers? Code: `modules/vsums/usecases/VsumInfoUseCases.java:29-32` performs no check; OpenAPI `VitruviusServer-openapi.yaml:642-653` marks all fields nullable. This replaces the withdrawn FR-010.]
- Name, description and metamodel name are not validated (null or blank values are stored). An update replaces both name and description; a field omitted from the request body is stored as null (`modules/vsums/usecases/VsumInfoUseCases.java:38-39`).
- Deleting an unknown id: the code performs no existence check and answers HTTP 200 without changing any VSUM record (`modules/vsums/model/manager/VsumManager.java:91-101`; Spring Data JPA `deleteById` ignores unknown ids, checked in spring-data-jpa 4.1.2 [checked on 06856f2]).
- Deleting a VSUM removes the database record and (by cascade) its stored view snapshots, but does not remove its model folder on disk. The cascade is derived from code, not run: it relies on the database foreign key generated from `@OnDelete(CASCADE)` (`modules/vsums/model/entities/ViewUpdate.java:40-42`); whether a schema created earlier under `ddl-auto: update` (`remote/src/main/resources/application.yaml:24`) has that cascade was not checked. [NEEDS CLARIFICATION: is leaving `vsum-storage/<metamodel>-<id>` on disk intended? Code: `modules/vsums/model/manager/VsumManager.java:91-101` (no file deletion); `README.md:47-52` describes disk storage but not deletion.]
- Deletion leaves state behind: the VSUM's selectors are not removed, so a client that still holds a selector id can open a view on the unloaded VSUM (`modules/vsums/model/manager/VsumManager.java:91-101` does not touch `SelectorManager`; `modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:63-92`). Running async propagation tasks are not cancelled; when they finish, their snapshot is skipped because the record is gone (`modules/vsums/model/services/ViewService.java:271-278,309-316`). Inconsistency rows in every state, and their comments, stay and keep the deleted VSUM id, a plain column without foreign key (`modules/vsums/model/entities/OpenInconsistency.java:25`).
- Deletion is not transactional: views are closed and the OPEN inconsistency is failed before the record is deleted, so a later failure leaves a partial deletion. If more than one OPEN inconsistency exists for the VSUM, the single-result lookup fails with HTTP 400 after the views were already closed (derived from code, not run; `modules/vsums/model/manager/VsumManager.java:91-101`, `modules/vsums/model/entities/OpenInconsistencyRepo.java:15`).
- Lifecycle operations are not synchronized. A deletion that runs while the same VSUM is being loaded can be undone in memory, because the load caches its result unconditionally after the deletion has unloaded it (derived from code, not run; `modules/vsums/model/manager/VsumManager.java:62-81` vs `:99-100`).
- A rename does not refresh an already loaded VSUM: its cached record keeps the old name until the VSUM is reloaded, and that name is copied into new Hub inconsistencies (derived from code, not run; `modules/vsums/model/manager/VsumManager.java:69,76`, `modules/vsums/usecases/VsumInfoUseCases.java:35-41`, `modules/vsums/usecases/PropagationTaskUseCases.java:96`).
- The externally proxied VSUM (fixed id `00000000-0000-0000-0000-000000000001`, `modules/vsums/usecasesimpls/helpers/VitruvServerIdsManager.java:17`) has no local record: it does not appear in the list, and an update of its id fails with HTTP 400 `Vsum not found: <id>` unless a local record with that id exists (`modules/vsums/controller/VsumController.java:46-74`, `modules/vsums/usecases/VsumInfoUseCases.java:18-42`). Its view types come unsorted from the external server; a non-2xx answer becomes HTTP 400 `Error with Vitruv-Server occurred: <status>\n<body>` (`modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:65-81,191-194`). *Removed by spec 006 PR 2.2 (Vitruv-Server bridge, feature 009).*
- Requesting view types of an unknown id fails with HTTP 400 and body `No value present` (a `NoSuchElementException` from `modules/vsums/model/manager/VsumManager.java:69`) instead of 404. The `Vsum not found` check in `modules/vsums/usecasesimpls/InternalVsumStrategyImpl.java:51-57` is unreachable because `getVsum` never returns null.
- All error responses carry the exception message as body; any unhandled exception becomes HTTP 400 (`config/GlobalExceptionHandler.java:36-41`), including a malformed UUID in the path and a missing or malformed JSON body (derived from code, not run). The response content type of error bodies was not checked.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST list all VSUM records with id, metamodel name, name and description. (`modules/vsums/controller/VsumController.java:46-49`, `modules/vsums/usecases/VsumInfoUseCases.java:18-27`)
- **FR-002**: System MUST create a VSUM record from metamodel name, name and description and return the stored record including its generated id. (`modules/vsums/controller/VsumController.java:58-61`, `modules/vsums/usecases/VsumInfoUseCases.java:29-32`)
- **FR-003**: System MUST let clients change name and description of an existing VSUM, leaving id and metamodel name unchanged. (`modules/vsums/usecases/VsumInfoUseCases.java:34-42`)
- **FR-004**: System MUST reject an update for an unknown VSUM id with an error. (`modules/vsums/usecases/VsumInfoUseCases.java:35-36`)
- **FR-005**: System MUST return the names of all view types of a VSUM, sorted in case-sensitive string order, loading the VSUM into memory on first access; this applies to internal VSUMs (for the proxied VSUM see FR-009, removed by spec 006 PR 2.2). (`modules/vsums/usecasesimpls/InternalVsumStrategyImpl.java:35-41`, `modules/vsums/model/manager/VsumManager.java:62-82`)
- **FR-006**: On deletion, System MUST close all open views of the VSUM before removing it. (`modules/vsums/model/manager/VsumManager.java:92`)
- **FR-007**: On deletion, System MUST set an OPEN inconsistency of that VSUM to FAILED with an explanatory message and timestamp. (`modules/vsums/model/manager/VsumManager.java:93-98`)
- **FR-008**: On deletion, System MUST unload the VSUM from memory and delete its record; stored view snapshots are removed with it. (`modules/vsums/model/manager/VsumManager.java:99-100`, `modules/vsums/model/entities/ViewUpdate.java:40-42`)
- **FR-009**: For the fixed proxied VSUM id `00000000-0000-0000-0000-000000000001`, System MUST serve the view-type list by calling `GET <app.vitruv-server.url>/vsum/view/types` (result unsorted, VSUM id not forwarded) and MUST reject deletion with HTTP 400 `Vitruv-Server does not support deleting Vsums`. List, create and update are not routed and only see local records. (`modules/vsums/usecases/VsumUseCases.java:14-20`, `modules/vsums/usecasesimpls/UseCasesStrategySelectorImpl.java:37-43`, `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:65-81,87-89`, `modules/vsums/usecasesimpls/helpers/VitruvServerIdsManager.java:17`) *Removed by spec 006 PR 2.2 (Vitruv-Server bridge, feature 009).*
- **FR-010**: *Withdrawn as a requirement (not as-built)*: the code does not validate the metamodel name on creation (`modules/vsums/usecases/VsumInfoUseCases.java:29-32`); the open question is kept as [NEEDS CLARIFICATION] in the first Edge Case.

### Key Entities *(include if feature involves data)*

- **VSUM record**: persistent description of a VSUM: id (UUID), metamodel name (= provider name), name, description. Stored in table `vsum-infos`. (`modules/vsums/model/entities/VsumInfo.java:29-41`)
- **Loaded VSUM**: in-memory runtime instance of a VSUM (record + virtual model + JSON mapper), created lazily and cached per id. (`modules/vsums/model/wrapper/VsumWrapper.java:17-22`, `modules/vsums/model/manager/VsumManager.java:50`)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: With an empty database, listing returns 0 records; after one creation it returns exactly 1 record with the submitted values (from `VsumControllerTest.test`).
- **SC-002**: A VSUM based on the test provider `SystemRootVsum` reports exactly 1 view type, `default` (from `VsumControllerTest.test`).
- **SC-003**: DRAFT – Listing VSUMs responds in under 500 ms for 100 records.
- **SC-004**: DRAFT – 100 % of requests for unknown VSUM ids return a not-found status instead of a generic 400 (target, not met as-built: unknown ids give HTTP 400, or HTTP 200 for DELETE).

## Assumptions

- The metamodel name of a VSUM equals the name a provider reports for itself (feature 002).
- There is no ownership or authorization on VSUMs; every client can list, edit and delete every VSUM (no security configuration exists in the code base; see feature 007).
- The VSUM list is held in Postgres; in-memory loaded VSUMs are lost on restart and re-created on demand (feature 008).

## API Contract (as built)

| Method | Path | Request | Response | Status codes | Source |
|---|---|---|---|---|---|
| GET | `/api/v1/vsums` | – | `[{id, metamodelName, name, description}]` | 200 | `modules/vsums/controller/VsumController.java:46-49` |
| POST | `/api/v1/vsums` | JSON `{metamodelName, name, description}` | `{id, metamodelName, name, description}` | 200; 400 on any error | `modules/vsums/controller/VsumController.java:58-61` |
| PUT | `/api/v1/vsums/{vsumId}` | JSON `{name, description}` (both replaced; an omitted field becomes null) | `{id, metamodelName, name, description}` | 200; 400 unknown id (`Vsum not found: <id>`, also for the proxied id without local record) | `modules/vsums/controller/VsumController.java:71-74`, `modules/vsums/usecases/VsumInfoUseCases.java:34-42` |
| DELETE | `/api/v1/vsums/{vsumId}` | – | empty | 200 (also for an unknown id); 400 for the proxied VSUM (removed by spec 006 PR 2.2; its id is now an unknown id) or if more than one OPEN inconsistency exists | `modules/vsums/controller/VsumController.java:81-84`, `modules/vsums/model/manager/VsumManager.java:91-101` |
| GET | `/api/v1/vsums/{vsumId}/view-types` | – | `["<viewTypeName>", ...]` (sorted for internal VSUMs; unsorted for the proxied VSUM, removed by spec 006 PR 2.2) | 200; 400 unknown id (`No value present`), load failure or external-server error | `modules/vsums/controller/VsumController.java:92-95`, `modules/vsums/model/manager/VsumManager.java:69`, `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:65-81` |

The selector endpoint `POST /api/v1/vsums/{vsumId}/view-types/{viewTypeName}/selectors` is implemented in the same controller but specified in feature 003.

**Discrepancies with `VitruviusServer-openapi.yaml`**:

- OpenAPI documents only `200` for all five operations (`VitruviusServer-openapi.yaml:9-101`); the code additionally returns `400` with the exception message as body for every failure, including not-found cases (`config/GlobalExceptionHandler.java:29-41`), and `200` for DELETE of an unknown id.
- OpenAPI describes DELETE as deleting "the VSUM information record" (`VitruviusServer-openapi.yaml:66-79`); the code also closes views and fails an open inconsistency, and leaves model files on disk.
- OpenAPI declares response media type `*/*`; the code returns JSON.
- OpenAPI `servers.url` is `https://VitruviusServer` (`VitruviusServer-openapi.yaml:6-7`), while the code serves `http://localhost:8000/api` (`README.md:45`).
