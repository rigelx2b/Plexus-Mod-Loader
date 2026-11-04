[English](README.md) | [한국어](README.ko.md)

# plexus-game-v1_20_1

## What this module does
Implements the Plexus Mod Loader Native API for Minecraft 1.20.1 using remapped game classes. Loaded by the transforming game class loader (ADR-0010, ADR-0019, ADR-0035).

## What it owns
`dev.plexusmodloader.game.layer.v1_20_1.GameLayer1_20_1`, the static hook methods in `GameHooks`, `InteractionHooks`, `LifecycleHooks`, and client hooks in `client.ClientHooks`, `client.CreativeTabPaging`, `client.TitleScreenModCounts`, `client.ItemTooltips`, `client.PlexusParticle`, `client.PlexusBlockEntityRenderer`, `client.PlexusScreen`, `client.PlexusContainerScreen`, and `client.PlexusHumanoidRenderer`.
Also owns content, entity, command, worldgen, gametest, and networking layer adapters for 1.20.1.

## What it does not do
Does not expose Minecraft types in public Plexus Mod Loader APIs (`dev.plexusmodloader.api.*`). Does not support other Minecraft versions.

## Dependencies
`plexus-version-adapter-api`, `slf4j.api`, and the remapped Minecraft 1.20.1 client jar (`compileOnly`, provided by `plexus.minecraft-compile`).

## Key entry points
`GameLayer1_20_1`

## Build and test
```powershell
.\gradlew.bat :plexus-game-v1_20_1:test
```
Runs `BuiltInRulesTest`, verifying that all 72 transformation rules (47 server/common and 25 client) defined in `Minecraft1_20_1Adapter` apply cleanly to the remapped 1.20.1 classes and find their corresponding public static hooks.

## Limits and Version Characteristics

- **Supported Version (ADR-0035):** Fully implements common/server and client Native API contracts for 1.20.1.
- **No Configuration Phase:** Minecraft 1.20.1 lacks the Configuration network phase (`ServerConfigurationPacketListenerImpl` / `CommonListenerCookie`). Configuration exchanges run as login queries (`ConfigurationExchanges`): the login waits for each answer or timeout. The game ends a login after 600 ticks, so a mod's timeouts together must stay under that.
- **No Modern Shader Pipeline:** Minecraft 1.20.1 does not feature the modern RenderPearl pipeline or `GlRenderPass`/`SubmitNodeCollector`. Shader uniforms and custom pipeline bindings are safely bypassed.
- **GameTest Runner Entry Point:** 1.20.1 lacks `net.minecraft.gametest.Main`; headless GameTest runs start at `dev.plexusmodloader.game.layer.v1_20_1.gametest.GameTestMain`.
