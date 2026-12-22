# plexus-forge-on-neoforge-v26_3

English | [한국어](README.ko.md)

Forge on NeoForge adapters for the parts of Minecraft 26.3 whose shape differs from 26.2 (ADR-0051 decision 156).

## What it does

- Passes on the overlay of a Forge mod's fluid (`FluidOverlayExtractionAdapter`), which 26.3 extracts before it draws.
- Packs its classes and those of `plexus-forge-on-neoforge-v26_1` and `plexus-forge-on-neoforge-v26_2` into one `forge-adapters.jar`.

## Owns

The adapters in `dev.plexusmodloader.compat.forge.adapter` that name 26.3 game classes.

## Does not do

- It does not repeat adapters that fit both versions. Those stay in `plexus-forge-on-neoforge-v26_2`, with the index of all adapters.
- It does not decide which adapter runs. `ForgeAdapterCheck` (`plexus-bridge-forge`) installs the ones that link.

## Depends on

`plexus-forge-on-neoforge-v26_2`. Compile only: NeoForge 26.3's patched game and API, Forge 26.3's universal jar and its loader libraries.

## Entry point

`ForgeAdapters.install` in the 26.2 module, through the index.

## Build and test

```
.\gradlew.bat :plexus-forge-on-neoforge-v26_3:jar
.\gradlew.bat :plexus-bridge-forge:test --tests "*ForgeAdapterCheckTest*"
```

## Flow

The index lists two adapters for the same Forge class. On 26.3 only this module's links, on 26.2 only the other's.

## Limits

No fluid overlay has been checked in a 26.3 game window.
