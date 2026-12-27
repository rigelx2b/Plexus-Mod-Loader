---
name: plexus-loader-compatibility
description: Use in Plexus Mod Loader for loading Fabric, Quilt, Forge, NeoForge and Plexus (Native) mods and running them together. Covers dependencies and blocking chains across loaders, the loader bridges (plexus-bridge-fabric, plexus-bridge-forge, ModLoaderBridge, GameHost), the Fabric Loader API, Mixin, nested jars and class tweakers, Forge and NeoForge as hosts, Forge mods on NeoForge, finding out why a mod does not load (PLEXUS-COMPAT-* codes), running and reading compatibilityCorpus and compatibilityMatrix, adding test-mods, and updating docs/COMPATIBILITY.md. Use it for requests such as "does this mod work?", "support mods like Sodium, Lithium or JEI" or "stop these mods from crashing together".
---

# Plexus Mod Loader compatibility with other loaders

**Shared rules:** `plexus-architecture-and-code-style`.

## Current state: read this first

`docs/COMPATIBILITY.md` says what is supported on each Minecraft version, with the loader versions, the known limits and the most common codes. Read it and the matching decision records before you start. This guide does not repeat them, because they change with each release.

Decision records, in `docs/adr/`:

| Topic | Records |
|---|---|
| Dependencies across loaders, link check | ADR-0014 |
| Nested jars, Fabric Loader API, class tweakers | ADR-0015, ADR-0016, ADR-0018 |
| Mixin and running Fabric mods as Fabric Loader does | ADR-0020 |
| Forge as host | ADR-0021, ADR-0024 |
| NeoForge as host | ADR-0026, ADR-0043 |
| Quilt, QSL | ADR-0027, ADR-0048 |
| Other loaders' mods in the host's mod list | ADR-0025 |
| Fabric or Quilt mixins on a game that a host patched | ADR-0030, ADR-0031, ADR-0032 |
| Fabric mods, Forge and NeoForge before 26.1 | ADR-0037, ADR-0038 |
| Forge mods on NeoForge | ADR-0051 |

The versions of Fabric Loader, Mixin and Quilt Loader that the bridges follow are in `gradle/libs.versions.toml`.

## Claims about compatibility

A jar that loads is not proof that the mod works. Base every claim on results of `compatibilityMatrix` and `compatibilityCorpus`, and say which features were not tried.

In code, a bridge gives each mod a `CompatibilityStatus`:

| Status | Meaning | Loaded |
|---|---|---|
| `VERIFIED` | Passed the defined test plan | Yes |
| `PARTIAL` | Works with known feature limits | Yes |
| `EXPERIMENTAL` | Only some experiments cover this path | Yes |
| `BLOCKED` | Cannot run, for a known reason | No |
| `UNTESTED` | Not assessed | No |

## Main principle: a decision instead of a crash

Before game code runs, every mod is either **loaded, or left out with a reason** (an error code). `ARCHITECTURE.md` describes the steps.

- A bridge (`ModLoaderBridge` in `plexus-bridge-api`) reads the metadata and reports what a mod needs and what is not supported. It must never pretend support. Forge and NeoForge run their own code through a `GameHost`, which loads their mods itself.
- `CrossLoaderModResolver` settles required dependencies, versions, `breaks` and duplicate IDs across loaders. A mod that needs a blocked mod is blocked too and gets every reason (`PLEXUS-COMPAT-114`).
- `ModLinkVerifier` finds references to classes and members that do not exist in this run, for example `PLEXUS-COMPAT-111` and `PLEXUS-COMPAT-112`. Some findings, such as `PLEXUS-COMPAT-113`, are information and do not block.
- `HostPatchCheck` compares Fabric and Quilt mixins with the game that Forge or NeoForge patched. If one mixin cannot work as written, the whole mod is left out with `PLEXUS-COMPAT-224`. Do not skip single injections to make a mod load.
- If a Plexus mod depends on a blocked mod of another loader, the start stops with `PLEXUS-DEPENDENCY-009`.
- A new kind of decision gets a new error code. Do not change what an existing code means, and never reuse a retired number. `PLEXUS-COMPAT-104`, `138`, `213` and `214` are retired.

## Looking into one mod

1. **Metadata:** the loader (`fabric.mod.json`, `quilt.mod.json`, `META-INF/mods.toml`, `META-INF/neoforge.mods.toml` or `plexus.mod.json`), ID and version, target Minecraft and Java, dependencies including nested jars, entrypoints. One jar can hold metadata for several loaders.
2. **Decision:** read the error code and reason in `logs/latest.log` or in the corpus output. If the mod is in a real mod set, look at `plexus-bootstrap/compat/mod-corpus-*.json` and the last results.
3. **Judge each area on its own**, not with one verdict: metadata, initialization and lifecycle, API calls, events, registries, resources, class changes (Mixin, access wideners and class tweakers, coremods, access transformers), networking, saving and worlds, client-only code.
4. **Known risks:** the same class changed at different stages, different mapping names, different event order or registration times, assumptions about a loader's internals, client-only classes loaded on a server.
5. **Sources:** check a loader's behaviour in the documentation or source of the exact version used here, not from memory.

## Recording a failure

Write down the mod ID and version, the Minecraft version, the loader or bridge, the target class or system, the stage that failed, the error code, the cause and the current state.

## Conflicts

When two mods change the same method in ways that cannot be combined, use the same ID, or replace the same system, do not pick one by guessing. Report the conflict with both mod IDs, the target and what the player can do.

One case is settled by rule. If the same mod is installed for several loaders, one build runs and the others are left out (`PLEXUS-COMPAT-139`).

## Keep the paths apart

- Mods of other loaders keep the API behaviour and lifecycle of their own loader. Fabric entrypoints run at the same point in the game as under Fabric Loader (ADR-0020).
- Plexus mods initialize earlier, before Minecraft starts. A Plexus mod that depends on a Fabric mod can see its classes in the entrypoint, but the Fabric mod is not initialized yet. `LifecycleEvents.MODS_INITIALIZED` is the place to use it (ADR-0022).
- Bridge types must not leak into the public Native API. Do not claim that an existing mod was "converted" to a Plexus mod.
- Measure the cost of a compatibility path on its own, as in `plexus-performance-validation`.

## Checking

`docs/DEVELOPMENT.md` lists the tasks, the versions they run on and what they need.

| Purpose | How |
|---|---|
| Reproduce one case | A small mod in `test-mods/<name>`, added to `settings.gradle.kts`, to the table in `test-mods/README.md` and to a `compatibilityMatrix` scenario |
| Mixed sets, dependency chains, regressions | `:plexus-bootstrap:compatibilityMatrix` (headless), or one scenario by its own task name |
| Real mods | `:plexus-bootstrap:compatibilityCorpus` (headless, network) |
| Real mods of one loader in the client | `corpusFabricClient`, `corpusQuiltClient`, `corpusForgeClient`, `corpusNeoForgeClient`, `corpusForgeOnNeoForgeClient` (window) |
| Forge or NeoForge alone | `forgeWorldTest`, `neoForgeWorldTest`, and on 26.2 `forgeGameTest`, `neoForgeGameTest` |
| Fabric beside a host | `corpusFabricForge`, `corpusFabricNeoForge`, and on 26.2 `forgeFabricGameTest`, `neoForgeFabricGameTest` |

Results differ between Minecraft versions, so report each version on its own. A skipped scenario has not passed. When a result changes, update `docs/COMPATIBILITY.md` with the numbers and the task they come from, and add a changelog entry. Say plainly which combinations were not tested.
