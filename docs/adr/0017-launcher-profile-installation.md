# ADR-0017: Installation as a Minecraft Launcher profile

- Status: accepted, 2026-10-21. The Windows `.exe` was dropped on 2026-10-27

## Context

The Minecraft Launcher starts a version JSON that can inherit from a vanilla version. It puts the vanilla game jar on the class path and does not say where it is. A development run, in contrast, passes the game jar with `-Dplexus.gameJar`.

## Decision

- `plexus-installer` writes the loader's jars to `libraries/`, a version JSON that inherits from the vanilla version, and a profile in `launcher_profiles.json` (and in the Microsoft Store launcher's file if there is one). Other content in those files is kept.
- The main class is `dev.plexusmodloader.bootstrap.PlexusLauncherMain`.
- gson and slf4j-api are left out of the library list, because Minecraft provides them ([ADR-0005](0005-shared-game-libraries.md)).
- Without `plexus.gameJar`, the loader looks on the class path for the one jar with a `version.json` at its root. If there is none or more than one, it stops with `PLEXUS-BOOTSTRAP-006`.
- The game jar stays visible to the system class loader. `GameClassLoader` loads game classes child-first, so only the transformed copy is used ([ADR-0003](0003-game-class-loader.md)).
- The installer is a single jar. The unsigned `.exe` was dropped because it triggered SmartScreen warnings.

## Consequences

- Players can install and run Plexus Mod Loader without Gradle.
- Running the installer needs Java on the player's computer.
- Dedicated servers were outside this record. The installer now has an `install-server` command for them.
