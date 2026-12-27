# Compatibility

What runs on Plexus Mod Loader 3.0.1, how it was checked, and the known limits. The [changelog](../CHANGELOG.md) has the results of each release.

## How a mod is judged

Before any game code runs, Plexus Mod Loader decides for each mod whether to load it or to leave it out. A mod that is left out gets a `PLEXUS-*` code with a reason in `logs/latest.log`, and mods that need it are left out too (`PLEXUS-COMPAT-114`). The other mods start.

Some problems stop the launch instead: a Plexus Mod whose dependency cannot be met (`PLEXUS-DEPENDENCY-*`), and loader files that cannot be downloaded (`PLEXUS-COMPAT-233`, `PLEXUS-DISCOVERY-008`, `PLEXUS-DISCOVERY-009`).

These checks read the mod's metadata, classes and mixins. They cannot prove that everything in a mod works, so the project states compatibility only from runs of the game:

- `compatibilityMatrix` runs small test mods, one case each, for every loader and for mixed sets.
- `compatibilityCorpus` runs popular mods from Modrinth on a game test server and up to the EULA step of a dedicated server. The client versions of these tasks, such as `corpusFabricClient`, enter a world in a real window, run it, save and quit.

In a passing run the mods started together and the task's checks were met. The features of each mod were not tried one by one. [DEVELOPMENT.md](DEVELOPMENT.md) explains how to run these tasks.

## Loaders per Minecraft version

All versions run on Java 25. Plexus Mods run on all of them.

| Minecraft | Fabric | Quilt | Forge | NeoForge | Forge and NeoForge mods together |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1.20.1 | Yes | Yes, with QSL | `47.4.28` | No (`PLEXUS-COMPAT-216`) | No |
| 1.20.4 | Yes | Yes, with QSL | `49.2.13` | `20.4.253` | No (`PLEXUS-COMPAT-221`) |
| 1.21.1 | Yes | Yes, with QSL | `52.1.21` | `21.1.268` | No (`PLEXUS-COMPAT-221`) |
| 1.21.11 | Yes | Yes, without QSL | `61.2.5` | `21.11.48` | No (`PLEXUS-COMPAT-221`) |
| 26.1 | Yes | Yes, without QSL | `62.0.9` | `26.1.0.19-beta` | Experimental |
| 26.1.1 | Yes | Yes, without QSL | `63.0.2` | `26.1.1.15-beta` | Experimental |
| 26.1.2 | Yes | Yes, without QSL | `64.1.8` | `26.1.2.130` | Experimental |
| 26.2 | Yes | Yes, without QSL | `65.1.10` | `26.2.0.95` | Experimental |
| 26.3 | Yes | Yes, without QSL | `66.1.13` | `26.3.0.119` | Experimental |

"Yes" means that the loader is supported, not that every mod for it runs. Forge and NeoForge run as themselves: Plexus Mod Loader downloads the version in the table and starts it.

Before 26.1, the game jar is remapped to Mojang's names on the player's computer, and Fabric and Quilt mods are translated from intermediary names once. A mod that still does not fit is left out with a reason.

Two limits can cost blocks, items or data in a world:

- On 1.20.1 to 1.21.11 the game does not stop when Mojang's mappings for Forge, or Fabric's intermediary mappings, cannot be downloaded. It starts without the Forge or Fabric mods, and a world opened that way can lose their blocks and items. If mods are missing after a download error, close the game and start it again before you open a world.
- Plexus Mods' world storage is kept in another place on 26.x and is not moved when a world comes from 1.21.11 or older. Back up such a world first.

### What was run for 3.0.1

3.0.1 changes when a world is backed up, two calls of the Native API and the NeoForge version for 1.21.1. Only what those changes touch was run again, on Windows 11 with Java 25:

- `check`, and the 97 game tests of `examples/native-showcase-mod` on 1.20.1, 1.20.4, 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3.
- Backups on real dedicated servers on the same seven versions, compared file by file with the untouched world.
- `forgeWorldTest` and `neoForgeWorldTest` on the same seven versions (1.20.1 has no NeoForge).
- NeoForge 21.1.268 on 1.21.1: `neoForgeWorldTest`, `neoForgeFml4ServerBoot`, `corpusNeoForge`, `corpusNeoForgeServer`, `corpusFabricNeoForge` and `corpusFabricOnNeoForge`.

No client window was opened. `compatibilityMatrix` and the other real mod sets were not repeated.

### What was run for 3.0.0

- `compatibilityMatrix` and `serverInstallTest` on all nine versions.
- `compatibilityCorpus` on 26.2 and 26.3.
- Client windows with Forge mods beside NeoForge on 26.1 to 26.3.
- World backups after Forge mods were taken out, and opening those backups again, by hand in a client window on 26.3, 26.2 and 26.1.2. Not on 26.1 or 26.1.1, a dedicated server or Windows.

One matrix scenario on 26.1.2, `forgeOnNeoForgePermissionHandler`, failed once and then passed three times alone; the cause is not known. The changelog lists the other client windows that ran. The manual checks have not been done. The real mod sets and client windows of the versions before 26.1 come from the 2.x releases.

### Real mods on 26.2

The 26.2 scenarios fail when these numbers change. They count nested mods, so they are higher than the number of files a player installs. "Not loaded" includes client-only mods on a server and mods whose dependencies are absent from the set.

| Scenario | Loaded | Not loaded |
| :--- | :--- | :--- |
| Fabric, game test server (`corpusFabric`) | 98 | 73 |
| Fabric, dedicated server (`corpusFabricServer`) | 100 | 74 |
| Quilt with Fabric, game test server (`corpusQuilt`) | 135 | 125 |
| Quilt with Fabric, dedicated server (`corpusQuiltServer`) | 133 | 80 |
| Fabric beside Forge, Fabric mods only (`corpusFabricForge`) | 91 | 74 |
| Forge files (`corpusForge`) | 32 of 38 | 6 |

## Fabric

Entry points, the Fabric Loader API, nested jars, Mixin, MixinExtras and class tweakers work. Of Fabric Loader's internal classes, only those that real mods use are provided. A mod that needs another one is left out with `PLEXUS-COMPAT-111`.

## Quilt

`quilt.mod.json`, the Quilt Loader API, Mixin and access wideners work.

- The Quilt Standard Libraries (QSL) have releases only for 1.20.1, 1.20.4 and 1.21.1. There, Quilted Fabric API is downloaded on the first launch when a mod needs a QSL module. `-Dplexus.qsl=off` turns that off. On other versions, a mod that depends on a QSL module is left out with `PLEXUS-COMPAT-114`, and `PLEXUS-COMPAT-308` names the module.
- Without QSL, a mod's QSL entry points do not run (`PLEXUS-COMPAT-303`), unless their class is also a Fabric initializer. In that case they run as Fabric entry points (`PLEXUS-COMPAT-311`).
- Quilted Fabric API is not downloaded when Forge or NeoForge runs in the same game.
- The bundled Quilt Loader API is `0.31.0-beta.4`, so a mod that requires `quilt_loader >=0.31.0` is refused.
- On 1.20.1, CristelLib together with QSL does not work: a QSL mixin is then not applied to `PackResources`.

## Fabric or Quilt mods beside Forge or NeoForge

This works in part. Forge and NeoForge patch the game, and a Fabric or Quilt mod whose mixins do not fit the patched game is left out with `PLEXUS-COMPAT-224`, together with the mods that need it.

- Some Fabric API modules do not fit the patched game. On 26.2 and 26.3, Plexus Mod Loader brings its own builds of those modules for Forge and NeoForge.
- On 1.20.1 and 1.20.4, Fabric API runs beside Forge because Plexus Mod Loader makes selected methods that Forge's patch declares `final` overridable again (`PLEXUS-COMPAT-228`, for information).
- On 1.21.1, when Forgified Fabric API is installed for NeoForge, Fabric API's own build is left out.
- When one mod is installed for several loaders, one build runs and the others are left out, for example with `PLEXUS-COMPAT-139`.

## Forge mods beside NeoForge mods

This support is experimental. It is on by default on 26.1, 26.1.1, 26.1.2, 26.2 and 26.3. When both kinds of mods are installed, NeoForge hosts the game and Plexus Mod Loader runs the Forge mods in it. A pack with only Forge mods or only NeoForge mods starts on its own loader.

A Forge mod that cannot run this way is left out before launch with `PLEXUS-COMPAT-229`. With `-Dplexus.forgeOnNeoForge=off`, and on versions before 26.1, Forge hosts the game and the NeoForge mods are left out with `PLEXUS-COMPAT-221`.

The table counts the mod files a player installs, without nested jars. CrashAssistant and CustomSkinLoader are not counted.

| Minecraft | Run in a client window | Run on a game test server |
| :--- | :--- | :--- |
| 26.3 | 37 of 37 | 29 |
| 26.2 | 35 of 35 | 28 |
| 26.1.2 | 30 of 32 | 25 |
| 26.1.1 | 19 of 30 | 15 |
| 26.1 | 18 of 30 | 14 |

The server numbers are lower because client-only mods are left out there. The windows ran on Linux without a graphics card, so they do not show how a mod looks or plays.

Nine of the files left out on 26.1 and 26.1.1 need a newer Forge, and Forge itself leaves them out as well.

Known limits:

- The Forge builds of CrashAssistant and CustomSkinLoader rely on Forge's own startup and are left out. Use their NeoForge builds if there is one for your version.
- BHMenu 2.5.3 and ModernUI 3.13.0.5 are left out on 26.1, 26.1.1 and 26.1.2. Both run on Forge in a pack without NeoForge mods.
- A NeoForge mod can lose or double items, fluids or energy in a Forge multiblock whose ports are separate blocks that share one store. Connect NeoForge pipes and machines to one port of such a multiblock.
- The same can happen when other code changes a Forge block's store while a NeoForge transfer is still open, or when the block gives less than it promised. In both cases the log has a warning with `ADR-0051 170`.
- If the game stops with `PLEXUS-COMPAT-321`, it could not read or keep the world's list of Forge names. Copy the whole world folder before you start the game again.

## Plexus Mods beside other loaders

- Mods with network channels, synchronised data or a configuration exchange work beside NeoForge on 26.1 to 26.3. On 1.20.4, 1.21.1 and 1.21.11 the game stops at startup and names the mods (`PLEXUS-COMPAT-234`). A mod that uses only synchronised world storage is not named.
- These Native API features do nothing, without an error:

| Feature | Where |
| :--- | :--- |
| `LootEvents.MODIFY` | Beside Forge or NeoForge. Mob loot is also missed without them |
| Fuels | NeoForge 1.20.4 to 26.2 |
| Compost | NeoForge 1.21.1 to 26.2 |
| Changes to natural spawns | NeoForge 26.3 |
| HUD layers | Forge 1.20.1 and 1.20.4, NeoForge 1.20.4 |

- Mods built for Plexus Mod Loader 2.x with the dependency range `>=2.0.0 <3.0.0` are refused with `PLEXUS-DEPENDENCY-003`.

## Mods with known problems on NeoForge 26.3

- Puzzles Lib 26.3.16 stops the game on NeoForge `26.3.0.119`, with or without Plexus Mod Loader. Use 26.3.19 or later.
- Sound Physics Remastered 1.5.2 for NeoForge stops the client there. Use 1.5.5 (a beta) or later.

The newer versions loaded on a test server; no client window has run them.

## Codes on this page

| Code | Meaning |
| :--- | :--- |
| `PLEXUS-COMPAT-111` | The mod uses a part of its loader that Plexus Mod Loader does not provide |
| `PLEXUS-COMPAT-114` | A dependency of the mod is missing, left out, or has the wrong version |
| `PLEXUS-COMPAT-139` | Another build of the same mod runs instead |
| `PLEXUS-COMPAT-216` | NeoForge mods cannot run on this Minecraft version |
| `PLEXUS-COMPAT-221` | Forge hosts the game, so NeoForge mods are left out |
| `PLEXUS-COMPAT-224` | The mod's mixins do not fit the game as Forge or NeoForge patched it |
| `PLEXUS-COMPAT-228` | Information: a method that the host made `final` was opened for a mod |
| `PLEXUS-COMPAT-229` | The Forge mod cannot run beside NeoForge |
| `PLEXUS-COMPAT-233` | A Forge or NeoForge file could not be downloaded or is damaged |
| `PLEXUS-COMPAT-234` | A Plexus Mod needs networking that does not work beside this NeoForge version |
| `PLEXUS-COMPAT-303` | Information: the mod's QSL entry points do not run, because QSL is not available |
| `PLEXUS-COMPAT-308` | Information: the mod depends on a QSL module, and where that module exists |
| `PLEXUS-COMPAT-311` | Information: the mod's QSL entry points run as Fabric entry points |
| `PLEXUS-COMPAT-321` | The world's list of Forge names could not be read or kept |

The website has a [compatibility reference](https://www.plexusmc.net/docs/reference/compatibility/) as well. The reasons for the design are in the [decision records](adr/README.md): ADR-0021 (Forge), ADR-0026 (NeoForge), ADR-0027 and ADR-0048 (Quilt and QSL), ADR-0030 (mixins beside a host) and ADR-0051 (Forge on NeoForge).
