---
name: plexus-bytecode-and-internals
description: Use in Plexus Mod Loader when reaching into Minecraft's internal classes, fields or methods (including checking names and descriptors with javap), or when designing, writing or reviewing bytecode changes (TransformRuleDefinition, ASM, built-in transform rules, call-site changes, access widening, removing final, applying Mixin, access wideners, class tweakers or access transformers). Also for transform conflicts, VerifyError, NoSuchMethodError, IllegalAccessError, recursive class loading, descriptor mismatches and transform cache problems, and for work on the game class loader or on transforms that broke in a new Minecraft version.
---

# Plexus Mod Loader bytecode transforms and internal access

**Shared rules:** `plexus-architecture-and-code-style`.

## Overview

A bytecode transform is the last resort. It must give the same result every time, be traceable, and fail visibly. Never continue silently with the original class.

Decision records, in `docs/adr/`: game class loader ADR-0003, transformation engine ADR-0004, cache and transforms declared by mods ADR-0007, order, call redirects and access widening ADR-0013, Fabric class tweakers ADR-0018, obfuscated versions ADR-0019, Mixin and the bridge stage ADR-0020, Forge's binary patches ADR-0021, Fabric mixins on a patched game ADR-0030.

## Where the code is

- Rule declarations: `TransformRuleDefinition` in `plexus-transform-api`, with the error codes in `TransformProblemCode` (`PLEXUS-TRANSFORM-*`). Package `dev.plexusmodloader.internal.transform`.
- Execution: `plexus-transform-engine` (ASM). Mods do not depend on ASM directly.
- Built-in rules per version: the adapter in each `plexus-version-adapter-v<id>` (for example `Minecraft26_3Adapter`). `BuiltInRulesTest` in the matching `plexus-game-v<id>` checks that they apply to the real game jar. When you change a rule, change it for every supported version.
- Transforms of other loaders run as a stage after Plexus Mod Loader's own early transforms:
  - Fabric and Quilt (Mixin, class tweakers): `plexus-bridge-fabric`, through `ModLoaderBridge.classTransformer`.
  - Forge and NeoForge (access transformers, coremods): `plexus-bridge-forge`, through `GameHost.classTransformer`. Rules written for the host's patched code come from `GameHost.transformRules`.
- Example and fixture: `examples/transform-demo-mod`, and `test-mods/transform-conflict` (both sides are rejected with `PLEXUS-TRANSFORM-004`).

## Try less fragile means first

1. A public Plexus Mod Loader API, an event, or a system replacement contract (`SystemProvider`)
2. A facade in the game layer (`plexus-game-v<id>`), or delegation through an interface
3. A `MethodHandle`, a `VarHandle` or an explicit accessor (direct reflection is `INTERNAL` or `UNSAFE`)
4. A bytecode transform, only for the part that needs it

Say in the description of the change why you chose the one you did.

## Check the target, do not guess

Check the owner, name, descriptor and access flags of the target **in the real jar**.

```powershell
$env:JAVA_HOME = "<JDK 25 folder>"
& "$env:JAVA_HOME\bin\javap.exe" -p -c -classpath <game jar> net.minecraft.server.MinecraftServer
```

On Linux and macOS, run `"$JAVA_HOME/bin/javap"` with the same arguments.

`prepareMinecraftServer` and `prepareMinecraftClient` put the game jars into the Gradle cache (`~/.gradle/caches/plexus-minecraft`). For versions before 26.1, read the jar remapped to Mojang's names; `remapMinecraft` makes one (`docs/DEVELOPMENT.md`). Versions differ from each other, so check every version listed in `gradle/minecraft-versions.properties`. Never commit a Minecraft jar, a remapped jar or any part of one.

## What a rule declares

The fields of `TransformRuleDefinition`:

| Field | Meaning |
|---|---|
| `ruleId` | Unique ID in the form `namespace:path` |
| `ownerModId` | The mod that provides the rule, or `plexus` |
| `gameVersion` | The one exact Minecraft version the target was checked against, not a range |
| `sides` | Client, dedicated server or both |
| `target` | `MethodTarget`: owner, method name and full **descriptor** |
| `action` | A `MethodTransformAction`. The set is closed, and each action brings its own bytecode precondition |
| `failurePolicy` | `ABORT_STARTUP` or `DISABLE_RULE` |
| `after` | IDs of rules on the same method that must come first |

- There are no numeric priorities. Rules on one method are accepted together only if `after` gives exactly one order and their actions can be combined. Otherwise all of them are rejected (`PLEXUS-TRANSFORM-004`).
- A new kind of change needs a new action in the engine, with its precondition and tests.
- Access changes are declared as `AccessWidening`, not as method rules.
- If the descriptor differs or a new overload makes the target unclear, **fail; do not pick a similar target**.

## Rules for execution

- Collect all rules and fix the plan **before** game classes load (`ClassTransformPlanner`, then `ClassTransformExecutor`). Do not assume that the structure of a class can change after it is defined.
- Do not load the target class, or other classes that are being transformed, while a transform runs. This includes `COMPUTE_FRAMES`, which loads classes to find common supertypes. The engine never recomputes frames.
- Leave the input byte array unchanged and return a new result.
- Diagnostics: `.plexus/transformation-report.json` lists the transformed classes with their rules and their hashes before and after. `-Dplexus.transformDumpDir=<folder>` writes the class files before and after.
- The cache key covers everything the engine's result depends on: the engine fingerprint (loader version, engine revision, ASM), the class name and original bytes, and the full rules and access widenings of that class (`TransformCacheKey`, ADR-0007). If you add another input that can change the result, add it to the key, and sort sets before hashing.

## When something fails

| Situation | What happens |
|---|---|
| A transform of a core game system fails, or a world could be damaged | Stop the start with a diagnostic (`ABORT_STARTUP`) |
| A transform for an optional feature fails | Leave out that rule and log the reason (`DISABLE_RULE`) |
| A precondition does not hold | Do not transform, and report a specific error |
| A Fabric or Quilt mixin does not fit the game that Forge or NeoForge patched | Leave out the whole mod with `PLEXUS-COMPAT-224` (ADR-0030) |

Never record a failure as a success.

## Boundaries

- Code that depends on a Minecraft version stays in `dev.plexusmodloader.game.version.*` and `dev.plexusmodloader.game.layer.*`.
- A Minecraft update is not compatible by itself. For a new version, check the built-in rules and every member the game layer uses again. ADR-0011 point 4 says when a hotfix can share the modules of another version.
- Do not copy Minecraft's code. Before you use code from another loader, check that its license allows it and add its notice to `THIRD_PARTY_NOTICES.md`. ModLauncher is LGPL, so Plexus Mod Loader implements its service contracts from the public API without copying its code (ADR-0021).

## Done when

- [ ] Unit tests cover a normal transform, a missing target, a changed descriptor, a failed precondition and an order conflict
- [ ] The result passes the bytecode verifier, and you have looked at the difference before and after
- [ ] Integration tests ran for each supported version (`worldCreateSaveTest`, `serverBootSmokeTest`, and the client if needed). Report the ones you could not run as not run
