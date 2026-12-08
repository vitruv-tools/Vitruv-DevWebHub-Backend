# Backend modules

The backend becomes a modular monolith (spec 006 in `vitruv-devwebhub-specs`, FR-001; module map and ownership from its `data-model.md`). Until a module is its own Maven module, it is a set of classes in `remote`, defined in [`ModuleMap`](../remote/src/test/java/tools/vitruv/framework/remote/architecture/ModuleMap.java). [`ModuleRulesTest`](../remote/src/test/java/tools/vitruv/framework/remote/architecture/ModuleRulesTest.java) checks the allowed dependencies; existing violations are frozen in [`archunit_store`](../remote/src/test/resources/archunit_store/), which may only shrink. New violations fail the build. A fixed violation fails it too, until the pull request commits the smaller store; update the store with `./mvnw verify -Darchunit.freeze.store.default.allowStoreUpdate=true`.

## Modules

| Module | Responsibility | May depend on | Owned tables |
|---|---|---|---|
| `platform-commons` | Shared technical code: base entities, error handling, JSON serialization of models, monitoring | – (libraries only) | – |
| `core-api` | In-process contract of the core: snapshot queries, commands, propagation events, `PropagationGuard`, `ParkingHandler` | `platform-commons` | – |
| `identity-api` | Public API of `identity`: user lookup, knowledge catalog, profile events | `platform-commons` | – |
| `inconsistency-hub-api` | Contract for reporting and querying inconsistencies | `platform-commons` | – |
| `vsum-core` | VSUMs, providers, views, propagation, tasks and interactions; the only stateful module | `core-api`, `identity-api`, `platform-commons` | `vsum-infos`, `view-updates`, `view_updates_selected_objects_eclasses` |
| `identity` | Token claims, user profiles, knowledge metamodels, name search | `identity-api`, `core-api`, `platform-commons` | `users`, `user-metamodels` |
| `feature-inconsistency-hub` | The Hub: items, context, comments, resolution | `inconsistency-hub-api`, `core-api`, `identity-api`, `platform-commons` | `open-inconsistencies`, `inconsistency-comments`, `inconsistency-comment-mentions` |
| `feature-editor` | REST API for VSUMs, views, metamodels and tasks | `core-api`, `inconsistency-hub-api`, `identity-api`, `platform-commons` | – |
| `remote` (assembly) | Application, web configuration, `@IntegrationTest` suites | all | – |

The three `-api` modules have no classes yet. `platform-realtime` and `metamodel-catalog` are reserved and created with their first user. No JPA relation crosses a module; other modules refer to these tables by ID.

## Adding a module

A new Maven module goes into the `<modules>` of `pom.xml`, into the dependencies of `remote/pom.xml` and into the dependencies of [`coverage-report/pom.xml`](../coverage-report/pom.xml). Sonar reads the aggregate report of `coverage-report` (profile `coverage`) and each module's own report. JaCoCo's `report-aggregate` reads only direct dependencies: without the entry, the new module's classes get the coverage of its own tests only, not of tests in other modules (spec 006 decision 71).

## Joint spec requirements by module

REST endpoints for VSUMs, views, metamodels and tasks are exposed by `feature-editor`; the table names the module that implements the server behaviour.

| Joint spec | `identity` | `vsum-core` | `feature-inconsistency-hub` | `platform-commons` | assembly |
|---|---|---|---|---|---|
| 001 | FR-008, FR-012, FR-013, FR-019–FR-021, FR-023–FR-025 | – | – | FR-022 | – |
| 002 | FR-025 (token part) | FR-002–FR-008, FR-010–FR-012, FR-018–FR-021, FR-024, FR-027–FR-029, FR-031, FR-034, FR-035 | FR-033 | FR-026 | FR-023, FR-030 |
| 003 | FR-018 (token part) | FR-002–FR-004, FR-007–FR-010, FR-014–FR-017, FR-019–FR-027, FR-029, FR-030 | FR-011, FR-012, FR-028 | – | – |
| 004 | FR-022, FR-027 | FR-020, FR-023, FR-024, FR-026 | FR-002–FR-004, FR-007–FR-010, FR-012–FR-015, FR-017, FR-019, FR-021, FR-028, FR-030 | FR-029 | – |
