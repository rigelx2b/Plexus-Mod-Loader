# plexus-forge-on-neoforge-v26_1

English | [한국어](README.ko.md)

Forge on NeoForge adapters for the parts of Minecraft 26.1, 26.1.1 and 26.1.2 whose shape differs from 26.2 (ADR-0051 decision 160).

## What it does

- `FluidOverlayBufferAdapter`: the overlay of a Forge mod's fluid, drawn into a `MultiBufferSource`.
- `EntityInteractAtAdapter`: Forge's `EntityInteractSpecific` from NeoForge's event of the same name.
- `PictureInPictureBufferAdapter`: Forge's picture-in-picture renderers, which are made with a `BufferSource`.
- `BlockEventBreakAdapter`: Forge's block break event on 26.1 and 26.1.1, before NeoForge renamed its own.

## Owns

The adapters in `dev.plexusmodloader.compat.forge.adapter` that name game or loader classes only 26.1 to 26.1.2 have.

## Does not do

- It does not repeat adapters or helpers that fit all versions. Those stay in `plexus-forge-on-neoforge-v26_2`, with the index of all adapters.
- It does not decide which adapter runs. `ForgeAdapterCheck` (`plexus-bridge-forge`) installs the ones that link.

## Depends on

`plexus-forge-on-neoforge-v26_2`. Compile only: NeoForge 26.1's patched game and API, Forge 26.1's universal jar and Forge's loader libraries.

## Entry point

`ForgeAdapters.install` in the 26.2 module, through the index. `plexus-forge-on-neoforge-v26_3` packs all three modules into `forge-adapters.jar`.

## Build and test

```
.\gradlew.bat :plexus-forge-on-neoforge-v26_1:jar
.\gradlew.bat :plexus-bridge-forge:test --tests "dev.plexusmodloader.compat.forge.ForgeAdapterCheckTest"
```

## Flow

The index lists two or three adapters for the same Forge class. Exactly one links on each release, which `ForgeAdapterCheckTest` checks against the pinned loader jars.

## Limits

Compiled against 26.1 only. No overlay or picture-in-picture renderer has been checked in a 26.1 game window.
