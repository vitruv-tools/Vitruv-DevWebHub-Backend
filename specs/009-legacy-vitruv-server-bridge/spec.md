# Feature Specification: Legacy Vitruv-Server Bridge and Remote Protocol

**Feature Branch**: `009-legacy-vitruv-server-bridge` (none created)

**Created**: 2026-11-23

**Status**: Removed. The remote protocol (Java client and `/vsum/*` server) was removed by spec 006 PR 2.1 (Vitruv-DevWebHub-Backend#46), the bridge to the external Vitruv server (`/api/v1/vitruv-server`, the proxied VSUM, `app.vitruv-server`) by spec 006 PR 2.2. The text below describes the code at 06856f2.

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. Spring endpoints are served below `/api` (`remote/src/main/resources/application.yaml:4`); legacy protocol paths are relative to the external Vitruv server URL `app.vitruv-server.url` (`remote/src/main/resources/application.yaml:46-47`).

> **Revised 2026-11-24** after an independent review against the code at 06856f2: corrected how a proxied view is routed (by the body's `vsumId`; remembered selector ids have no effect), added legacy error statuses, response shaping, error mapping and concurrency limits, and fixed two citations.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Check whether the external Vitruv server is reachable (Priority: P2)

The web client lists the VSUM of a separately running (classic) Vitruv server only when that server reports itself available; otherwise the entry is silently omitted (no availability indicator). (`Vitruv-DevWebHub-Frontend` at 08b90a7: `src/modules/model-editor/view/hooks/load-vitruv-server-vsum.ts:24-35`, `src/modules/model-editor/view/hooks/useVsumApi.ts:52-58`)

**Why this priority**: Diagnostic; the main server works without it.

**Independent Test**: Start/stop a server at the configured URL and request the status.

**Acceptance Scenarios**:

1. **Given** the external server answers its health path with a 2xx status, **When** the client requests the status, **Then** `{isAvailable: true}` is returned. *(not covered by tests)*
2. **Given** the external server is down or answers non-2xx, **When** the client requests the status, **Then** `{isAvailable: false}` is returned with HTTP 200. *(not covered by tests)*

---

### User Story 2 - Work with the external server's VSUM through the same API (Priority: P3)

A modeller uses the regular view API (feature 003) with the fixed VSUM id `00000000-0000-0000-0000-000000000001`; the backend forwards each call to the external Vitruv server using its header-based protocol. Calls are routed by the path `vsumId` or `viewId`, and opening a view by the body's `vsumId`. The backend remembers the selector and view ids it receives, but only remembered view ids affect the routing of later calls. (`modules/vsums/usecases/ViewUseCases.java:42,63,76,89,120`, `modules/vsums/usecases/VsumUseCases.java:15,19`)

**Why this priority**: Compatibility path for an existing Vitruv server; not used by the Hub.

**Independent Test**: Run a classic Vitruv server on the configured URL and perform view-types → selector → open → commit → update → close with the fixed id.

**Acceptance Scenarios**:

1. **Given** the fixed VSUM id, **When** the client requests view types, **Then** the backend returns the external server's list of view type names. *(not covered by tests)*
2. **Given** the fixed VSUM id and a view type, **When** the client creates a selector, **Then** the backend returns `{id, selectableObjects}` with the external selector id and the external body (wrapped in `[...]` if it is a JSON object). The selector id is remembered, but no later call is routed by it. (`modules/vsums/usecases/ViewUseCases.java:41-50`, `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:102-109`) *(not covered by tests)*
3. **Given** a forwarded selector, **When** the client opens a view with `vsumId` = the fixed id and then commits, updates and closes it, **Then** each call is forwarded (open: POST view; commit: PATCH derive-changes; update: GET view; close: DELETE view):
   - Open returns `{id, resourceSet: <external body>}`.
   - Commit and update return the external body unchanged.
   - Close returns an empty 200.
   - An open with any other `vsumId` is handled internally and fails with `Selector not found`.
   
   (`modules/vsums/usecases/ViewUseCases.java:62-65`, `modules/vsums/controller/ViewController.java:101-104`, `modules/vsums/usecasesimpls/InternalViewStrategyImpl.java:63-67`) *(not covered by tests)*
4. **Given** the external server answers non-2xx, **When** any forwarded call is made, **Then** HTTP 400 is returned with body `Error with Vitruv-Server occurred: <status>\n<external body>`. Transport errors give HTTP 400 with the message of the wrapped exception, without status or body. (`modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:183-194`) *(not covered by tests)*

---

### User Story 3 - Embed or call a classic Vitruv server from Java (library) (Priority: P3)

A Java developer embeds a classic Vitruv server (`VitruvServer`, JDK HTTP server) around a virtual model, or connects to one with the Java client (`VitruvClientFactory` → remote views). Both are shipped in the module but not used by the Spring application.

**Why this priority**: Legacy library code kept for compatibility; candidate for migration or removal.

**Independent Test**: Unit tests on remote view classes.

**Acceptance Scenarios**:

1. **Given** a remote view of the client library, **When** annotations are stored or the view is switched between change-recording and change-deriving traits, **Then** annotations are kept. *(covered: `RemoteViewAnnotationTest`, with a `RemoteView` built directly on a mocked connection rather than through `VitruvClientFactory`, `RemoteViewAnnotationTest.java:29-37`)*
2. **Given** the embedded server is started, **When** a client calls `GET /health`, **Then** the plain text `Vitruv server up and running!` is returned. *(not covered by tests)*

---

### Edge Cases

- The proxied VSUM is not listed in `GET /api/v1/vsums`, which returns database rows only; clients must know the fixed id. (`modules/vsums/usecases/VsumInfoUseCases.java:18-26`, `modules/vsums/usecasesimpls/helpers/VitruvServerIdsManager.java:17-19`)
- View types for any id routed to the proxy ignore the id and return the external server's types. (`modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:65-81`)
- Deleting the proxied VSUM fails with HTTP 400. (`modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:87-89`)
- Async propagation, user interactions, open-inconsistency checks and the Hub do not apply to proxied views (proxied views are not registered locally; async start fails with `View not found`). (`modules/vsums/async/AsyncPropagationService.java:51-54`)
- Forwarded selector/view ids are stored in memory forever and never removed. (`modules/vsums/usecasesimpls/helpers/VitruvServerIdsManager.java:19-38`)
- Health check uses a client without timeout; a hanging external server blocks the status request, and every forwarded call has no timeout either. The web client awaits the status on every VSUM-list load, so the whole list waits (`Vitruv-DevWebHub-Frontend` at 08b90a7: `src/modules/model-editor/view/hooks/useVsumApi.ts:52-58`). [NEEDS CLARIFICATION: required timeout? `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:37,47-59` uses `HttpClient.newHttpClient()` with defaults; no requirement in `VitruviusServer-openapi.yaml:495-506`.]
- The embedded legacy server and the Java client are not wired into the Spring application (no caller outside their packages). [NEEDS CLARIFICATION: keep, move to a separate module, or delete? `VITRUV-SERVER-MIGRATION.md` (untracked) states "nothing outside that package calls it" and plans to port Vitruv-Server features as Spring controllers scoped by `vsumId`; `MODULARIZATION-PROPOSAL.md` (untracked) proposes a modular monolith.]
- Legacy endpoints answer HTTP 405 with a "…not found" message both for unsupported methods on known paths and for every unknown view type, selector or view id, because `notFound()` uses `HTTP_BAD_METHOD`. (`server/rest/RestEndpoint.java:26-28`, `server/rest/endpoints/EndpointsProvider.java:92-130`, `server/rest/endpoints/ViewSelectorEndpoint.java:48-50`, `server/rest/endpoints/ViewEndpoint.java:41-43`, `server/rest/endpoints/UpdateViewEndpoint.java:36-38`, `server/rest/endpoints/CloseViewEndpoint.java:13-15`, `server/rest/endpoints/IsViewOutdatedEndpoint.java:14-16`, `server/rest/endpoints/ChangePropagationEndpoint.java:40-42`, `server/rest/endpoints/ChangeDerivingEndpoint.java:58-60`)
  - Methods other than GET, PUT, POST, PATCH and DELETE get 404 (`server/http/java/RequestHandler.java:45-46`).
  - Malformed JSON bodies get 400 (`server/rest/endpoints/ChangePropagationEndpoint.java:57-59`, `server/rest/endpoints/ChangeDerivingEndpoint.java:74-77`).
  - The handler catches only `IOException` and `ServerHaltingException`, so no HTTP response is written for other runtime exceptions (`server/http/java/RequestHandler.java:53`) (derived from code, not run).
  - Through the bridge, every non-2xx answer becomes 400 `Error with Vitruv-Server occurred: <status>…`.
- Two parallel JSON/utility packages exist: `common/json` + `common/util` (used by legacy server/client) and `common/utils/json` + `common/utils` (used by the Spring modules). `JsonMapper` is nearly identical in both. `IdTransformation` differs: the legacy one derives the root from the project marker and strips it by string replacement, while the Spring one uses the VSUM folder and hard-codes `example.model`/`example.model2`. (`common/json/JsonMapper.java`, `common/utils/json/JsonMapper.java`, `common/json/IdTransformation.java:25-57`, `common/utils/json/IdTransformation.java:27,50-103`)
- Remembered ids are kept in an unsynchronized `HashSet` that concurrent requests modify. The embedded legacy server sets no executor, so its handlers run on the HTTP server's dispatcher thread, and it keeps selectors and views in static `HashMap`s. (`modules/vsums/usecasesimpls/helpers/VitruvServerIdsManager.java:19,26-28`, `server/http/java/VitruvJavaHttpServer.java:18-19`, `server/rest/endpoints/Cache.java:20-23`)
- The proxied VSUM behaves differently from internal VSUMs (feature 003):
  - Legacy open silently ignores unknown object ids (`server/rest/endpoints/ViewEndpoint.java:50-56`).
  - Legacy derive-changes matches resources by exact URI and treats an unmatched resource as created (`server/rest/endpoints/ChangeDerivingEndpoint.java:88-97`).
  - The legacy deserializer also saves submitted resources to disk on the external server (`common/json/deserializer/ResourceSetDeserializer.java:45`).
  - A proxied close of an unknown view id fails with 400 (legacy 405), while an internal one succeeds (`server/rest/endpoints/CloseViewEndpoint.java:12-15`).
- The APM helpers (`common/apm/*`) are only referenced from tests.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST report `{isAvailable}` by calling `GET <url>/health` on the configured external server and treating any exception while sending, or a non-2xx answer, as unavailable. An invalid or missing URL fails while the request is built, outside the `try`, and gives HTTP 400 (derived from code, not run). (`modules/vsums/controller/VitruvServerController.java:29-32`, `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:47-59`)
- **FR-002**: System MUST route VSUM and view operations to the external server when the routing id is the fixed proxied VSUM id or a remembered external id. The routing id is:
  - the path `vsumId` for view types, selector creation and delete;
  - the body's `vsumId` for opening a view;
  - the path `viewId` for commit, update and close.
  
  Remembered selector ids therefore never affect routing. (`modules/vsums/usecasesimpls/UseCasesStrategySelectorImpl.java:37-55`, `modules/vsums/usecasesimpls/helpers/VitruvServerIdsManager.java:17-38`, `modules/vsums/usecases/ViewUseCases.java:42,63,76,89,120`, `modules/vsums/usecases/VsumUseCases.java:15,19`)
- **FR-003**: System MUST forward view-type listing as `GET /vsum/view/types`. (`modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:65-81`)
- **FR-004**: System MUST forward selector creation as `GET /vsum/view/selector` with header `view-type`, take the selector id from response header `selector-uuid`, and remember it (remembering has no routing effect, FR-002). (`modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:95-110`)
- **FR-005**: System MUST forward view opening as `POST /vsum/view` with headers `Content-Type: application/json` and `selector-uuid` and the selected ids as JSON array, take the view id from header `view-uuid`, and remember it. (`modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:116-139`)
- **FR-006**: System MUST forward commit as `PATCH /vsum/view/derive-changes` (with `Content-Type: application/json` and the client's resource set as body), update as `GET /vsum/view`, and close as `DELETE /vsum/view`, each with header `view-uuid`. (`modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:145-181`)
- **FR-007**: System MUST turn non-2xx answers of the external server into HTTP 400 with body `Error with Vitruv-Server occurred: <status>\n<body>`.
  - Transport errors (`IOException`, `InterruptedException`) become HTTP 400 carrying only the message of the wrapped exception, without status or body; the interrupt flag is not restored.
  - A missing `selector-uuid` or `view-uuid` response header gives 400 `No value present`.
  
  (`modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:103-105,132-134,183-197`)
- **FR-008**: The legacy library MUST provide an embeddable server exposing health, view types, selector, view (open/update/propagate/close), closed/outdated checks and change derivation on default host `localhost`, port 8080. (`server/VitruvServer.java:29-58`, `server/rest/endpoints/EndpointsProvider.java:27-90`, `common/DefaultConnectionSettings.java:9-15`)
- **FR-009**: The legacy library MUST provide a Java client for this protocol. It covers view types, selector, open, update, close, the closed/outdated checks, and propagation via `PATCH /vsum/view` with a serialized change; it does not call `/health` or `/vsum/view/derive-changes`. (`client/VitruvClientFactory.java:28-55`, `client/impl/VitruvRemoteConnection.java:83-305,217-236`)

### Key Entities *(include if feature involves data)*

- **External Vitruv server**: separately running classic server at `app.vitruv-server.url`. The code has no default (`config/VitruvServerProperties.java:5-8`). The shipped configuration sets `http://localhost:8080` (`remote/src/main/resources/application.yaml:46-47`), and the test configuration sets none (`remote/src/main/resources/application-test.yaml`); without a URL, the status request and all forwarded calls fail with 400 (FR-001; derived from code, not run).
- **Remembered external id**: selector or view id issued by the external server, kept in an in-memory set. (`modules/vsums/usecasesimpls/helpers/VitruvServerIdsManager.java:19`)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Remote-view annotation behaviour passes all 5 cases of `RemoteViewAnnotationTest`.
- **SC-002**: DRAFT – The availability check answers within 2 s even if the external server hangs.
- **SC-003**: DRAFT – A complete proxied editing round trip (types → selector → open → commit → update → close) succeeds against a classic Vitruv server.

## Assumptions

- At most one external Vitruv server with exactly one VSUM is supported.
- The external server implements the paths in `common/rest/constants/EndpointPath.java:6-24`; header names are matched case-insensitively (the bridge sends lower-case names, the legacy constants use `View-UUID`, `Selector-UUID`, `View-Type`, `common/rest/constants/Header.java:6-15`).
- Migration of further Vitruv-Server features is planned but not implemented (untracked `VITRUV-SERVER-MIGRATION.md`).

## API Contract (as built)

Spring endpoint:

| Method | Path | Request | Response | Status codes | Source |
|---|---|---|---|---|---|
| GET | `/api/v1/vitruv-server` | – | `{isAvailable: boolean}` | 200; 400 invalid or missing URL (derived from code, not run) | `modules/vsums/controller/VitruvServerController.java:29-32`, `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:48-51` |

Outgoing calls of the bridge (to `app.vitruv-server.url`):

| Method | Path | Headers / body | Used for | Source |
|---|---|---|---|---|
| GET | `/health` | – | availability | `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:48-51` |
| GET | `/vsum/view/types` | – | view types | `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:66-69` |
| GET | `/vsum/view/selector` | `view-type`; response header `selector-uuid` | selector (body returned as `selectableObjects`, wrapped in `[...]` if an object) | `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:96-100`, `modules/vsums/usecases/ViewUseCases.java:45-49` |
| POST | `/vsum/view` | `Content-Type: application/json`, `selector-uuid`; body JSON id array; response header `view-uuid` | open view (body returned as `resourceSet`) | `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:124-129`, `modules/vsums/usecases/ViewUseCases.java:64` |
| PATCH | `/vsum/view/derive-changes` | `Content-Type: application/json`, `view-uuid`; body resource set (forwarded unchanged) | commit | `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:146-151` |
| GET | `/vsum/view` | `view-uuid` | update | `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:161-165` |
| DELETE | `/vsum/view` | `view-uuid` | close | `modules/vsums/usecasesimpls/VitruvServerStrategyImpl.java:175-179` |

Embedded legacy server (library only, not started by the application; `server/rest/endpoints/EndpointsProvider.java:27-90`):

| Method | Path | Headers / body | Response | Error statuses | Source |
|---|---|---|---|---|---|
| GET | `/health` | – | text | – | `server/rest/endpoints/HealthEndpoint.java:8-14` |
| GET | `/vsum/view/types` | – | JSON name array | 500 serialization failure | `server/rest/endpoints/ViewTypesEndpoint.java:29-40` |
| GET | `/vsum/view/selector` | `View-Type` → `Selector-UUID` | selectable elements resource | 405 unknown view type; 500 serialization failure | `server/rest/endpoints/ViewSelectorEndpoint.java:40-82` |
| POST | `/vsum/view` | `Selector-UUID`; body id array → `View-UUID` | resource set (unknown ids ignored) | 405 unknown selector; 500 I/O failure | `server/rest/endpoints/ViewEndpoint.java:35-77` |
| GET | `/vsum/view` | `View-UUID` | updated resource set | 405 unknown view; 500 serialization failure | `server/rest/endpoints/UpdateViewEndpoint.java:33-55` |
| PATCH | `/vsum/view` | `View-UUID`; body VitruviusChange | empty | 405 unknown view; 400 malformed body; 409 rejected | `server/rest/endpoints/ChangePropagationEndpoint.java:36-80` |
| DELETE | `/vsum/view` | `View-UUID` | empty | 405 unknown view; 500 close failure | `server/rest/endpoints/CloseViewEndpoint.java:9-22` |
| GET | `/vsum/view/closed` | `View-UUID` | `true`/`false` (`true` for an unknown view) | – | `server/rest/endpoints/IsViewClosedEndpoint.java:10-22` |
| GET | `/vsum/view/outdated` | `View-UUID` | `true`/`false` | 405 unknown view | `server/rest/endpoints/IsViewOutdatedEndpoint.java:10-19` |
| PATCH | `/vsum/view/derive-changes` | `View-UUID`; body resource set | derived change or `[]` | 405 unknown view; 400 malformed body; 409 rejected; 500 serialization failure | `server/rest/endpoints/ChangeDerivingEndpoint.java:54-129` |

The remaining methods on these paths answer 405 and methods other than GET, PUT, POST, PATCH and DELETE answer 404 (`server/rest/endpoints/EndpointsProvider.java:92-130`, `server/http/java/RequestHandler.java:45-46`). Error bodies are plain text (`server/http/java/RequestHandler.java:53-60`).

**Discrepancies with `VitruviusServer-openapi.yaml`**: the OpenAPI file documents `/api/v1/vitruv-server` only as "status and availability" (`VitruviusServer-openapi.yaml:495-506`) and does not mention the fixed proxied VSUM id or the routing of view endpoints to the external server. It declares `isAvailable` nullable and the media type `*/*` (`VitruviusServer-openapi.yaml:500-506,683-688`), while the code returns a record with a primitive `boolean` that is never null (`modules/vsums/controller/VitruvServerController.java:19-20`). The legacy protocol is not documented in any OpenAPI file of this repository.
