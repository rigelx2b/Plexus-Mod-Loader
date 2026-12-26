# ADR-0033: Promote Minecraft 1.21.11 to a supported version

- Status: Accepted (2026-11-02)
- Related: [ADR-0011](0011-multiple-minecraft-versions.md), [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0035](0035-promote-early-minecraft-versions-to-supported.md), [ADR-0038](0038-forge-neoforge-on-obfuscated-versions.md)

## Context

Minecraft 1.21.11 was the first version added under ADR-0019: its game jar is obfuscated, so it runs on a jar remapped to Mojang names with Mojang's own mappings. It started as an `experimental` version with its own modules, `plexus-version-adapter-v1_21_11` and `plexus-game-v1_21_11`, built and run on Java 25.

As an experimental version it was built and tested, but the installer and the SDK left it out.

## Decision

1. List `1.21.11` under `supported` in `gradle/minecraft-versions.properties`.
2. Offer 1.21.11 in the installer, for launcher profiles and for dedicated servers.
3. Publish its version adapter and game layer with the SDK.
4. Keep Java 25 for it (`java.1.21.11=25`), as for every other version.

## Consequences

- A fix to shared game layer code or to a transformation rule has to be made for 1.21.11 too.
- The installer cannot ship a remapped jar, so point 2 depends on remapping on the player's machine. [ADR-0035](0035-promote-early-minecraft-versions-to-supported.md) adds that and promotes the other versions before 26.1.
- When this was decided, Forge and NeoForge mods were left out on 1.21.11. [ADR-0038](0038-forge-neoforge-on-obfuscated-versions.md) changed that: both run there since 2.1.0.
