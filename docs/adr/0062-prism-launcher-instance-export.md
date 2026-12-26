# ADR-0062: Prism Launcher instance export for Minecraft 26.1 and later

- Status: Accepted (2026-12-11); item 9 added 2026-12-12
- Related: [ADR-0008](0008-mod-sdk-distribution.md), [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0024](0024-forge-file-systems-on-system-class-path.md), [ADR-0051](0051-forge-on-neoforge.md)

## Context

Prism Launcher has no entry for Plexus Mod Loader in its metadata, so the installer has to give the player a complete instance to import. Launchers of the MultiMC family import a ZIP that holds an instance folder: `instance.cfg`, the component list `mmc-pack.json` and component files in `patches/<uid>.json`.

The format rules below come from the source of Prism Launcher 12.0.0 and its development branch, and of FreesM Launcher 3.0.0, a fork. Both are GPL-3.0; no code was copied. The rules that shaped the export:

- `formatVersion` must be 1, and a component `uid` must match `[a-zA-Z0-9-_]+(\.[a-zA-Z0-9-_]+)*` (`OneSixVersionFormat.cpp`).
- A component file under `patches/` is used as it is, before any metadata for that `uid`.
- A `requires` entry with `equals` that does not match is an error the player sees.
- A library with `downloads.artifact` needs `sha1`, `size` and `url`, and is checked by SHA-1. A library with only `name` and `url` is downloaded unchecked.
- `${library_directory}` in `+jvmArgs` becomes the absolute path of the launcher's library folder.
- The class path is the libraries, then the Minecraft client jar.
- The main class of a later component replaces that of an earlier one.

## Decision

1. **The installer exports a Prism instance ZIP** for one Minecraft version: `install-prism --minecraft <version> --output <zip>` on the command line, and "Export for Prism Launcher..." in the installer window. The export downloads and installs nothing.
2. **Only 26.1 and later.** The export supports 26.1, 26.1.1, 26.1.2, 26.2 and 26.3. For any other version it fails with exit code 1 before it writes anything, and names the versions it supports.
3. **The ZIP holds exactly five files**: `instance.cfg`, `mmc-pack.json`, `patches/dev.plexusmodloader.json`, `patches/net.fabricmc.fabric-loader.json` and `patches/net.neoforged.json`. Order and timestamps are fixed, so the same input gives the same bytes. There is no Minecraft file in it; Prism downloads Minecraft, its libraries, assets and Java as for any instance.
4. **`instance.cfg`** sets only the format version, `InstanceType=OneSix`, the name `Plexus Mod Loader <minecraft>` and the default icon. Memory, Java and JVM settings stay with the launcher.
5. **`mmc-pack.json`** lists `net.minecraft`, the two markers of item 9, then `dev.plexusmodloader`. Plexus Mod Loader comes last so that its main class replaces Minecraft's. LWJGL is not listed, because its version is Prism's metadata and Prism adds it.
6. **`patches/dev.plexusmodloader.json`** is the loader's component:
   - `requires` the exact Minecraft version, so the instance fails visibly when the player changes that version.
   - `mainClass` is `dev.plexusmodloader.bootstrap.PlexusLauncherMain`.
   - `+jvmArgs` are `-Dplexus.launchTarget=client` and `-javaagent:${library_directory}/<plexus-bootstrap path>`, the same as in the official launcher profile.
   - `libraries` are all payload jars with path, SHA-1, size and URL. `dev.plexusmodloader` jars come from `https://www.plexusmc.net/maven/`, the others from Maven Central.
   - Elements that would change Minecraft's main jar, arguments or assets are not used.
7. **No `-Dplexus.gameJar`.** Plexus Mod Loader finds the game jar on the class path by its `version.json`, as in the official launcher.
8. **Versions before 26.1 are not exported.** Their game jar must be remapped on the player's computer (ADR-0019), and the remapped jar may not be redistributed. The installer does this for the official launcher, but a ZIP is made before the instance exists.
9. **Mod download markers (since 2.6.1).** Prism opens its mod download, update and change-version dialogs only when an instance has a component with the `uid` of a mod loader it knows. Otherwise it shows "Missing Mod Loader". The export therefore adds two empty components: `net.fabricmc.fabric-loader`, named "Fabric mods (via Plexus)", and `net.neoforged`, named "NeoForge mods (via Plexus)", both with version `plexus`.
   - They have no library, main class or argument, so they do not change the launch and bring in no real loader.
   - By Prism's source, two local component files do not cause its warning about loaders that do not work together.
   - Quilt has no marker, because Prism would then replace Fabric API with Quilted Fabric API in the mods it downloads.
   - Forge has no marker. When this was decided, Forge mods on 26.x ran only behind an experimental switch. Since 3.0.0 they run on 26.1 to 26.3 by default (ADR-0051, still experimental), and the export still has no Forge marker, so Forge mods are added by hand.

## Alternatives considered

- **`+agents` for the Java agent.** `plexus-bootstrap` must also be a library, since it holds the main class. Listed both ways, Prism would download the same file twice.
- **Libraries with only `name` and `url`.** Shorter, but downloaded without a checksum.
- **All jars from `plexusmc.net`.** This would mean mirroring other projects' jars. Maven Central has the same bytes.
- **Our own metadata server.** Prism reads one metadata address, so players would have to change launcher settings.

## Consequences

- The jars on the public Maven repository must be byte-identical to those in the installer, or Prism refuses the download. The release process checks every SHA-1 before a release is published.
- Mods go into `<instance>/minecraft/mods`.
- To change the Minecraft version, export again for the new version.
- Prism offers "Revert" and "Change version" on the markers. Choosing a real loader version there replaces the marker with that loader, which very likely replaces Plexus Mod Loader's main class.
- Instances exported by 2.6.0 have no markers. Export again, or add the two components with Prism's "Add Empty".

## Limits

- The import and start were checked with Prism Launcher 12.0.0 on Windows with Minecraft 26.3, before the markers were added. The markers follow Prism's source and are checked by the installer's tests, not in the launcher.
- Forks that read the same files, such as FreesM Launcher, should import the ZIP. This was not tried.
