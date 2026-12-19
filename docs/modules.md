# Backend modules

The backend becomes a modular monolith (spec 006 in `vitruv-devwebhub-specs`, FR-001; module map and ownership from its `data-model.md`). Each module is its own Maven module and one direct sub-package of `tools.vitruv.framework.remote`, which makes it a module for Spring Modulith. Its `package-info.java` declares the modules it may use (`@ApplicationModule(allowedDependencies = …)`); its sub-packages are internal unless marked `@NamedInterface`. Two tests in `app-devwebhub` check the rules; every violation fails the build:

- [`ModulithTest`](../app-devwebhub/src/test/java/tools/vitruv/framework/remote/architecture/ModulithTest.java) runs Spring Modulith's `verify()`: allowed dependencies, no access to another module's internal packages, no cycles. It checks the main classes of all modules, no test classes.
- [`ModuleRulesTest`](../app-devwebhub/src/test/java/tools/vitruv/framework/remote/architecture/ModuleRulesTest.java) checks what Spring Modulith does not: every class belongs to a module, `core-api` exposes no EMF or Vitruv types, and entities and repositories are used only by their owning module. [`ModuleMap`](../app-devwebhub/src/test/java/tools/vitruv/framework/remote/architecture/ModuleMap.java) maps each module to its package. These rules see the main classes of all modules but only the test classes of `app-devwebhub`.

[`HubModuleTest`](../app-devwebhub/src/test/java/tools/vitruv/framework/remote/hub/HubModuleTest.java) and [`EditorModuleTest`](../app-devwebhub/src/test/java/tools/vitruv/framework/remote/editor/EditorModuleTest.java) start one module alone (`@ApplicationModuleTest`) with the other modules' ports mocked. [`ModuleDiagramsTest`](../app-devwebhub/src/test/java/tools/vitruv/framework/remote/architecture/ModuleDiagramsTest.java) writes the [module diagrams](modules/) (PlantUML): [the dependencies between modules](modules/components.puml) (without `config`, which no module uses and which uses none) and one diagram per module; commit them when they change.

## Modules

| Module | Package | Responsibility | May depend on | Owned tables |
|---|---|---|---|---|
| `platform-commons` | `platformcommons` | Shared technical code: base entities, error handling, JSON serialization of models, monitoring | – (libraries only) | – |
| `core-api` | `coreapi` | In-process contract of the core: snapshot queries, commands, propagation events, `PropagationGuard`, `ParkingHandler` | `platform-commons` | – |
| `identity-api` | `identityapi` | Public API of `identity`: user lookup, knowledge catalog, profile events | `platform-commons` | – |
| `inconsistency-hub-api` | `hubapi` | Contract of the Hub for other features: `InconsistencyItems` and the item response | `platform-commons` | – |
| `vsum-core` | `vsumcore` | VSUMs, providers, views, propagation, tasks and interactions; the only stateful module | `core-api`, `identity-api`, `platform-commons` | `vsum-infos`, `view-updates`, `view_updates_selected_objects_eclasses` |
| `identity` | `identity` | Token claims, user profiles, knowledge metamodels, name search | `identity-api`, `core-api`, `platform-commons` | `users`, `user-metamodels` |
| `feature-inconsistency-hub` | `hub` | The Hub: items, context, comments, resolution | `inconsistency-hub-api`, `core-api`, `identity-api`, `platform-commons` | `open-inconsistencies`, `inconsistency-comments`, `inconsistency-comment-mentions` |
| `feature-editor` | `editor` | REST API for VSUMs, views, metamodels and tasks | `core-api`, `inconsistency-hub-api`, `identity-api`, `platform-commons` | – |
| `app-devwebhub` (assembly) | base package and `config` (a module of its own for Spring Modulith, without declared dependencies); tests in `architecture` and `helper`, and every `@IntegrationTest` suite, whatever its package | Application, web configuration, `@IntegrationTest` suites | all (`config`: only the modules' APIs) | – |

Packages are relative to `tools.vitruv.framework.remote`. `platform-realtime` and `metamodel-catalog` are reserved and created with their first user. No JPA relation crosses a module; other modules refer to these tables by ID.

## Adding a module

A new module needs these changes:

- Package: its own direct sub-package of `tools.vitruv.framework.remote` with a `package-info.java` that declares `@ApplicationModule(allowedDependencies = …)` (write `"coreapi :: **"` to allow a module's base package and all its named interfaces).
- Its `pom.xml`: `spring-modulith-api` as an optional dependency (for the annotations), the modules it uses, and the Spring artifacts its own classes need, e.g. `spring-context` for `@Component`. The API modules bring no Spring dependency.
- Build: the Maven module goes into the `<modules>` of [`pom.xml`](../pom.xml), into the dependencies of [`app-devwebhub/pom.xml`](../app-devwebhub/pom.xml) and into the dependencies of [`coverage-report/pom.xml`](../coverage-report/pom.xml). Sonar reads the aggregate report of `coverage-report` (profile `coverage`) and each module's own report. JaCoCo's `report-aggregate` reads only direct dependencies: without the entry, the new module's classes get the coverage of its own tests only, not of tests in other modules (spec 006 decision 71).
- Checks and docs: an entry in `ModuleMap` and in `ModulithTest.modulesAreTheKnownOnes`, and a row in the [module table](#modules). Run `ModuleDiagramsTest` and commit the changed `docs/modules/components.puml` and the new `docs/modules/module-<package>.puml`.

## Joint spec requirements by module

REST endpoints for VSUMs, views, metamodels and tasks are exposed by `feature-editor`; the table names the module that implements the server behaviour.

| Joint spec | `identity` | `vsum-core` | `feature-inconsistency-hub` | `platform-commons` | assembly |
|---|---|---|---|---|---|
| 001 | FR-008, FR-012, FR-013, FR-019–FR-021, FR-023–FR-025 | – | – | FR-022 | – |
| 002 | FR-025 (token part) | FR-002–FR-008, FR-010–FR-012, FR-018–FR-021, FR-024, FR-027–FR-029, FR-031, FR-034, FR-035 | FR-033 | FR-026 | FR-023, FR-030 |
| 003 | FR-018 (token part) | FR-002–FR-004, FR-007–FR-010, FR-014–FR-017, FR-019–FR-027, FR-029, FR-030 | FR-011, FR-012, FR-028 | – | – |
| 004 | FR-022, FR-027 | FR-020, FR-023, FR-024, FR-026 | FR-002–FR-004, FR-007–FR-010, FR-012–FR-015, FR-017, FR-019, FR-021, FR-028, FR-030 | FR-029 | – |
