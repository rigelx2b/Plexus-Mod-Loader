# ADR-0034: No NeoForge on early Minecraft versions

- Status: Superseded in part by [ADR-0038](0038-forge-neoforge-on-obfuscated-versions.md) and [ADR-0043](0043-neoforge-fml4-on-modlauncher.md) (2.1.0)
- Related: [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0026](0026-neoforge-on-poly-mod-loader.md)

What still holds: NeoForge mods do not run on Minecraft 1.20.1. NeoForge runs on 1.20.4, 1.21.1 and 1.21.11.

## Context

Plexus Mod Loader runs NeoForge mods with NeoForge's own code (ADR-0026). That was designed for the FML versions of Minecraft 26.x. The earlier versions differ:

- **1.20.1**: NeoForge has no release for it.
- **1.20.4 and 1.21.1**: NeoForge releases exist (20.4.x and 21.1.x), but they start on ModLauncher with an older FML. They need a host of their own.

## Decision

1. Do not run NeoForge on 1.20.1, 1.20.4 and 1.21.1.
2. When NeoForge mods are installed on a version without a NeoForge release, report `PLEXUS-COMPAT-216`, leave those mods out, and start the game with the mods of the other loaders.

## Consequences

- Point 1 now applies to 1.20.1 only. ADR-0043 adds the host for 1.20.4 and 1.21.1.
- Point 2 is unchanged. A player on 1.20.1 is told before the game starts why a NeoForge mod is left out.
