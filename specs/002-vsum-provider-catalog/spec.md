# Feature Specification: VSUM Provider Discovery and Metamodel Catalog

**Feature Branch**: `002-vsum-provider-catalog` (none created)

**Created**: 2026-11-23

**Status**: Extracted (as-built)

**Input**: "Extracted from code at commit 06856f2"

> Source references: paths are relative to `remote/src/main/java/tools/vitruv/framework/remote/` unless they start with `remote/` or name a repository-root file. All HTTP paths are served below the context path `/api` (`remote/src/main/resources/application.yaml:4`).

> **Revised 2026-11-24** after an independent review against the code at 06856f2: added the XML-to-JSON encoding of Ecore models (new FR-010), corrected overstated test-coverage claims, and added the provider-loading consequences (interaction bridge default, library deduplication, re-instantiation race) that the first extraction omitted.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - See which metamodels (VSUM providers) are installed (Priority: P1)

A modeller who wants to create a VSUM sees the list of installed VSUM providers ("metamodels"), e.g. `SystemRootVsum`, `InteractionDemoVsum`, `AmaltheaAscet`. An administrator installs a provider by placing a provider folder (provider JAR, `lib/` with dependency JARs, `ecore-models/` with `.ecore` files) in the configured providers directory.

**Why this priority**: The metamodel name is required to create a VSUM (feature 001).

**Independent Test**: Place provider folders in the providers directory and request the metamodel list.

**Acceptance Scenarios**:

1. **Given** provider folders `SystemRootVsum` and `InteractionDemoVsum` with a provider JAR each, **When** the client requests the metamodel list, **Then** both names are included. *(covered: `MetamodelControllerTest.testMetamodelNames`)*
2. **Given** the providers directory does not exist or contains no folder with a provider JAR, **When** the client requests the list, **Then** an empty list is returned. *(not covered by tests)*

---

### User Story 2 - Inspect the Ecore metamodels of a provider (Priority: P2)

A client (e.g. the web editor) fetches the Ecore metamodels of a provider as JSON to render palettes and forms for model editing.

**Why this priority**: Needed by the editor UI; VSUM creation works without it.

**Independent Test**: Request the Ecore models of `SystemRootVsum` and compare with the expected JSON.

**Acceptance Scenarios**:

1. **Given** provider `SystemRootVsum` with two `.ecore` files, **When** the client requests its Ecore models, **Then** a JSON array with two objects (one per file, ordered by file name) is returned, each being the XML of the file converted to JSON as described in FR-010. *(count and content covered by `MetamodelControllerTest.testLoadEcoreModels` with a lenient JSON comparison that ignores array order and allows extra fields, `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/controller/MetamodelControllerTest.java:31`; order not covered)*
2. **Given** a name for which no `ecore-models` folder exists, **When** the client requests Ecore models, **Then** the request fails with HTTP 400 and a message naming the missing directory. *(not covered by tests)*

---

### User Story 3 - Provider code drives VSUM behaviour (Priority: P1)

When a VSUM is loaded, the server asks the provider with the matching metamodel name for an initializer, passing the VSUM's storage folder and the server's user-interaction bridge, so that provider reactions can ask the user questions during propagation (feature 004). The provider receives the bridge only if it overrides the two-argument initializer method (see Edge Cases). This story describes a system mechanism rather than a user journey; it is kept as a story because it is exercised through the VSUM and propagation tests.

**Why this priority**: Without provider code there is no VSUM.

**Independent Test**: Create a VSUM for an installed provider and request its view types; the provider's view types are returned.

**Acceptance Scenarios**:

1. **Given** an installed provider, **When** a VSUM of that metamodel is loaded, **Then** the provider initializer receives the storage path and the interaction bridge and returns the virtual model. *(covered indirectly: `VsumControllerTest.test`, `SystemRootEntityInteractionPropagationTest`)*

---

### Edge Cases

- Providers are loaded through one shared class loader that is created on the first load that finds at least one provider JAR and is never rebuilt; provider folders added (or JARs replaced) after that are not picked up until restart, although the folders are re-scanned on every request. If the providers directory was missing or empty at the first load, providers added later are still picked up. [NEEDS CLARIFICATION: is hot-adding providers intended? Code: `modules/vsums/model/services/VsumProviderLoader.java:89-97` creates the loader once with the URLs of the first successful scan; `modules/vsums/model/manager/VsumProviderManager.java:53-56` reloads on every list request.]
- Dependency JARs with the same file name in several providers are added only once (first provider wins). Provider folders are ordered `SystemRootVsum` first, `InteractionDemoVsum` last, all others in case-sensitive string order in between, and the JARs of a `lib/` folder are sorted by name, so the first-wins rule prefers SystemRootVsum's libraries. (`modules/vsums/model/services/VsumProviderLoader.java:49-55,71,75-77,110-123`)
- Consequence of the first-wins rule: in the test resources both providers ship three `lib/` JARs with identical file names but different content, so InteractionDemoVsum's own JARs are never on the class path and it runs SystemRootVsum's consistency, model and view-type code (checked with `cmp` on `remote/src/test/resources/vsum-providers/*/lib/`). The shared class loader delegates to the server's class loader first, so classes the server already contains take precedence over provider copies (`modules/vsums/model/services/VsumProviderLoader.java:94-96`).
- Every metamodel-list request, and every provider lookup that misses the cache, creates new provider instances through a new service loader and then clears and refills the provider cache without synchronization; a concurrent lookup can find the cache empty and get null, and the VSUM load then fails with HTTP 400 (derived from code, not run; `modules/vsums/model/services/VsumProviderLoader.java:100-103`, `modules/vsums/model/manager/VsumProviderManager.java:66-67`, `modules/vsums/model/manager/VsumManager.java:118`).
- The provider interface's default `getInitializer(Path, InteractionResultProvider)` ignores the interaction bridge and calls `getInitializer(Path)`. A provider that does not override it gets no server prompts (feature 004) and no default answers during replay (feature 008) (`VsumProvider/src/main/java/vitruv/tools/framework/remote/vsumprovider/VsumProvider.java:16-19`, repository-root module). Both test providers override it (checked with `javap` on `remote/src/test/resources/vsum-providers/*/vsum-provider.jar`).
- The order of the metamodel names in the list is unspecified (keys of a concurrent hash map, `modules/vsums/model/manager/VsumProviderManager.java:55`); the test only checks membership.
- Two providers reporting the same metamodel name: the later one overwrites the earlier in the catalog. (`modules/vsums/model/manager/VsumProviderManager.java:66-67`)
- The Ecore endpoint resolves the folder by the path segment `name`, not by the name the provider reports; a provider whose folder name differs from its reported metamodel name has no reachable Ecore models.
- XML-to-JSON conversion is generic (full rules in FR-010): an element that occurs once becomes a JSON object, several occurrences become an array (visible in the expected test fixture where `eStructuralFeatures` is an object for single-feature classes). (`modules/vsums/model/services/EcoreModelLoader.java:84-109`, `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/controller/MetamodelControllerTest.java:34-35`)
- The path segment `name` is used to build a file-system path without validation. (`modules/vsums/model/services/EcoreModelLoader.java:50-53`)
- Example provider: `AmaltheaAscet` (Amalthea → ASCET case study, `amalthea-acset-integration/`) is installed as a regular provider folder (`ASYNC-PROPAGATION.md:204-224`); its generated model and reaction code is outside the scope of this specification.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST discover providers by scanning each sub-folder of the configured providers directory for the configured provider JAR file name and add that JAR plus all `*.jar` files of the configured library sub-folder to the provider class path. (`modules/vsums/model/services/VsumProviderLoader.java:39-87`, `remote/src/main/resources/application.yaml:42-44`)
- **FR-002**: System MUST instantiate providers through the Java service-loader mechanism for the provider interface `vitruv.tools.framework.remote.vsumprovider.VsumProvider`. (`modules/vsums/model/services/VsumProviderLoader.java:6,99-104`)
- **FR-003**: System MUST return an empty provider list when the providers directory is missing or contains no provider JAR. (`modules/vsums/model/services/VsumProviderLoader.java:44-46,89-91`)
- **FR-004**: System MUST list the metamodel names reported by all loaded providers, re-scanning the provider folders and re-instantiating all providers on each request; the order of the names is unspecified, and folders added after the shared class loader exists are not loaded (see Edge Cases). (`modules/vsums/controller/MetamodelController.java:28-31`, `modules/vsums/model/manager/VsumProviderManager.java:53-68`)
- **FR-005**: System MUST resolve a provider by metamodel name from a cache and re-scan once if it is not cached. (`modules/vsums/model/manager/VsumProviderManager.java:38-45`)
- **FR-006**: System MUST return the `.ecore` files of `<providersDir>/<name>/ecore-models`, sorted by file name, each converted from XML to a JSON object, as one JSON array. (`modules/vsums/model/services/EcoreModelLoader.java:50-82`)
- **FR-007**: System MUST fail with an error naming the directory if the Ecore folder does not exist. (`modules/vsums/model/services/EcoreModelLoader.java:55-60`)
- **FR-008**: System MUST pass the VSUM storage path and the server's interaction-result provider to the provider initializer when loading a VSUM; the provider uses the bridge only if it overrides the two-argument initializer (see Edge Cases). (`modules/vsums/model/manager/VsumManager.java:116-118`, `VsumProvider/src/main/java/vitruv/tools/framework/remote/vsumprovider/VsumProvider.java:16-19`)
- **FR-009**: System MUST order provider folders so that `SystemRootVsum` is scanned first and `InteractionDemoVsum` last, and add duplicate library file names only once. (`modules/vsums/model/services/VsumProviderLoader.java:75-77,110-123`)
- **FR-010**: System MUST encode each `.ecore` file as JSON as follows: the attributes and children of the root element form the top-level object (the root element name `ecore:EPackage` is dropped); attributes and child elements both become fields; namespace prefixes are stripped from attribute names (`xmi:version` → `version`, `xsi:type` → `type`); all values are strings (`"lowerBound":"1"`, `"containment":"true"`); a child element that occurs once becomes an object, one that occurs several times becomes an array; the objects are pretty-printed and joined into one array. Whether namespace declarations (`xmlns:*`) appear in the output was not verified, because the test comparison is lenient. (`modules/vsums/model/services/EcoreModelLoader.java:37,62-73,89-109`; input `remote/src/test/resources/vsum-providers/SystemRootVsum/ecore-models/model.ecore:2-5` vs expected fixture `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/controller/MetamodelControllerTest.java:34`)

### Key Entities *(include if feature involves data)*

- **VSUM provider**: plug-in packaged as a folder with provider JAR, dependency JARs and Ecore files; reports a metamodel name and creates VSUM initializers. Interface comes from the separate `VsumProvider` module (`pom.xml` dependency `tools.vitruv.devWebHub.backend.vsumprovider`, `remote/pom.xml:66`).
- **Ecore model (JSON)**: JSON rendering of one `.ecore` file of a provider.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: With the two test provider folders, the metamodel list contains `SystemRootVsum` and `InteractionDemoVsum` (from `MetamodelControllerTest.testMetamodelNames`).
- **SC-002**: The Ecore endpoint returns exactly 2 models for `SystemRootVsum` that contain the fixture JSON; the comparison is lenient, so order and extra fields are not checked (from `MetamodelControllerTest.testLoadEcoreModels`, `remote/src/test/java/tools/vitruv/framework/remote/modules/vsums/controller/MetamodelControllerTest.java:31`).
- **SC-003**: DRAFT – A newly deployed provider folder appears in the metamodel list within one request without restart (target, not met as-built: folders added after the shared class loader exists are not loaded, `modules/vsums/model/services/VsumProviderLoader.java:93-97`).
- **SC-004**: DRAFT – The metamodel list responds in under 1 s with 10 installed providers.

## Assumptions

- Providers are trusted code: any JAR in the providers directory is executed in the server process; there is no signature or allow-list check.
- The folder name of a provider equals the metamodel name it reports (needed for the Ecore endpoint and for the metamodels involved in a Hub inconsistency, feature 005: `modules/vsums/usecases/InconsistencyUseCases.java:398-404` → `modules/users/model/services/KnowledgeMetamodelCatalog.java:47-55`). The knowledge-metamodel list of feature 007 takes package names from the `.ecore` files instead of folder names (`modules/users/model/services/KnowledgeMetamodelCatalog.java:20-24,72-80`).
- Configuration: providers directory `./vsum-providers`, JAR name `vsum-provider.jar`, library folder `lib` (`remote/src/main/resources/application.yaml:42-44`); tests use `./src/test/resources/vsum-providers` (`remote/src/main/resources/application-test.yaml:42`).
- `README.md:96` names the service file `META-INF/services/vitruv.tools.framework.remote.vsumprovider.VsumProvider`, consistent with the interface imported by the loader.

## API Contract (as built)

| Method | Path | Request | Response | Status codes | Source |
|---|---|---|---|---|---|
| GET | `/api/v1/metamodels` | – | `["<metamodelName>", ...]` (order unspecified) | 200; 400 if scanning fails | `modules/vsums/controller/MetamodelController.java:28-31`, `modules/vsums/model/manager/VsumProviderManager.java:55` |
| GET | `/api/v1/metamodels/{name}/ecore-models` | – | JSON array of Ecore objects encoded as in FR-010 (`application/json`) | 200; 400 missing folder or parse error | `modules/vsums/controller/MetamodelController.java:39-42` |

**Discrepancies with `VitruviusServer-openapi.yaml`**:

- OpenAPI types the Ecore response as `string` (`VitruviusServer-openapi.yaml:487-493`); the code returns a JSON array (body is a raw JSON string written with `application/json`).
- OpenAPI documents no error responses for either endpoint; the code returns 400 with a plain-text message (`config/GlobalExceptionHandler.java:36-41`).
- OpenAPI declares response media type `*/*` for `GET /api/v1/metamodels` (`VitruviusServer-openapi.yaml:470`); the code returns JSON.
- The knowledge-metamodel list (`/api/v1/users/knowledge-metamodels`) reads the same provider folders but is specified in feature 007.
