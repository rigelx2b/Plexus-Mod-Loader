# ADR-0016: The Fabric Loader API for Fabric mods

- Status: accepted, 2026-10-21

## Context

Most Fabric mods call `FabricLoader.getInstance()` to look up other mods, the config folder or entrypoints. Plexus Mod Loader does not start Fabric Loader, so these calls need something behind them. Fabric's public API reads two internal fields: `FabricLoaderImpl.INSTANCE` and `DefaultLanguageAdapter.INSTANCE`.

## Decision

- The Fabric bridge jar contains Fabric Loader's public API and only the internal code that API needs, such as the version parser, with its Apache-2.0 license. Fabric Loader itself is not included.
- The bridge supplies its own `FabricLoaderImpl` and `DefaultLanguageAdapter` with the same names and fields. They pass every call to `FabricLoaderRuntime`. They are not Fabric's implementation.
- `FabricLoaderRuntime` is attached after the mods are chosen and before any entrypoint runs. If this step fails, the start stops with `PLEXUS-COMPAT-003`.
- Fabric mods see every loaded mod of every loader, plus the built-in `minecraft`, `java` and `fabricloader`.
- Each entrypoint declaration has one instance, the same one Plexus Mod Loader itself calls.
- A language adapter comes from the loaded mod that declares it. Using one is treated as a dependency on that mod.

## Consequences

- Other members of Fabric Loader's internal classes are not provided. The link check ([ADR-0014](0014-cross-loader-dependencies-and-link-check.md)) blocks a mod that uses a missing one (`PLEXUS-COMPAT-111`).
- `getGameInstance` and `getMappingResolver` were left out at first and are now provided.
- A new Fabric Loader version means checking again which internal classes the API needs. `plexus-bridge-fabric/build.gradle.kts` lists them.
