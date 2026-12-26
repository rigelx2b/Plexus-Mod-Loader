# ADR-0036: Drop the former "poly" names in 2.0.0

- Status: Accepted (2026-11-04)
- Related: [ADR-0006](0006-system-replacement.md), [ADR-0008](0008-mod-sdk-distribution.md), [ADR-0012](0012-rename-to-polyloader.md), [ADR-0023](0023-rename-to-poly-mod-loader.md)

## Context

The project was called Poly Mod Loader before it became Plexus Mod Loader in 1.5.0. From 1.5.0 to 1.10.x the loader still accepted the old names, so that existing mods, builds and installations kept working.

Each old name was a second path to look up, test and explain, and old packages needed a bytecode rewrite at class load. 2.0.0 is a major version, and mods have to declare a new `plexus` version range for it anyway, so it is the right place to end this.

## Decision

From 2.0.0 on:

1. `poly.mod.json` is not read. A jar that has only that file fails discovery with `PLEXUS-DISCOVERY-002`.
2. References to `dev.polymodloader.*` are not rewritten to `dev.plexusmodloader.*` at run time.
3. The dependency ID `poly` is not an alias of `plexus`.
4. `poly.*` system properties and `poly<Name>` Gradle properties are ignored. Use `plexus.*` and `plexus<Name>`.
5. The Gradle plugin ID is `dev.plexusmodloader.mod` only.
6. The built-in system for the game brand is `plexus:game_brand` only.
7. `config/poly/backups.properties` and the old backup folders are not read. The files stay on disk.
8. The structure piece of code worldgen is registered as `plexus:code_structure_piece`.
9. The installer does not handle `polymodloader-<version>` launcher profiles.
10. Tools that read released history keep the old names. The `@since` tool in `tools/api-reference`, for example, has to find modules that old tags call `poly-*`. This is reading of fixed data, not support for old mods.

## Consequences

- There is one namespace, `plexus`, for metadata, packages, properties and IDs.
- A mod built with `poly.mod.json` or against `dev.polymodloader.*` does not load. It has to move to `plexus.mod.json`, the `plexus` dependency and the `dev.plexusmodloader.mod` plugin, and be rebuilt.
