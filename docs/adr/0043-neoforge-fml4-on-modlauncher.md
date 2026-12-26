# ADR-0043: Run NeoForge 21.1 and 20.4 on Plexus Mod Loader's ModLauncher implementation

- Status: Accepted (2026-11-06)
- Supersedes: [ADR-0034](0034-no-neoforge-on-early-versions.md) and point 4 of [ADR-0035](0035-promote-early-minecraft-versions-to-supported.md) for NeoForge on Minecraft 1.20.4 and 1.21.1
- Related: [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0021](0021-forge-on-polyloader.md), [ADR-0025](0025-foreign-mods-in-host-mod-list.md), [ADR-0026](0026-neoforge-on-poly-mod-loader.md), [ADR-0038](0038-forge-neoforge-on-obfuscated-versions.md)

## Context

ADR-0026 runs NeoForge with FML 10 and later, which do not use ModLauncher. Two older releases do:

| Minecraft | NeoForge | FML | ModLauncher |
|---|---|---|---|
| 1.21.1 | 21.1.265 | 4.0.45 | 11.0.5 |
| 1.20.4 | 20.4.253 | 2.0.17 | 10.0.9 |

Plexus Mod Loader already has its own ModLauncher implementation for MinecraftForge (ADR-0021). It defines every module layer in the game class loader.

The installers of these two releases rename the obfuscated jar with their own tools and then apply classic LZMA binary patches, the format Forge uses. NeoForge 21.11 and later use other formats.

## Decision

1. **Installation** (`NeoForgeInstallation`). NeoForge's own tools rename the obfuscated jar in a separate JVM, and `ForgePatchSet` applies the patches. FML looks for the game in the libraries folder, in the layout of NeoForge's installer. Plexus Mod Loader writes the patched game there in that layout, so FML's own production handlers work unchanged.
2. **A host of its own.** `NeoForgeFml4GameHost` does for NeoForge what `ForgeGameHost` does for MinecraftForge: it defines FML's BOOT layer (`ForgeBootModules`) and runs `PlexusModLauncher` in it. The classes that depend on FML 4 are in the source set `neoForgeFml4Host`: the locator that hands over the mods Plexus Mod Loader found, the launch handlers, and the naming service interface that ModLauncher 11 dropped. FML 10 and later keep `NeoForgeGameHost`.
3. **One implementation for ModLauncher 10 and 11.** `PlexusModLauncher` and `ForgeClassTransformer` are written against ModLauncher 10. What 11 removed is optional, and what it changed is read by name or reflection.
4. **Launch plugins are initialized at the end of FML's setup**, not when the game starts. This applies to every FML on ModLauncher, Forge included. Plexus Mod Loader starts its game layer between the setup and the launch, and that loads Minecraft classes. Mixin counts every class a plugin was offered as loaded, and refuses a configuration that targets one ("was loaded too early"). With the plugins initialized first, Mixin knows its configurations before the first Minecraft class loads.
5. **Logging and options.** For production launches FML 4 replaces the Log4j configuration with one whose plugins the game class loader does not find. The launch handlers skip that step, so the configuration the run was started with stays. They also remove the `--fml.*` options, which the game's parser rejects.
6. **Libraries on Plexus Mod Loader's class path**, such as SLF4J and ASM, are not BOOT modules. When a mod's `module-info` requires one, the requirement is dropped and the mod reads the class path.
7. **No NeoForge on 1.20.1.** NeoForge 47.1.x is a fork of MinecraftForge 47 with its packages and installer format. Forge 47 runs there (ADR-0038).
8. **NeoForge 20.4 (FML 2) uses the same host with its own launch handlers** (source set `neoForgeFml2Host`). FML 2 has no candidate locator API, so the mods are added to the jars that its Minecraft locator reads, except for jars that belong to the SERVICE layer (`ServiceJars`). FML 2 reads `META-INF/mods.toml` only.
9. **Dependencies tell a Forge `mods.toml` from a NeoForge one** (`ModFileScanner`). NeoForge 20.4 mods and Forge mods use the same file name. When there is no `neoforge.mods.toml`, the dependency tables decide:
   - `neoforge` without `forge`: a NeoForge mod
   - both: a jar for either loader, which does not make Forge the runtime when NeoForge mods are present
   - neither: a Forge mod
10. **Fabric and Quilt mods next to NeoForge 21.1 and 20.4 share Fabric's Mixin**, as next to MinecraftForge and NeoForge 26.x:
    - NeoForge's Mixin jar is left out of the BOOT layer, so FML's own Mixin does not start.
    - `Fml4SharedMixinPatch` replaces the one call with which FML hands its mods' configurations to its Mixin. They go to `NeoForgeMixinConfigs`, and `PlexusModLauncher` reports them to the shared Mixin when the GAME layer is defined. If FML's code has another shape, NeoForge's mods are left out with `PLEXUS-COMPAT-216`.
    - FML's empty module for Mixin's synthetic classes is left out of the GAME layer. The shared Mixin supplies those classes.
    - A NeoForge mod that carries copies of Fabric Loader's API classes does not own those packages (`FabricApiPackagesInModules`). Otherwise Fabric entrypoints fail with `NoClassDefFoundError`.
    - NeoForge's coremods that replace a field access with a getter expect the field to be private. They see a field as private even if a Fabric class tweaker widened it (`ForgeClassTransformer`).
    - Other loaders' mods initialize while NeoForge's registries are open (`NeoForgeRegistryOpening`).
11. **Resource and data packs for Fabric and Quilt mods.** Forgified Fabric API is a NeoForge build of Fabric API. Its resource loader registers no packs for mods that FML does not load, and Plexus Mod Loader keeps other loaders' mods out of FML's mod files (ADR-0025). When a host mod provides `fabric-resource-loader-v0` and no mod that Plexus Mod Loader runs is a resource loader, `ForeignModPacks` makes the packs. Without them nothing reads those mods' assets and data.
12. **Client initialization on NeoForge 21.1.** This client makes FML's `ModList` inside Minecraft's constructor, in `ClientModLoader.begin`, after the point where mods normally initialize. When a host mod provides `fabric-key-binding-api-v1`, `NeoForgeFml4ClientModInitialization` runs the other loaders' initialization after NeoForge's registration in that method. The game layer makes tasks queued in that time wait, as they would at Minecraft's own point (`ModInitializationPoint`). Fabric API's own build refuses key mappings once the game options exist, so with it initialization stays at Minecraft's point.
13. **Mod list and network.** FML's `ModList` answers for other loaders' mods (ADR-0025), with a `NeoForgeForeignModList` for each of the two FML versions. Custom payloads of other loaders are left to their own networking, as on NeoForge 26.x (`NeoForgeForeignPayloads` on 21.1, `NeoForgeFml2ForeignPayloads` on 20.4).

## Consequences

- NeoForge mods run on 1.20.4 and 1.21.1, also together with Fabric and Quilt mods. `PLEXUS-COMPAT-216` keeps its meaning and remains for 1.20.1.
- FML 2 and FML 4 need `java.lang.invoke` opened to them, which Plexus Mod Loader's Java agent does. Without the agent NeoForge mods are left out with `PLEXUS-COMPAT-216`.
- The patched game stays in the cache on the player's machine and is not redistributed (ADR-0019).
- Some jars built for NeoForge 20.4 name neither `forge` nor `neoforge` as a dependency. They count as Forge mods (point 9). With one of them in the mods folder Forge runs, and the NeoForge mods are left out with `PLEXUS-COMPAT-221`.
- With Fabric API's own build next to NeoForge 21.1, other loaders' client entrypoints run before FML's `ModList` exists (point 12). A mod that needs the list at that time fails.
- A mod that exists for both Fabric and NeoForge runs once. If Forgified Fabric API is installed, Fabric API's own build is left out (`PLEXUS-COMPAT-139`).
