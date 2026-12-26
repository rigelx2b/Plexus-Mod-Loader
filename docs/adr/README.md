# Architecture decision records

These are the decisions that the code of Plexus Mod Loader refers to; gaps in the numbers are records that are not part of this repository.

| No. | Title | Status |
|---|---|---|
| [0001](0001-target-minecraft-26-2.md) | First target version, Minecraft 26.2 on Java 25 | Accepted |
| [0002](0002-build-and-dev-environment.md) | Build and development environment | Accepted |
| [0003](0003-game-class-loader.md) | A game class loader instead of a Java agent | Accepted |
| [0004](0004-transformation-engine.md) | Transformation engine with declared rules and a plan made in advance | Accepted, extended by 0013 |
| [0005](0005-shared-game-libraries.md) | Libraries shared with Minecraft use Minecraft's versions | Accepted |
| [0006](0006-system-replacement.md) | System replacement is declared in metadata and resolved before mods run | Accepted, extended by 0056 |
| [0007](0007-transform-cache-and-mod-transforms.md) | Transformation cache and transformations declared by mods | Accepted, extended by 0013 |
| [0008](0008-mod-sdk-distribution.md) | Mod SDK as Maven artifacts, a Gradle plugin and a template | Accepted |
| [0010](0010-native-api-game-layer.md) | The Native API is implemented by a game layer compiled against Minecraft | Accepted |
| [0011](0011-multiple-minecraft-versions.md) | Several Minecraft versions from one list and two modules per version | Accepted |
| [0012](0012-rename-to-polyloader.md) | One project name in every identifier | Accepted, name replaced later |
| [0013](0013-transform-order-callsite-access.md) | Order between rules, call redirects, access widening and a cache limit | Accepted, amended by 0018 |
| [0014](0014-cross-loader-dependencies-and-link-check.md) | Dependencies across loaders and a link check before the start | Accepted |
| [0015](0015-fabric-nested-jars.md) | Nested jars in Fabric mods | Accepted |
| [0016](0016-fabric-loader-api.md) | The Fabric Loader API for Fabric mods | Accepted |
| [0017](0017-launcher-profile-installation.md) | Installation as a Minecraft Launcher profile | Accepted |
| [0018](0018-fabric-class-tweakers.md) | Fabric class tweakers as Plexus Mod Loader access widenings | Accepted |
| [0019](0019-obfuscated-minecraft-versions.md) | Supporting obfuscated Minecraft versions (before 26.1) | Accepted, extended by 0033 and 0035 |
| [0020](0020-fabric-mixin-and-runtime-fidelity.md) | Run Fabric mods as Fabric Loader does | Accepted |
| [0021](0021-forge-on-polyloader.md) | Run Forge mods with Forge's own code | Accepted |
| [0022](0022-mods-initialized-event.md) | `LifecycleEvents.MODS_INITIALIZED`, an event after all mods are initialized | Accepted |
| [0023](0023-rename-to-poly-mod-loader.md) | Rename to Poly Mod Loader | Superseded by the present name |
| [0024](0024-forge-file-systems-on-system-class-path.md) | Put Forge's file systems on the JVM class path with a Java agent | Accepted |
| [0025](0025-foreign-mods-in-host-mod-list.md) | Show other loaders' mods in the host loader's mod list | Accepted |
| [0026](0026-neoforge-on-poly-mod-loader.md) | NeoForge mods run by NeoForge's own code | Accepted, point 34 changed by 0051 |
| [0027](0027-quilt-mods-on-poly-mod-loader.md) | Quilt mods on Plexus Mod Loader | Accepted |
| [0028](0028-open-source-under-mpl-2.0.md) | Publish the source under an open source license | Accepted, present license in 0061 |
| [0029](0029-poly-key-codes.md) | Plexus key codes are GLFW values, converted by the game layer | Accepted |
| [0030](0030-refuse-fabric-mixins-that-do-not-fit-a-host-patch.md) | Do not load a Fabric mod whose mixins cannot fit the host's patch | Accepted |
| [0031](0031-host-modules-for-fabric-api-on-neoforge.md) | Ship host modules for Fabric API next to NeoForge and Forge | Accepted |
| [0032](0032-host-covered-injections-and-neutral-arguments.md) | Injections the host already covers, and calls with a neutral extra argument | Accepted |
| [0033](0033-promote-minecraft-1-21-11-to-supported.md) | Promote Minecraft 1.21.11 to a supported version | Accepted |
| [0034](0034-no-neoforge-on-early-versions.md) | No NeoForge on early Minecraft versions | Superseded in part by 0038 and 0043 |
| [0035](0035-promote-early-minecraft-versions-to-supported.md) | Promote the Minecraft versions before 26.1 to supported | Accepted, point 4 superseded by 0038 and 0043 |
| [0036](0036-drop-former-poly-names.md) | Drop the former "poly" names in 2.0.0 | Accepted |
| [0037](0037-translate-intermediary-mods-on-the-players-machine.md) | Translate Fabric intermediary names on the player's machine | Accepted |
| [0038](0038-forge-neoforge-on-obfuscated-versions.md) | Run Forge and NeoForge mods on the obfuscated Minecraft versions | Accepted, extended by 0043 |
| [0040](0040-native-api-tool-and-armor-materials.md) | Native API tool and armour materials | Accepted |
| [0042](0042-native-api-registration-events-and-owned-registries.md) | Native API registration events and mod-owned registries | Accepted |
| [0043](0043-neoforge-fml4-on-modlauncher.md) | Run NeoForge 21.1 and 20.4 on Plexus Mod Loader's ModLauncher implementation | Accepted |
| [0044](0044-native-api-removals-and-loot-edits.md) | Native API removal of game content, and loot edits | Accepted |
| [0045](0045-native-api-item-stack-data.md) | Native API item stack data | Accepted |
| [0046](0046-fabric-api-provision.md) | Add Fabric API for Fabric mods on first launch | Accepted, amended by 0047 and 0066 |
| [0047](0047-host-final-method-overrides.md) | Open methods a host loader made final for the Fabric classes that override them | Accepted |
| [0048](0048-qsl-and-quilt-config-before-26-1.md) | Quilt Standard Libraries (QSL) and Quilt Config for Quilt mods before 26.1 | Accepted, amended by 0066 |
| [0049](0049-loader-hook-calls.md) | Loader hook calls in Fabric and Quilt Mixins | Accepted |
| [0050](0050-injections-moved-before-a-call.md) | Injections moved before a call where the host's patch ends the scope of a captured local | Accepted |
| [0051](0051-forge-on-neoforge.md) | Forge on NeoForge: NeoForge hosts Forge mods | Accepted, experimental |
| [0055](0055-mod-attribution-model.md) | Mod attribution, from class origin to mod ID, for every loader | Accepted |
| [0056](0056-system-contract-extensions.md) | System extensions, several replacement points, and order between systems | Accepted |
| [0057](0057-input-dispatcher-and-contextual-keys.md) | Input dispatcher and contextual keys | Accepted, design only |
| [0059](0059-stat-pipeline.md) | Stat pipeline for entity attributes | Accepted, design only |
| [0060](0060-mod-list-and-expected-exclusions.md) | One mod list for every loader, and which left-out mods the player is told about | Accepted |
| [0061](0061-license-plexus-under-mpl-2.0.md) | License Plexus Mod Loader 3.0.0 under MPL-2.0 | Accepted |
| [0062](0062-prism-launcher-instance-export.md) | Prism Launcher instance export for Minecraft 26.1 and later | Accepted |
| [0066](0066-stop-when-loader-files-cannot-be-downloaded.md) | Stop the launch when loader files cannot be downloaded | Accepted |
