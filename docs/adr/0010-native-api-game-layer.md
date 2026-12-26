# ADR-0010: The Native API is implemented by a game layer compiled against Minecraft

- Status: accepted, 2026-10-19

## Context

Reaching the game only through strings and `MethodHandle`s does not scale to blocks, resource packs, commands or networking, and it gives up type checking. Exposing Minecraft types to mods would tie every mod to one game version.

## Decision

- Mods compile against `plexus-game-api`, which has no Minecraft types.
- Each version has a game layer, `plexus-game-v<id>`, compiled against that version's client jar. The jar is `compileOnly`, so it is never packaged or published.
- The game class loader defines the game layer. `dev.plexusmodloader.game.layer.` is the only loader package it does not take from the parent.
- Mods only declare content in their entrypoints. The runtime checks the declarations at once, and the game layer creates the game objects when the game is ready. Registration closes just before `BuiltInRegistries.freeze()`.
- The game calls the layer through declared transformation rules, using the actions `InvokeHookAtHead` and `InvokeHookBeforeReturn` ([ADR-0004](0004-transformation-engine.md)).

## Constraints confirmed in experiments

- Game test instances are data pack registry entries. In a pack without known-pack information they make a world "experimental", and the client stops at a confirmation screen. Mod packs and the generated game test pack therefore carry `KnownPack` information.
- Minecraft 26.2 treats every non-vanilla dimension as experimental. The layer marks a dimension as stable only if a loaded mod has the same namespace.
- A block that overrides `Block.playerWillDestroy` without calling `super` does not fire the block break event.
- Key bindings and biome features are added by replacing final fields through reflection (`Options.keyMappings`, `BiomeGenerationSettings.features`).

## Consequences

- A fix in one game layer has to be carried to the other supported versions ([ADR-0011](0011-multiple-minecraft-versions.md)).
