# ADR-0027: Quilt mods on Plexus Mod Loader

- Status: accepted (2026-10-24); decisions 5 and 6 changed on 2026-11-02
- Related: [ADR-0014](0014-cross-loader-dependencies-and-link-check.md), [ADR-0015](0015-fabric-nested-jars.md), [ADR-0016](0016-fabric-loader-api.md), [ADR-0018](0018-fabric-class-tweakers.md), [ADR-0020](0020-fabric-mixin-and-runtime-fidelity.md)

## Context

Many Quilt builds contain only `quilt.mod.json`, so Fabric support does not cover them. That file has its own meaning: a bare version `1.0.0` means `^1.0.0`, and dependencies can be optional, grouped or conditional. In Quilt Loader, Fabric and Quilt mods share one Mixin and one entrypoint store.

## Decision

Plexus Mod Loader reads `quilt.mod.json` with Quilt Loader's rules and runs Quilt mods on the launch machinery of the Fabric bridge. It packs the public API of Quilt Loader `0.31.0-beta.4` and answers it from its own runtime. Quilt Loader itself does not run, because it would bring a second class loader, resolver and Mixin service.

## Numbered decisions

1. **Sibling bridge.** `QuiltBridge` lives in `plexus-bridge-fabric` next to `FabricBridge`, which owns Mixin, class tweakers and entrypoints for both loaders. Quilt metadata keeps its own model (`QuiltModDescription`) and is not converted to Fabric's.
2. **Jars with both files.** A jar with `fabric.mod.json` and `quilt.mod.json` is assessed as a Fabric mod, with notice `PLEXUS-COMPAT-310`. Quilt Loader would use `quilt.mod.json`.
3. **Versions.** Versions and ranges are Quilt Loader's own classes. `QuiltVersionSpecifier` ports only the parsing of version strings.
4. **Quilt Loader API.** The API classes and the helpers they need are packed. The bridge supplies its own `QuiltLoaderImpl`, `GameProvider` and `DefaultLanguageAdapter`, backed by `QuiltLoaderRuntime`, which lists the loaded mods of every loader. A Quilt mod that uses Quilt Loader classes or members not provided is blocked with `PLEXUS-COMPAT-111`.
5. **QSL entrypoints.** Plexus Mod Loader does not run `init`, `client_init` and `server_init` (`PLEXUS-COMPAT-303`), as Quilt Loader does not without Quilt Standard Libraries (QSL). Exception: a class that itself implements the Fabric initializer of the same phase runs as that Fabric phase (`PLEXUS-COMPAT-311`).
6. **Error codes.** Quilt findings use `PLEXUS-COMPAT-300` to `312`. Metadata that Quilt Loader refuses is `300`, and a loader plugin is `301`; both block the mod. A dependency on a QSL module is explained by `308`. Code `302` is retired: language adapters run, and only an adapter that no loaded mod provides blocks (`312`).
7. **Dependencies.** `BridgedDependency` expresses Quilt's `optional`, `unless` and arrays: any member is enough in `depends`, all must match in `breaks`. The Maven group in `group:id` is not checked, because mod IDs are one namespace across loaders.
8. **Nested jars.** A Quilt mod may nest Quilt and Fabric mods. A nested Quilt mod with `load_type` `if_required`, the default, loads only when a loaded mod needs it (`PLEXUS-COMPAT-307` otherwise).
9. **Shared machinery.** Quilt `mixin` configurations join the one Mixin at compatibility level 0.10.0, and every `access_widener` entry applies. `@ClientOnly`, `@DedicatedServerOnly` and `@Requires` are honoured in Quilt mod jars only.

Other labels in the code:

- **Background 7:** Quilt Loader itself runs only `pre_launch`, `preLaunch`, `main`, `client` and `server`.
- **Q3:** the step that added the Quilt test mods and the `compatibilityMatrix` scenarios `quiltOnly`, `quiltFabricPlexus` and `quiltBlocked`. Its note: a `quilt_` prefix alone does not make a mod ID a QSL module.
- **Q5 to Q11:** later checks: choosing the Quilt corpus (Q5), client (Q6), dedicated server (Q7), installed profiles and servers (Q8), the same on the 26.1 versions (Q9), comparison with real Quilt Loader (Q10), benchmarks (Q11).

## Consequences

- Fabric and Quilt mods see each other through both loader APIs.
- Known differences from Quilt Loader: decision 2, the unchecked Maven group, and Mixin configuration names, which must be unique across mods (`PLEXUS-COMPAT-134`).
- Upgrading Quilt Loader means checking the packed classes, the replacement classes and the ported code again.
- Before Minecraft 26.1, Quilt mods are translated from intermediary names ([ADR-0037](0037-translate-intermediary-mods-on-the-players-machine.md)).
- QSL has no release for 26.x. [ADR-0048](0048-qsl-and-quilt-config-before-26-1.md) changes decisions 4 and 5 before 26.1: it adds the Quilt Config API and downloads QSL where a build exists, and QSL then runs its own entrypoints.
