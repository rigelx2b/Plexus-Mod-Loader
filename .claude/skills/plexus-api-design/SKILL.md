---
name: plexus-api-design
description: Use when designing, adding, extending, renaming, retiring or reviewing the Plexus Mod Loader Native API, the dev.plexusmodloader.api.* packages that Plexus mods use (events, registries, blocks, items, entities, worlds, commands, networking, storage, resources, rendering and client, game tests, system replacement with SystemProvider and more). Also when deciding stability levels (@ApiStability), thread rules, call times, Javadoc or examples. This includes requests that open up a new ability for mods, such as "let mod developers do X" or "add something like Fabric API's Y".
---

# Plexus Mod Loader API design

**Shared rules:** `plexus-architecture-and-code-style`.

## Overview

Think of the API in four levels: Level 1 (declare content), Level 2 (extend a system), Level 3 (advanced hooks) and Level 4 (low-level transforms). Ordinary work should be possible at a low level. Implementation classes, the transformation engine and Minecraft types must not leak into the public API.

## Look here first

- The current API: the source and Javadoc of the modules below, their `README.md` files, and the [API reference](https://www.plexusmc.net/docs/api-reference/) on the website
- Where things are: public types are in `dev.plexusmodloader.api.*`, in the modules `plexus-runtime-api`, `plexus-lifecycle-api`, `plexus-event-api`, `plexus-game-api` and `plexus-system-api`. Game features such as content, worlds, entities and commands are in `plexus-game-api`. Each supported version implements them in `dev.plexusmodloader.game.layer.*` of its `plexus-game-v<id>` (ADR-0010)
- Search for an API that already does the job, and for the verbs and patterns that existing APIs use

## What to decide for a new API

| Item | What to settle |
|---|---|
| Purpose and level | Which of the levels 1 to 4 it is. If a lower level is enough, use that |
| Kind of operation | `READ`, `WRITE`, `REGISTER`, `EXTEND`, `REPLACE`, `INTERCEPT`, `TRANSFORM`, `MIGRATE` or `INSPECT` |
| Stability | `@ApiStability(StabilityLevel.X)` with `STABLE`, `PREVIEW`, `VERSION_BOUND`, `INTERNAL` or `UNSAFE` (`dev.plexusmodloader.api.stability`). A new API usually starts as `PREVIEW` |
| Side | Common, client or server. Keep client-only types apart so that a server never loads them |
| Thread | Main game thread only, safe in parallel, or asynchronous. State it |
| Call time | The lifecycle stages where a call is allowed. A call at the wrong stage, such as late registration, gives an error that names the cause |
| Failure conditions | Invalid ID, duplicate registration and so on, each with a stable error code and a message |
| Performance | Whether it runs on a hot path, what it allocates, the cost of virtual calls |
| Compatibility | Whether every supported Minecraft version can implement it (give the range for `VERSION_BOUND`), what happens beside Forge and NeoForge, and whether a mod must request a capability (`KNOWN_CAPABILITIES` in `ModMetadataReader`) |

## Design rules

- **Same concept, same verb.** Do not call registration `register` in one place and `add`, `create` or `install` in another. Follow the verbs of the existing API.
- Do not force a builder on every API. Pick the form that fits the operation. Identifiers are value objects with a namespace and a local ID.
- Show no Minecraft types in `dev.plexusmodloader.api.*`. Implement the API in `plexus-game-v<id>`, with the same behaviour **in the modules of all supported versions**. If a version or a host loader cannot do something, do not ignore the call silently. Give the caller a clear result or error, and list the gap in `docs/COMPATIBILITY.md`.
- Check Minecraft members in the real jar with `javap` before you use them, as in `plexus-bytecode-and-internals`.
- A system that can be replaced needs a contract: system ID, what it owns, default implementation, lifecycle, systems it depends on, points that can or cannot be replaced or extended, threads, ownership of data, errors and recovery, version policy, and a test double (ADR-0006, ADR-0056). Replacing and extending are different things. If mods conflict, report it instead of guessing.
- A storage format or network protocol has a version and a plan for migration.
- Changing or removing public API affects people who build on the SDK. Write every rename and removal in the changelog, even for `PREVIEW`. A `STABLE` API goes through a period of deprecation first.

## Done when

See the principles in `AGENTS.md`.

- [ ] Public types have `@ApiStability` and Javadoc (purpose, when to call, thread, failure conditions, supported versions)
- [ ] Unit and contract tests cover normal use and errors. Behaviour inside the game has game tests, on every supported version: add them to `examples/native-showcase-mod` and run `:plexus-bootstrap:nativeApiGameTests`
- [ ] A short example compiles (`examples/`), or the text says that the example only shows the idea
- [ ] The module's `README.md` and the changelog are up to date
- [ ] If the SDK is affected, `publishSdk` passes. `examples/crystal-garden` is a separate project that builds against Maven Local; `docs/DEVELOPMENT.md` says how to test it with your changes
