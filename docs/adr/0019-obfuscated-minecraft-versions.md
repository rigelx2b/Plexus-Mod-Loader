# ADR-0019: Supporting obfuscated Minecraft versions (before 26.1)

- Status: proposed (2026-10-21) and implemented (1.21.11 became a supported version with [ADR-0033](0033-promote-minecraft-1-21-11-to-supported.md), 1.20.1, 1.20.4 and 1.21.1 with [ADR-0035](0035-promote-early-minecraft-versions-to-supported.md))
- Related: [ADR-0003](0003-game-class-loader.md), [ADR-0004](0004-transformation-engine.md), [ADR-0010](0010-native-api-game-layer.md), [ADR-0011](0011-multiple-minecraft-versions.md), [ADR-0017](0017-launcher-profile-installation.md)

## Context

Plexus Mod Loader compiles and runs against the game's real class names. The game layer, the transformation rules, the link check and the diagnostics all depend on them. Minecraft 26.1 and later ship without obfuscation. In earlier versions most game classes have short names in the default package (`a`, `fvz`, `dzq`), and Mojang publishes official mappings for them from 1.14.4 on.

Two other ways were considered. Keeping the obfuscated runtime and remapping Plexus Mod Loader to obfuscated names at build time would move the remap into every name string, where a miss shows up only at run time. Versions without official mappings would need a community mapping set.

## Decision

Plexus Mod Loader runs an obfuscated version on a copy of the game jar that is remapped to Mojang's names on the player's computer. There is one namespace everywhere, and only the remap step and its cache know about obfuscation.

The supported versions that work this way are 1.20.1, 1.20.4, 1.21.1 and 1.21.11. `gradle/minecraft-versions.properties` holds the list.

## Numbered decisions

Code refers to these as "ADR-0019 point N".

1. Obfuscated versions run on a game jar remapped with Mojang's official mappings. The approach covers 1.14.4 through 1.21.11; only the versions listed above are supported.
2. Versions without official mappings (1.14.3 and earlier, such as 1.8.9 and 1.12.2) are out of scope.
3. The mappings and the remapped jar stay on the user's machine. The mappings come from the URL in Mojang's version JSON and are checked against its SHA-1. Neither the mappings nor a remapped jar is committed, published or bundled with the installer.
4. The remapper uses ASM: a `ClassRemapper` that knows the class hierarchy of the game jar and its libraries. Its output is deterministic and cached by the jar's SHA-1, the mappings' SHA-1 and the remapper revision. Signature files are removed; `version.json`, resources and `Main-Class` are kept.
5. Every supported version runs on Java 25, because the bootstrap and the runtime need it. `java.<version>` in `gradle/minecraft-versions.properties` is the Java that Plexus Mod Loader runs the version on, not the Java the vanilla version asks for. The launcher profile asks the launcher for Java 25.
6. Where Minecraft ships a library that is too old, or does not ship it, Plexus Mod Loader has to provide it for that version.
7. Versions are taken in tiers. Each tier starts only after the previous one has passed its checks.
8. Support is claimed per version, only after the version passes its own checks. A version that has modules but is not supported is listed under `experimental`: the build can compile, test and run it, but the installer does not offer it and the SDK does not publish its modules. A Native API feature that a version cannot provide fails clearly (`CapabilityResult.unsupported`).

## A remap self-check

The build checks a remapped jar before it relies on it (`RemappedJarCheck`, `RemappedJarLoadCheck`):

- no class is left in the default package unless the mappings map it to itself
- no class declares two members with the same name and descriptor
- every field and method reference to a game class resolves in that class's hierarchy
- every class loads and links in a separate JVM without being initialized, so the bytecode verifier sees each class once

The installer checks its own result for leftover obfuscated class names, duplicate members and a missing `version.json`.

## Stack map frames

The obfuscator keeps only live locals in a stack map frame, so a hook inserted before a method's last `return` could not load `this`. The remapper computes the frames again, with superclasses from the jar, the version's libraries and the JDK.

## Consequences

- An installation of one of these versions takes longer, because it downloads the mappings and remaps the jar. See [the installer README](../../plexus-installer/README.md) for the files it writes.
- Game code that looks up its own classes by obfuscated name could behave differently after the remap.
- Fabric and Quilt mods for these versions use FabricMC's intermediary names. [ADR-0037](0037-translate-intermediary-mods-on-the-players-machine.md) translates them on the player's machine.
- Forge and NeoForge mods on these versions are covered by [ADR-0038](0038-forge-neoforge-on-obfuscated-versions.md) and [ADR-0043](0043-neoforge-fml4-on-modlauncher.md).
