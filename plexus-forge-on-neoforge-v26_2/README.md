# plexus-forge-on-neoforge-v26_2

English | [한국어](README.ko.md)

Adapters that make parts of MinecraftForge's API work while NeoForge hosts the game (Forge on NeoForge, ADR-0051 decision 81).

## What it does

- Listens to NeoForge's events and posts Forge's event of the same moment, then writes the answer of Forge listeners back.
- Converts the types the two APIs name differently (`BlockSnapshot`, `Result` and `TriState`, `ToolAction` and `ItemAbility`).
- Lists each adapter in `META-INF/plexusmodloader/forge-adapters.properties` with the side it runs on and the Forge classes it makes work.

## Owns

The package `dev.plexusmodloader.compat.forge.adapter` and the index.

## Does not do

- It does not decide which mods run. `ForgeAdapterCheck` (`plexus-bridge-forge`) checks whether an adapter links against the release, and `ForgeOnNeoForgeScope` (`plexus-runtime-impl`) checks what a mod names.
- It does not hold events whose members match by name. Those are entries of `ForgeEventPairs` in `plexus-bridge-forge`.

## Depends on

Compile only: NeoForge 26.2's patched game and API, Forge 26.2's universal jar and its loader libraries. No other Plexus Mod Loader module.

## Entry point

`ForgeAdapters.install`, called by the NeoForge host when the first Forge mod is constructed.

## Build and test

```
.\gradlew.bat :plexus-forge-on-neoforge-v26_2:jar
.\gradlew.bat :plexus-forge-on-neoforge-v26_2:test
.\gradlew.bat :plexus-bridge-forge:test --tests "*ForgeAdapterCheckTest*"
.\gradlew.bat :plexus-bootstrap:forgeOnNeoForgeHello "-PplexusMinecraft=26.2"
```

The first build installs NeoForge's client with its own installer (network) to compile against.

## Flow

1. The build packs the jar into `plexus-bridge-forge` as `META-INF/plexusmodloader/forge-adapters.jar`.
2. Before launch, `ForgeAdapterCheck` reads the adapters' constant pools against the game, NeoForge and Forge of this launch. Mods that need an adapter that does not link are left out (`PLEXUS-COMPAT-229`).
3. The host defines the jar among NeoForge's loader libraries and lets its module read the game layer.
4. The adapters that link are installed.

## Limits

- Compiled against 26.2 only. On another 26.x version an adapter runs when everything it names exists there.
- `MobSpawnEvent.FinalizeSpawn.getSpawnTag()` is always `null`, and a trial spawner is reported without a spawner.
- `FillBucketEvent` is posted just before `BucketItem.use`, not inside it, and only for items that use that method unchanged.
