---
name: plexus-architecture-and-code-style
description: Use in the Plexus Mod Loader repository when creating Java classes, packages or Gradle modules, deciding which module code belongs in, choosing or changing names, changing responsibilities or the direction of dependencies, writing a module README (eight fixed topics) or an ADR, or reviewing the structure of code. Read this guide before searching the code when the problem is structural, such as one class that parses, stores and handles networking, names like Manager, Helper or Utils, splitting a huge class, or a module without a README. Also for "where does this go?", "is this name good?", "refactor this" and "make a new module". The other plexus-* guides use it as their shared rules.
---

# Plexus Mod Loader architecture and code style

## Overview

A name in this code should tell what the class does, which system owns it and which layer it may depend on. This guide holds the **shared rules** of all `plexus-*` guides, and the others do not repeat them. Repository facts (where supported versions are listed, the checks, error codes, commits) are in `AGENTS.md`.

## Shared rules for all plexus-* work

1. **Read the reference documents first.** Find the parts you need, and refer only to what exists.
   - How the loader works now: `ARCHITECTURE.md`. Folders and documents: `docs/README.md`. The module: its `README.md`
   - Decisions: `docs/adr/`, listed in `docs/adr/README.md`
2. **If documents and code disagree**, do not overwrite one with the other on your own. Report the difference. `ARCHITECTURE.md`, the ADRs and the code describe the current state.
3. **Keep what is settled apart from what must be checked.** Supported Minecraft versions, Java versions and task names are settled in `gradle/minecraft-versions.properties`, `AGENTS.md` and `docs/DEVELOPMENT.md`. Check Minecraft's internal members and the behaviour of other loaders (Fabric Loader, Quilt Loader, Forge, NeoForge, FML) in the real jar with `javap` or in the source of that version, not from memory. Write `TBD` only for what is not decided yet.
4. **Call something done only on the evidence of a run.** If you could not run a check, say so and say what it leaves open.
5. If you bring in a way of working that differs from the existing code, explain why it is better and change only what needs it. Record decisions about class loading, version mapping, the transformation engine and the loader bridges as an ADR. Give it the number after the highest one in `docs/adr/README.md`. Its status starts as proposed and becomes accepted. Gaps in the numbers are records that are not in this repository, so do not fill them.

## Where code goes

`DEVELOPING.md` section 4 has the module tree, and `docs/README.md` covers the module families that repeat per Minecraft version. In short:

| Layer | Modules | Packages |
|---|---|---|
| Public API (no Minecraft types) | `plexus-runtime-api`, `plexus-lifecycle-api`, `plexus-event-api`, `plexus-game-api`, `plexus-system-api` | `dev.plexusmodloader.api.*` |
| Runtime | `plexus-runtime-impl`, `plexus-system-registry`, `plexus-mod-metadata` | `dev.plexusmodloader.runtime.*` |
| Transforms | `plexus-transform-api` (rule declarations), `plexus-transform-engine` (execution) | `dev.plexusmodloader.internal.transform.*` |
| Per Minecraft version | `plexus-version-adapter-v<id>`, `plexus-game-v<id>`, with the contracts in `plexus-version-adapter-api` | `dev.plexusmodloader.game.version.*`, `dev.plexusmodloader.game.layer.*` |
| Other loaders | `plexus-bridge-api` (interfaces), `plexus-bridge-fabric` (Fabric and Quilt), `plexus-bridge-forge` (Forge and NeoForge) | `dev.plexusmodloader.compat.*` |
| Other loaders, per Minecraft version | `plexus-fabric-api-forge-v<id>`, `plexus-fabric-api-neoforge-v<id>` (ADR-0031), `plexus-forge-on-neoforge-v<id>` (ADR-0051) | See each module's README |
| Start and distribution | `plexus-bootstrap`, `plexus-early-window` (the loading window, a process of its own), `plexus-installer` | `dev.plexusmodloader.bootstrap`, `dev.plexusmodloader.earlywindow`, `dev.plexusmodloader.installer` |
| Everything else | `examples/`, `test-mods/`, `templates/`, `tools/`, `build-logic/` | |

`-api` in a module name does not make it public. `plexus-transform-api`, `plexus-bridge-api` and `plexus-version-adapter-api` are for the loader's own modules.

- Direction of dependencies: the API does not depend on implementations. Names of Minecraft classes stay in the modules that carry a version in their name. Types of other loaders do not appear in the public Native API. There are no cycles.
- A change to `plexus-game-v<id>` goes into the same code of the other supported versions (ADR-0010, ADR-0011). Make the modules of a new version with `newMinecraftVersion`.
- Create a module only when there is a real boundary between responsibilities. Do not create empty modules in advance.

## Before a change

- [ ] I searched for something that already does this (interfaces, callers, tests)
- [ ] I checked whether an existing abstraction can express it, so that no second framework appears
- [ ] The change keeps the direction of dependencies above

## Names

| Suffix or form | Meaning |
|---|---|
| `...Definition` | Data that defines something, such as `TransformRuleDefinition` |
| `...Instance` / `...Runtime` | An object that lives while the game runs |
| `...Policy` | A policy |
| `...Provider` | An implementation that can be replaced |
| `...Registry` | Registration, lookup and the rule for duplicates |
| `...Resolver` | Resolves names or dependencies, such as `CrossLoaderModResolver` |
| `...Planner` / `...Executor` | Makes a plan / carries out a finished plan |
| `...Controller` / `...Coordinator` | Handles state changes and input / puts the steps of several parts in order |
| `...Access` / `...View` / `...Editor` | A boundary for access / limited reading / limited changes |
| `...ProblemCode` | The stable error codes of one area |

- Do not add classes named `Manager`, `Helper` or `Utils` (`AGENTS.md`, principle 9). Put what the class does into its name, as in `ModDependencyResolver` or `ClassTransformPlanner`.
- `Common`, `Data`, `Service` and `Handler` are too vague alone. Use them only when the rest of the name says exactly what is meant, as in `BlockEntityData`, or when a contract from outside sets the name, as in `PlexusMixinService`.
- IDs of mods, systems and resources are value objects, not strings. One top-level class per file. Use only well-known abbreviations such as JVM, API, ID and JSON.
- Use the same verbs for extending things: `Observe`, `Configure`, `Register`, `Extend`, `Override`, `Replace`, `Intercept`, `Transform`, `Migrate`. Write `replaceProvider(...)`, not a vague `hook()`.

## Structure

- One module has one responsibility, and one class has one main reason to change. Do not mix serialization, registration, rendering, networking and storage in a class.
- Keep API interfaces apart from their default implementations, and mark stability with `@ApiStability`, as in `plexus-api-design`.
- A new module gets a `README.md` on these topics: what it does, what it owns, what it does not do, its dependencies, entry points, build and tests, flow, limits. Add the module to the tree in `DEVELOPING.md` and, if it needs its own line, to the folder table in `docs/README.md`.

## Renaming

Change the references in code, tests, documents, examples and settings (`plexus.mod.json`, Gradle files, `settings.gradle.kts`, `.run/`) together. Then search to confirm that none are left.

## Common mistakes

- Taking example code in a document for the real API. The code decides.
- Fixing one Minecraft version and forgetting the modules of the others.
