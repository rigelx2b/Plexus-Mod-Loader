# ADR-0038: Run Forge and NeoForge mods on the obfuscated Minecraft versions

- Status: Accepted (2026-11-05), extended by [ADR-0043](0043-neoforge-fml4-on-modlauncher.md)
- Supersedes: point 4 of [ADR-0035](0035-promote-early-minecraft-versions-to-supported.md), and with ADR-0043 most of [ADR-0034](0034-no-neoforge-on-early-versions.md)
- Related: [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0021](0021-forge-on-polyloader.md), [ADR-0026](0026-neoforge-on-poly-mod-loader.md)

## Context

Plexus Mod Loader 2.0.0 left Forge and NeoForge mods out on 1.20.1, 1.20.4, 1.21.1 and 1.21.11. The loaders' own files show that their runtimes on these versions differ in names and in how they start:

| Minecraft | Forge | Member names at run time | NeoForge | How NeoForge starts |
|---|---|---|---|---|
| 1.20.1 | 47.4.28 | SRG (`m_..._`, `f_..._`) | none | |
| 1.20.4 | 49.2.13 | SRG | 20.4.253 | FML 2 on ModLauncher |
| 1.21.1 | 52.1.21 | Mojang | 21.1.265 | FML 4 on ModLauncher |
| 1.21.11 | 61.2.5 | Mojang | 21.11.48 | FML 10, without ModLauncher |

Two facts shape the design:

- **Names.** The Native API, the transformation rules and the Fabric bridge work on Mojang names (ADR-0019). Forge on 1.20.x uses Mojang's class names with SRG field and method names.
- **Patches.** The binary patches of both loaders check the Adler32 of each class in the jar that the loader's own tools renamed. Plexus Mod Loader's remapped jar has other bytes, so the patches do not apply to it.

## Decision

1. **NeoForge 21.11 on 1.21.11** runs through the host of ADR-0026. FML 10 has the same shape as the FML 11 that host was written for.
2. **The loader's own installer tools make the renamed jar.** They run in a separate JVM on the player's machine, from the jars listed in the loader's `install_profile.json`. Those are downloaded and checked against the SHA-1 given there, and are not redistributed. NeoForge 21.11 uses `PROCESS_MINECRAFT_JAR`, which also applies its patches. Forge uses its renaming steps, then `ForgePatchSet` (ADR-0021) applies the patches. The input is the obfuscated jar and the Mojang mappings that the remapped game jar was made from (`ObfuscatedGameFiles`).
3. **FML 10 is told that it runs in production.** It takes the game for a development setup when its parent class loader can find `net/minecraft/DetectedVersion.class`, and then ticks game tests itself and looks for development mod folders. For FML older than 11, `ProductionCheckClassLoader` hides that one resource.
4. **Forge 61.2.5 on 1.21.11 and 52.1.21 on 1.21.1** use the host of ADR-0021. Forge 52 needs three adaptations:
   - its installer lists no `roimfs` jar, so that file system is optional (`ForgeFileSystems`)
   - a patch with an empty delta removes the class (`ForgePatchSet`)
   - its game test launch type does not understand Mojang's game test arguments, so `GameTestLaunchHandler` prepares Forge and starts the game layer's `GameTestMain`

   Forge shares the libraries on Plexus Mod Loader's class path. ANTLR is an exception: code generated with one release does not run on another, so Forge gets its own copy as a module when the bytes differ (`ForgeBootModules`).
5. **Forge 1.20.4 and 1.20.1 run on Mojang member names.** Every SRG name in Forge's and the mods' files is renamed once, on files, before FML sees them. The game layer, the transformation rules and the Fabric bridge need no change for it.
   - *Table* (`SrgMojangNames`): an SRG ID names the method or field of one class hierarchy, so the name alone is enough. The table is joined from two files that Forge's installer tools write while they rename the game, and is kept in the cache.
   - *What is renamed* (`SrgTranslator`): declarations and references in class files, method handles, `invokedynamic` names, record components, string constants that are exactly one SRG name (such as arguments of `ObfuscationReflectionHelper`), annotation strings that contain one, access transformers, Mixin reference maps, and coremod scripts. Nested jars in `META-INF/jarjar/` are included. Jar signatures are dropped because the bytes change.
   - *When*: the patched game jar and Forge's own libraries when the installation is prepared, and each Forge mod jar before it is handed to FML. Results are cached by size and modification time. A jar without SRG names is used as it is.
   - *Forge 47* (1.20.1) also has an older launcher API: cpw's `securejarhandler`, ModLauncher 10.0.9 and launch handlers without launch types. A small set of launch handlers compiled against FML 47 (`src/forgeHost47`) covers it.
6. **Mixed runs.** Fabric mods run next to Forge or NeoForge on these versions with one shared Mixin (ADR-0021, ADR-0026). There are no Fabric API host modules ([ADR-0031](0031-host-modules-for-fabric-api-on-neoforge.md)) for them, because each would be a separate module for one game version. A Fabric mod that needs such a feature is reported as not loadable. Forge and NeoForge mods together are not supported before 26.1 (`PLEXUS-COMPAT-221`); [ADR-0051](0051-forge-on-neoforge.md) covers that for 26.1 and later.
7. **Codes.** `PLEXUS-COMPAT-206` and `PLEXUS-COMPAT-216` stay in use for Forge and NeoForge mods that cannot run: no release for the Minecraft version, missing files, or no Java agent.

## Consequences

- Forge runs on all four versions, and NeoForge on 1.21.11. ADR-0043 adds NeoForge on 1.20.4 and 1.21.1. NeoForge has no release for 1.20.1.
- The first launch with Forge or NeoForge mods on these versions runs the loader's tools and takes longer. Later launches use the cache.
- An SRG name that a mod builds at run time, for example by joining strings, is not renamed.
- The versions are pinned in `forge-releases.properties` and `neoforge-releases.properties` in `plexus-bridge-forge`.
