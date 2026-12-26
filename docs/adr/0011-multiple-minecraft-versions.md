# ADR-0011: Several Minecraft versions from one list and two modules per version

- Status: accepted, 2026-10-21

## Context

The runtime already picked a version adapter from the `version.json` of the game jar, but the build and the mod metadata were tied to one version. Sharing one game layer between versions would need branches wherever Minecraft changed.

## Decision

See the numbered list. Code refers to its points by number.

## Numbered decisions

1. `gradle/minecraft-versions.properties` is the only list of supported versions. It also holds the default version, the Java version of each one, and hotfixes.
2. Each version has two modules: `plexus-version-adapter-v<id>` (launch targets and transformation rules) and `plexus-game-v<id>` (the Native API on that version's classes). In `<id>`, `.` and `-` become `_`.
3. A run or a check uses one version: the default, or the one given with `-PplexusMinecraft=<version>`.
4. One adapter may cover several version IDs through `GameVersionAdapter.gameVersions()`. This is only for hotfixes that change neither the transformation targets nor the game members the game layer uses. Otherwise the version gets its own adapter. 26.1.1 and 26.1.2 run on the 26.1 modules this way.
5. The `"minecraft"` list of a mod accepts exact IDs (`26.2`), wildcards (`26.*`) and ranges (`>=26.2 <27`). Wildcards and ranges match numeric releases only. A malformed entry is `PLEXUS-METADATA-009`.
6. The mod plugin carries the version list. A mod project picks its version with `plexusMinecraft` in `gradle.properties`.
7. A new version starts as a copy of the closest one, made by `newMinecraftVersion`. Transformation targets are then checked again in the new jar.

## Consequences

- One Plexus Mod Loader build runs every supported version, and a mod that uses only the Native API can cover several versions without a rebuild.
- Game layer code is duplicated, so fixes must be applied to each version.
- Obfuscated versions before 26.1 were added later. See [ADR-0019](0019-obfuscated-minecraft-versions.md) and [ADR-0035](0035-promote-early-minecraft-versions-to-supported.md).
