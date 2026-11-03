[English](README.md) | [한국어](README.ko.md)

# plexus-game-v1_21_1

## What this module does
Implements the Plexus Mod Loader Native API for Minecraft 1.21.1 using remapped game classes. Loaded by the transforming game class loader (ADR-0010).

## What it owns
`dev.plexusmodloader.game.layer.v1_21_1.GameLayer1_21_1`, the static hook methods in `GameHooks`, `InteractionHooks`, `LifecycleHooks`, and client-only hooks in `client.ClientHooks`, `client.CreativeTabPaging`, and `client.TitleScreenModCounts`.

## What it does not do
Does not expose Minecraft types in public Plexus Mod Loader APIs (`dev.plexusmodloader.api.*`). Does not support other Minecraft versions.

## Dependencies
`plexus-version-adapter-api`, `slf4j.api`, and the remapped Minecraft 1.21.1 client jar (`compileOnly`, provided by `plexus.minecraft-compile`).

## Key entry points
`GameLayer1_21_1`

## Build and test
```powershell
.\gradlew.bat :plexus-game-v1_21_1:test
```
Runs `BuiltInRulesTest`, verifying that all transformation rules defined in `Minecraft1_21_1Adapter` apply cleanly to the remapped 1.21.1 classes and find their corresponding public static hooks.

## Limits

- **This layer is a boot skeleton, not an implementation (experimental version, ADR-0019).** It declares the hook entry points that `Minecraft1_21_1Adapter` calls, so the transformation rules apply and `BuiltInRulesTest` passes, but the hook bodies are empty or pass-through (`return null`, the original value). In the game only these parts work: `ServerEvents.STARTED`, `TICK` and `STOPPING` (published by the adapter's `Minecraft1_21_1Hooks`) and the title screen mod counts (`client.TitleScreenModCounts`).
- Declarations made through `ModContext` (content, commands, network, game tests, client, tags, attributes, world generation, ...) are validated by the runtime and counted in the startup log, but this layer creates nothing in the game. It has no `ContentInstaller`, `Views`, `WorldServices`, `EntityInstaller`, `Networking`, `GameTests` or `InputCodes`; they would be new classes, not copies, because the views need version-specific code.
- These events never fire here: `WorldEvents`, `PlayerEvents`, `BlockEvents`, `EntityEvents`, `InteractionEvents`, `ClientEvents`, and `ServerEvents.STARTING`, `TICK_END`, `STOPPED`. The `level_tick`, `level_tick_end`, `server_tick_end` and `entity_attributes` rules are applied but call empty hooks; the client input rules are not added.
- A GameTest server cannot be launched: Minecraft 1.21.1 has no `net.minecraft.gametest.Main`, and `net.minecraft.server.Main` rejects `--tests`. `worldCreateSaveTest` and `compatibilityMatrix` stop there with `-PplexusMinecraft=1.21.1` (checked 2026-11-04); `serverBootSmokeTest` passes.
