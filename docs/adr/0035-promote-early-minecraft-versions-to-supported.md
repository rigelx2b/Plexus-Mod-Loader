# ADR-0035: Promote the Minecraft versions before 26.1 to supported

- Status: Accepted (2026-11-04), point 4 superseded by [ADR-0038](0038-forge-neoforge-on-obfuscated-versions.md) and [ADR-0043](0043-neoforge-fml4-on-modlauncher.md)
- Related: [ADR-0011](0011-multiple-minecraft-versions.md), [ADR-0017](0017-launcher-profile-installation.md), [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0033](0033-promote-minecraft-1-21-11-to-supported.md), [ADR-0034](0034-no-neoforge-on-early-versions.md)

## Context

Minecraft before 26.1 is obfuscated. Plexus Mod Loader runs it on a game jar remapped to Mojang names (ADR-0019). At first only the development build could make that jar, so an installed 1.21.11 had no remapped game, and 1.20.1, 1.20.4 and 1.21.1 stayed experimental.

The remapped jar and the mappings must not be redistributed, so the jar has to be made where the game runs.

## Decision

1. Support 1.20.1, 1.20.4, 1.21.1 and 1.21.11. With 26.1, 26.1.1, 26.1.2, 26.2 and 26.3 that makes nine versions. 26.1.1 and 26.1.2 are hotfixes that run on the 26.1 modules.
2. Remap on the player's machine when it is needed: download Mojang's official mappings and remap the game jar locally. Neither the mappings nor the remapped jar is redistributed.
3. Offer all nine versions in the installer, for launcher profiles and dedicated servers.
4. Leave Forge and NeoForge mods out on the versions before 26.1 (`PLEXUS-COMPAT-206` and `PLEXUS-COMPAT-216`).

## Consequences

- The installer and the launch code have to handle the mappings download and the local remapping.
- Point 4 no longer holds since 2.1.0. Forge runs on all four versions and NeoForge on 1.20.4, 1.21.1 and 1.21.11. NeoForge mods stay out on 1.20.1, which has no NeoForge release.
- Fabric mods on these versions are written against intermediary names. [ADR-0037](0037-translate-intermediary-mods-on-the-players-machine.md) covers their translation.
