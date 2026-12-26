# ADR-0031: Ship host modules for Fabric API next to NeoForge and Forge

- Status: accepted (2026-10-29); extended to MinecraftForge (2026-11-01)
- Related: [ADR-0026](0026-neoforge-on-poly-mod-loader.md), [ADR-0030](0030-refuse-fabric-mixins-that-do-not-fit-a-host-patch.md)

## Context

Some Fabric API modules cannot run as written on a game patched by NeoForge or Forge, and [ADR-0030](0030-refuse-fabric-mixins-that-do-not-fit-a-host-patch.md) keeps them out together with every mod that needs them. Moving injections does not always help. NeoForge, for example, builds item tooltips in its own `ItemTooltipHandler`, outside the class that Fabric API's mixin targets.

## Decision

- For such a module Plexus ships its own implementation, a "host module". It has the same public API and mod ID as the Fabric API module it replaces and works on the host's events and hooks. It uses mixins only where the host has no hook, and those must pass the check of ADR-0030.
- A host module replaces the original only next to its host, and normally only when the original is refused with `PLEXUS-COMPAT-224`. Without a host, the original Fabric API runs.
- A module marked `always` replaces the original even if that one loads. The mark is for modules that load but behave differently from Fabric Loader, normally shown by different output of a test mod. `fabric-renderer-indigo` was marked from a code comparison instead.
- Each host release has its own Gradle module, compiled against the host's patched game: `plexus-fabric-api-neoforge-v26_2`, `plexus-fabric-api-neoforge-v26_3`, `plexus-fabric-api-forge-v26_2` and `plexus-fabric-api-forge-v26_3`. Their READMEs list the Fabric API modules they contain. `plexus-bridge-fabric` merges their indexes, and the build fails if two entries clash.
- Code may be adapted from [Forgified Fabric API](https://github.com/Sinytra/ForgifiedFabricAPI) and [Fabric API](https://github.com/FabricMC/fabric), both under Apache License 2.0. Each adapted file names its source and changes, the jars contain the license, and `THIRD_PARTY_NOTICES.md` lists the code. Plexus does not download or require Forgified Fabric API.
- A host module is checked by running the same test mod under Fabric alone and next to the host. Both runs must print the same lines.

## Alternatives not taken

- Requiring players to install Forgified Fabric API: it supports NeoForge only and has its own release schedule.
- Copying all of its modules: most Fabric API modules already work unchanged next to NeoForge.

## Consequences

- Host modules must be reviewed for each new NeoForge, Forge or Fabric API release.
- A mod that requires a newer module version than the shipped one is refused by the normal version check.
- The 26.3 NeoForge modules were started from the 26.2 ones merged with Fabric API's own changes, because Forgified Fabric API had no 26.3 branch at that time.
- The Forge modules are based on Fabric API's own source, because Forgified Fabric API does not support Forge.
