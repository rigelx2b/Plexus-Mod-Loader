# Changelog

## 3.0.1 — 2026-12-28

### Summary

Plexus Mod Loader 3.0.1 makes the automatic world backup before the game writes to the world, and moves NeoForge for Minecraft 1.21.1 to 21.1.268.

### Before You Update

- Keep the backups that 3.0.0 and earlier versions made. They are ZIP files in the `backups` folder. They were made just after the game had started to open the world, so a few files in them can already be changed. We compared such a backup with the untouched world on a dedicated server with Minecraft 26.3 and Fabric API. Three files differed: `level.dat`, `level.dat_old` and `data/fabric/registry_entries.dat`. All other files were the same, including those that hold blocks, chests and entities. On other versions, `level.dat` changes too, and other mod loaders may have changed files of their own.
- In that backup, `level.dat` no longer listed the data packs of the missing mods, and Fabric API's file no longer listed the names those mods had registered. Because of the second change, Fabric API may not warn you when you open the restored world without the mods.
- To use such a backup, unpack it as a separate world and put the missing mods back before you open it. In the backup we compared, `level.dat_old` was the untouched original of `level.dat`. To get the original list of data packs back, rename `level.dat` to another name and `level.dat_old` to `level.dat` before you open the unpacked world for the first time. The game replaces `level.dat_old` when it opens a world. Keep the ZIP itself.
- A backup that an earlier version made while Minecraft 26.x opened a world from 1.21.11 or older holds the world after its files were moved to the new folders. Do not count on it to go back to the older Minecraft version; use your own copy of the world for that.
- If you play Minecraft 1.21.1 with NeoForge mods, be online the first time you start 3.0.1. It downloads NeoForge 21.1.268 once.
- If you update from 2.x, read "Before You Update" of 3.0.0 first. The most important point: open each world once with every mod it uses still installed, and only then remove a mod.

### What's New

- NeoForge mods on Minecraft 1.21.1 now run on NeoForge 21.1.268 instead of 21.1.265. NeoForge fixed its mod list, which could be empty when you searched after scrolling, and the versions it shows when a client and a server do not match.

### Improvements & Fixes

- When a world opens without a mod it had last time, the backup is now made before the game or another mod loader writes anything to the world. This applies to every supported Minecraft version, in single-player and on dedicated servers, with one exception on 1.20.1 (see Known Limitations). If the backup fails, the world is not opened and its files stay as they were.
- A world from Minecraft 1.21.11 or older that is opened on 26.x without one of its mods is now backed up before the game moves its files to the new folders. On 1.20.1 to 1.21.11, a server started with `--forceUpgrade` makes the backup before the upgrade.
- Native API: `PlayerView.give` refuses air with an `IllegalArgumentException`. Before, the call never returned.
- Native API: `InventoryView.add` no longer adds plain items to a stack that has a name or other data of its own. Before, the added items took over that data.

### Known Limitations

- On Minecraft 1.20.1, Fabric API updates `data/fabricRegistry.dat` when it reads the world, which is still before the backup. Fabric API keeps the IDs of missing mods in that file and keeps earlier copies of it.
- Two changes that the 3.0.0 notes announced for 3.0.1 are not in this release. Plexus Mods' world storage is not moved when a world goes from Minecraft 1.21.11 or older to 26.x. On 1.20.1 to 1.21.11, the game still starts without the Forge or Fabric mods when Mojang's or Fabric's mappings cannot be downloaded. Back up your world before you move it, and do not open a world when mods are missing after a download error.
- The other known limitations of 3.0.0 still apply.

### Verification

- Windows 11 and Java 25, 2026-12-27 and 2026-12-28: root `check`, the installer build, and the 97 game tests of `examples/native-showcase-mod` on 1.20.1, 1.20.4, 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3.
- World backups on a real dedicated server with Fabric API, on the same seven versions: a world was made with a mod, and a copy of it was opened without the mod. Every file in the backup was the same as in the untouched world. With a file in the place of the `backups` folder, the server stopped with `PLEXUS-BACKUP-002` and no file of the world changed. Before the fix, the same comparison on 26.3 found the three changed files named above.
- A 1.21.11 world opened on 26.3, and a 1.21.1 world started with `--forceUpgrade`, gave an unchanged backup too. These two ran before the version number and the NeoForge update went in.
- NeoForge 21.1.268 on 1.21.1: `neoForgeWorldTest`, `neoForgeFml4ServerBoot`, and the real mods in `corpusNeoForge`, `corpusNeoForgeServer`, `corpusFabricNeoForge` and `corpusFabricOnNeoForge`.
- `forgeWorldTest` and `neoForgeWorldTest` on the same seven versions (1.20.1 has no NeoForge), because the backup now hooks into game code that both loaders patch.
- Not run: client windows, so the backup of a single-player world was not tried in the game; `compatibilityMatrix`; and the real mod sets of the other versions. The changes do not touch how mods are chosen or loaded.

## 3.0.0 — 2026-12-26

### Summary

Plexus Mod Loader 3.0.0 runs Forge mods and NeoForge mods together in one game on Minecraft 26.1 to 26.3 and moves to the MPL-2.0 license.

### Before You Update

- Back up your worlds before you update to 3.0.0: copy the whole world folder.
- Plexus Mod Loader backs a world up before it opens it without a mod it had last time. If that backup fails, the world is not opened (`PLEXUS-BACKUP-002`): put the mod back or free disk space, then open it again. If you turned backups off, the world opens without one.
- The first time you open a world with 3.0.0, keep every mod it uses in the `mods` folder, and put back any you already removed. Remove a mod only after that world has been opened once with 3.0.0. Versions 2.x recorded only Plexus Mods, so 3.0.0 cannot know about a Forge, NeoForge, Fabric or Quilt mod that was gone before that first start, and it makes no backup for it.
- Back up a world before you move it from Minecraft 1.21.11 or older to 26.x. Plexus Mods' world storage is saved in another place on 26.x and is not moved, so a mod starts with empty storage there. The old files stay in the world folder. A move is planned for 3.0.1.
- If the game stops with `PLEXUS-COMPAT-321`, copy the whole world folder before you start the game again. Plexus Mod Loader could not read or keep the world's list of Forge names, and another start can replace `level.dat_old`, which may hold the only copy.
- On Minecraft 1.20.1 to 1.21.11, the game does not stop when MinecraftForge's installer tools cannot download Mojang's mappings, or when Fabric's intermediary mappings cannot be downloaded. It starts without the Forge or Fabric mods, and a world opened that way can lose their blocks and items. If mods are missing after a download error, close the game and start it again before you open a world. 3.0.1 will stop the game instead.

### What's New

- Forge mods now run beside NeoForge mods by default on Minecraft 26.1, 26.1.1, 26.1.2, 26.2 and 26.3: NeoForge hosts the game and Plexus Mod Loader runs the Forge mods in it (Forge on NeoForge, ADR-0051). Start the game with `-Dplexus.forgeOnNeoForge=off` to get the 2.x behaviour back.
- A Forge mod that cannot run beside NeoForge is left out before launch with `PLEXUS-COMPAT-229`, and the rest of the pack starts. A pack of only Forge mods or only NeoForge mods starts on MinecraftForge or NeoForge as before.
- Plexus Mod Loader is licensed under MPL-2.0 from 3.0.0 (ADR-0061). The 2.x releases from 2.1.0 keep the MIT License, and the templates and examples stay MIT-0.
- The mod templates and examples require Plexus Mod Loader 3.x.
- Plexus Mods built for 2.x do not load on 3.0.0: a mod whose `plexus` dependency range is `>=2.0.0 <3.0.0` is refused with `PLEXUS-DEPENDENCY-003`. Mod authors change the range to `>=3.0.0 <4.0.0` and rebuild.

### Improvements & Fixes

- Forge on NeoForge skips the Forge build of CrashAssistant (`PLEXUS-COMPAT-229`) because it hooks into MinecraftForge startup. Use the NeoForge build for your Minecraft version if available.
- Forge on NeoForge also skips the Forge build of CustomSkinLoader (`PLEXUS-COMPAT-229`) because it relies on MinecraftForge launcher internals. Use the NeoForge build for your Minecraft version if available.
- A world's saved Forge registry names are kept when their file cannot be read: the world does not load and the file stays as it was, so the names are not written away.
- A Forge block model that calls `BlockStateModel.super` with Forge's model data runs the default method in the game too, instead of calling itself without end.
- A Forge mod's method reference to a member only MinecraftForge's patch adds, such as `ChunkAccess::getWorldForge`, is rewritten like a call of it. A use that cannot be rewritten leaves the mod out before launch instead of failing in the game.
- On Minecraft 26.1 to 26.3, a Plexus Mod that reads data files on reload now works beside NeoForge mods. Before, NeoForge stopped the world from loading with "A non-vanilla reload listener ... was added via mixin". Plexus Mod Loader now adds the mod's listener through NeoForge's own reload event. Asset files on the client take the same path; a review run in a 26.3 window loaded them. Minecraft 1.21.11 has the same change, which has not run yet.
- On Minecraft 26.1 and 26.1.1, a Forge mod beside NeoForge can register a client reload listener after startup, as on MinecraftForge. NeoForge refused it there, and the client froze after joining a world with JourneyMap installed.
- The backup before a world loads now also looks at Forge, NeoForge, Fabric and Quilt mods that are missing. A world last played on 2.x is backed up once when an installed mod is not loaded. When mods are missing and the backup fails, the world is not opened (`PLEXUS-BACKUP-002`); before, it opened without one. New worlds and worlds with backups turned off open as before. A record of the last mods that is damaged or cannot be read counts as missing mods. Plexus Mod Loader no longer deletes old backups, since it cannot tell its own from yours safely; the setting `max-backups-per-world` has no effect. Delete the zips you no longer need from the `backups` folder yourself.
- In a small window, the mod counts on the title screen no longer run into the buttons.
- Entity, block entity and world data of a Plexus Mod keep the version they were saved with while the mod is missing or older, so they are not migrated twice when it returns.
- The game stops with `PLEXUS-COMPAT-233`, `PLEXUS-DISCOVERY-008` or `PLEXUS-DISCOVERY-009` when Forge, NeoForge, Fabric API or Quilted Fabric API cannot be downloaded or a download is damaged. Before, it started without those mods, and a world opened that way could lose their blocks and items. Files that were downloaded before are used offline.
- Plexus Mods with network channels, synchronised data or a configuration exchange work beside NeoForge on Minecraft 26.1 to 26.3. Before, nobody could join a world. On 1.20.4, 1.21.1 and 1.21.11 this is not supported yet, so the game stops at startup and names the mods (`PLEXUS-COMPAT-234`).
- On Minecraft 1.21.11 and 1.21.1, players can join when Fabric API runs beside Forge, and on 1.21.11 beside NeoForge.
- Biome features that Plexus Mods add or remove now reach the world on MinecraftForge for Minecraft 1.21.1 to 26.3.
- Beside NeoForge on 26.2 and 26.3, an item whose equipment slot a Fabric mod chooses no longer stops the game, and picture-in-picture renderer factories get the client in their first call. On 26.3, Fabric API warns again before it opens a world whose modded entries are gone, so you may see that warning for the first time.
- Forge on NeoForge no longer crashes when an entity is saved after every Forge mod was left out, when a mod asks an entity or block entity for a capability before one was attached, or when a Fabric mod adds a fluid on 26.1.
- Shoulder Surfing Reloaded now runs beside NeoForge. Forge mods there can listen to the movement input and camera angle events, put a condition on a vanilla HUD layer, and add loading warnings, which NeoForge lists. NeoForge posts the camera event at an earlier point than Forge, so its angles differ in the front view (ADR-0051 M1 to M4).
- A Forge mod beside NeoForge that registers a config through Forge Config API Port gets Forge's config events for it. Without them Shoulder Surfing Reloaded stopped the game on its first client tick (ADR-0051 M5).
- Fusion 1.3.18 for Forge runs beside NeoForge on Minecraft 26.3. It was left out with `PLEXUS-COMPAT-229`, because NeoForge creates a resource pack's metadata with one more argument than Forge (ADR-0051 171).
- Items, fluids and energy are no longer lost or doubled when a NeoForge mod moves them in or out of a Forge block whose slots or sides share one store. A NeoForge mod now reaches one slot of a Forge block in each transaction, so filling several slots can take a few more moves (ADR-0051 172).
- A Forge mod beside NeoForge whose block entity class is not public no longer stops the server when something asks it for a capability.
- A Forge mod with a damaged list of nested jars is left out on its own instead of stopping the game.
- `PLEXUS-DEPENDENCY` messages explain what to do when a Plexus Mod lists `minecraft` or `java` among its dependencies.

### Known Limitations

- Forge on NeoForge covers Minecraft 26.1 to 26.3 only. On 1.20.1 to 1.21.11 MinecraftForge still runs Forge mods, and NeoForge mods beside them are left out with `PLEXUS-COMPAT-221`.
- Not every Forge mod runs beside NeoForge. The compatibility page lists what was measured. BHMenu 2.5.3 and ModernUI 3.13.0.5 are left out on 26.1, 26.1.1 and 26.1.2 with `PLEXUS-COMPAT-229`; both run on MinecraftForge, so they need a pack without NeoForge mods.
- On Minecraft 26.1 to 26.3, a NeoForge mod can still lose or double items, fluids or energy in a Forge multiblock whose ports are separate blocks that share one store. If one transfer uses two such ports, Plexus Mod Loader cannot tell that they belong together and only logs a warning with `ADR-0051 170`. Connect NeoForge pipes and machines to one port of such a multiblock.
- On Minecraft 26.1 to 26.3, items, fluids or energy can also be lost or doubled when other code changes a Forge block's store directly while a NeoForge transfer from or to it is still open, or when the block gives less than it promised. Plexus Mod Loader then puts as much less into the Forge blocks of that transfer, but it cannot take anything back from a NeoForge block. The log has a warning with `ADR-0051 170`.
- Some Native API features do nothing beside Forge or NeoForge, without an error: `LootEvents.MODIFY` (it also misses mob loot without them), fuels on NeoForge 1.20.4 to 26.2, compost on NeoForge 1.21.1 to 26.2, changes to natural spawns on NeoForge 26.3, and HUD layers on Forge 1.20.1 and 1.20.4 and NeoForge 1.20.4.
- Synchronised world storage is not declared before the game starts, so `PLEXUS-COMPAT-234` cannot name a mod that uses only that.
- Puzzles Lib 26.3.16 stops the game on NeoForge `26.3.0.119`, with or without Plexus Mod Loader. Sound Physics Remastered 1.5.2 for NeoForge stops the client there; its author fixed a crash with newer NeoForge versions in 1.5.4. Use Puzzles Lib 26.3.19 and Sound Physics Remastered 1.5.5 (a beta) or later. With Plexus Mod Loader, both loaded on a test server; no client window has run them.

### Verification

- The code with the fixes of 2026-12-24 and 2026-12-26 was run on 2026-12-26 on Linux with Java 25: root `check`, `build-logic` `check`, `compatibilityMatrix` on all nine versions, `compatibilityCorpus` on 26.3 and 26.2, `installerDistributions`, and `serverInstallTest` on all nine versions. All passed except one scenario of 26.1.2, `forgeOnNeoForgePermissionHandler`, which failed once and then passed three times alone; the cause is not known. The fixes to world backups and to transfers between Forge and NeoForge blocks came after these runs. With them, root `check`, `compatibilityMatrix` on 26.1 to 26.3 and `compatibilityCorpus` on 26.3 ran again and passed. In a client and on a game test server on seven versions, a world with a missing mod stayed closed when its backup could not be written, because a file was in the place of the `backups` folder. A full disk was not tried. Not every fix has a test of its own, and the results below are older unless dated.
- The last fixes, to what the notice, the mod list and the title screen show, came after those runs. With them, on Linux with Java 25, root `check` and `compatibilityMatrix` on 26.3 passed, and on a virtual display `corpusForgeOnNeoForgeClient` and `clientWorldReloadTest` on 26.3, `clientWorldReloadTest` on 1.21.1 and 1.20.1, and `forgeClient` on 26.2. The corpora and the other matrices were not repeated.
- World backups with Forge mods beside NeoForge were checked by hand on 2026-12-26, with the last code change, in the game window on 26.3, 26.2 and 26.1.2 (Linux, Java 25, a virtual display). With Biomes O' Plenty or all Forge-only mods taken out, the world was backed up once before it loaded, and the backup, opened with the mod back, still had its block, items and boat. A world from an earlier 3.0.0 test build, which had no record of its Forge mods, opened with the same mods without a backup or a loss, and taking a mod out after that made a backup. When the mod was already gone at that first start, there was no backup and its content was lost, so follow "Before You Update". On 26.3 only, a world from 2.6.1 was backed up once at its first start, because two of its mods are installed but not loaded, and a world whose `backups` folder could not be written stayed closed. This was not run on 26.1 or 26.1.1, on a dedicated server or on Windows.
- Windows 11 and Java 25: root `check`, `build-logic` `check`, `installerDistributions`, and `serverInstallTest` on all nine versions. `compatibilityMatrix` ran on all nine versions and `compatibilityCorpus` on 26.2. All passed; on 26.1 and 26.1.1 one scenario with an outdated expectation was corrected and rerun alone.
- Forge mods beside NeoForge (2026-12-26), counting the mod files a player installs; nested jars are not counted, and CrashAssistant and CustomSkinLoader are out of scope. 37 of 37 run on 26.3, 35 of 35 on 26.2, 30 of 32 on 26.1.2, 19 of 30 on 26.1.1 and 18 of 30 on 26.1. The pre-launch check and a client window that joined a world gave the same result for every file. On a test server, which leaves out client-only mods, 29, 28, 25, 15 and 14 of them ran. The windows ran on Linux without a graphics card, so they say nothing about how a mod looks or plays.
- MinecraftForge itself ran the corpus on all five versions before Balm, Fusion for 26.3 and SuperMartijn642's Core Lib for 26.3 joined it. On 26.1 and 26.1.1 it leaves out nine mod files that need a newer Forge, which are among those left out above.
- Forge registry recovery and migration were checked on disposable 26.2 worlds. On Windows 11 with a graphics card, `corpusForgeOnNeoForgeClient`, `corpusNeoForgeClient` and `launcherProfileNeoForgeTest` ran once each on 26.3 on 2026-12-26 and passed; the display fixes above came later. The manual checks have not been done.

## 2.6.1 — 2026-12-12

### Summary

Plexus Mod Loader 2.6.1 lets Prism Launcher download Fabric and NeoForge mods into a Plexus instance, which it refused before.

### Improvements & Fixes

- Prism Launcher offers mod downloads only for an instance with a mod loader it knows, so an instance exported by 2.6.0 showed "Missing Mod Loader" and took mods only by hand. The Prism export now adds two empty components, "Fabric mods (via Plexus)" and "NeoForge mods (via Plexus)". By Prism's source, they make "Download mods", "Check for updates" and "Change version" open for Fabric and NeoForge mods. They add nothing to the launch (ADR-0062 item 9).
- Export the instance again to get them. Don't use "Change version" or "Revert" on these two components in Prism: that would put the real loader in their place.
- Not tried in Prism Launcher yet: that the download dialog opens and lists Fabric and NeoForge mods, which build Prism picks when a mod has both, updates, dependency downloads such as Fabric API, "Revert" and "Change version" on the components, no conflict warning, and that the instance still starts with them. Until a player confirms these, putting mods into the instance's `minecraft/mods` folder stays the safe way.

### Known Limitations

- No Quilt or Forge component: Quilt would make Prism download Quilted Fabric API in place of Fabric API, and Forge mods on Minecraft 26.1 and later run only behind an experimental switch.

### Verification

- Windows 11 and Java 25: `:plexus-installer:test` and root `check`. An `install-prism` ZIP for Minecraft 26.3 was opened and its five files read.
- The real-mod corpus, client windows and manual QA did not run (a patch release, decided 2026-12-05).

## 2.6.0 — 2026-12-11

### Summary

Plexus Mod Loader 2.6.0 can be played from Prism Launcher: the installer writes an instance that Prism imports, for Minecraft 26.1 to 26.3.

### What's New

- Export a Prism Launcher instance with `install-prism --minecraft <version> --output <file>.zip`, or with "Export for Prism Launcher..." in the installer window's advanced options (ADR-0062). Import it in Prism with Add Instance > Import. Forks that read the same files, such as FreesM Launcher, should import it as well, but that has not been tried.
- The instance carries no Minecraft file. Prism downloads Minecraft and Java 25 itself, the Plexus Mod Loader jars from `https://www.plexusmc.net/maven/` and the other libraries from Maven Central, and checks each jar's SHA-1.
- Minecraft 26.1, 26.1.1, 26.1.2, 26.2 and 26.3 only. Older versions are refused with the supported list, because their game jar must be remapped on the player's computer first; install them into the Minecraft Launcher.

### Known Limitations

- One instance was imported and started in Prism Launcher 12.0.0 on Windows, for Minecraft 26.3. 2.6.0 was not published yet, so that instance pointed at the 2.5.0 jars. The game started and closed normally with no `PLEXUS-` error code. Not tried yet: an instance of 2.6.0 itself, mods in the instance's `mods` folder, Minecraft 26.1 to 26.2, and FreesM Launcher 3.0.0, whose Ely.by and authlib-injector accounts change the launch.
- Prism does not know Plexus Mod Loader as a mod loader, so its mod browser does not filter for it. Put mods into the instance's `minecraft/mods` folder.

### Verification

- Windows 11 and Java 25 on `f2ddad82`: root `check --rerun-tasks`, `build-logic` `check`, the installer build, the headless suite and `serverInstallTest` on all nine supported versions.
- `install-prism` made a three-file ZIP with no game jar for each of 26.1 to 26.3 and refused 1.20.1, 1.20.4, 1.21.1 and 1.21.11. The release workflow checks every library's SHA-1 against the public Maven repositories before it publishes.
- The real-mod corpus, real-jar tests, client windows and the rest of the manual QA did not run for this release.

## 2.5.0 — 2026-12-11

### Summary

Plexus Mod Loader 2.5.0 names the mods behind an error, in the log and through a new PREVIEW API, lets Sodium act as the FRAPI renderer when Fabric API runs beside it on NeoForge 26.2 and 26.3 clients, and widens the experimental Forge on NeoForge opt-in, which stays off by default.

### What's New

- Name the mods behind an error (`ADR-0055`). Plexus Mod Loader indexes every file it hands to a class loader while it discovers mods, so a class is traced to the mods its file declares, with a precision: `EXACT`, `FILE` (one file, several mods), `GENERATED` (made by a bridge's transformer) or `UNKNOWN`. Nested and translated copies are listed under the file you installed. The `PLEXUS-EVENT-001` and `PLEXUS-BOOTSTRAP-007` lines and launch failures now end with the mods on the stack, including the Mixins that merged a method on it and the transformation rules that target it. The index is written to `.plexus/startup-report.json` (`attributionIndex`).
- Let Plexus Mods ask the same question through `ModContext.attribution()` (PREVIEW): `ownerOf(Class)` and `ownersOf(Throwable)`.
- List the mods behind each class in `.plexus/transformation-report.json` (`ownerModIds`) and in the "Transformed" log line, for classes read from the transformation cache too.
- List the classes a loader bridge changed in the same report (`bridgeTransformedClasses`): the bridge transformer, the Mixins whose methods were merged in, and the mods those Mixins come from. Mixins that a Forge or NeoForge host applies itself are not listed.
- Leave Plexus Mod Loader out of the mods on the stack when it only called the mod that failed. It is still named when its own code threw.
- Attribute Forge mod classes on 26.x, whose module locations are `jar:file:...!/` URLs. They were `UNKNOWN` before.
- Attribute NeoForge mods that run from a jar nested in their own, as Sodium's NeoForge build does, from the copy FML extracts.
- Let Sodium for NeoForge act as the FRAPI renderer when Fabric API's host modules run beside it on 26.2 and 26.3 clients (ADR-0025 addendum). With it on, Sodium's `sodium-frapi.mixins.json` applies, Indigo does not register, and Sodium's FRAPI registrar and model emitter are enabled. One check before launch reads Sodium's jar and the transformation plan. If anything does not match, all three changes stay off and the log gives the reason (`PLEXUS-COMPAT-232`). Unit tests cover this with a built jar. Client runs using real Sodium on 26.2 and 26.3 selected Sodium and left Indigo inactive.
- Forge on NeoForge stays experimental and off by default (`-Dplexus.forgeOnNeoForge=on`, Minecraft `26.1` to `26.3`). This release passes more of Forge's events on from NeoForge's, checks more Mixin and MixinExtras injectors against NeoForge's patched game, runs Forge mods nested in Forge mods, and constructs client mods that read `Minecraft` where MinecraftForge constructs them (ADR-0051 decisions 25 to 63). With the project's Forge corpus on Minecraft `26.3`, 18 Forge mod files run on NeoForge's game test server and 15 of 38 pass the client check without a window; real MinecraftForge runs 30 of the 38. The changelog lists each change.

### Improvements & Fixes

- Leave out a Fabric or Quilt mod whose entrypoints use classes from one of its nested mods that is not loaded, with the new `PLEXUS-COMPAT-146`, and leave out the mods that need it. Before, such a mod loaded "in part" (`PLEXUS-COMPAT-124`) and stopped the game in `init` with `NoClassDefFoundError`, as Engination 2.1.3 and Moue's Milkshakes 1.4.1 did on 1.20.1. Quilt Loader refuses such a set of mods too (ADR-0048). A mod that only bundles the missing mod without using it from its entrypoints still loads with `124`. On a dedicated server, code that can only run on the client (a method that takes a client class of the game, and private lambdas only such methods call) does not count, so Scattered Shards 1.3.0 still loads there without its LibGui.
- Find an entrypoint class in a library that Plexus Mod Loader gives every mod, such as `MixinExtrasBootstrap::init`, which mods that nest MixinExtras 0.2 name as `preLaunch`. Additional Entity Attributes 1.7.4 and Simply Starminer 0.1.21 now load on 1.20.1; 2.4.3 left them out with `PLEXUS-COMPAT-119`.

### Forge on NeoForge (experimental)

- Entity model layer definitions a Forge mod registers with `ForgeHooksClient.registerLayerDefinition` go to NeoForge's map of the same kind, which NeoForge's game reads where MinecraftForge's reads Forge's. Other uses of `ForgeHooksClient` still leave the mod out (ADR-0051 decision 63).
- Forge's `TagsUpdatedEvent` is passed on in a client game from NeoForge's `TagsUpdatedEvent.ClientPacketReceived` on Minecraft `26.1.2` to `26.3`; on `26.1` and `26.1.1` the Forge mods that use it stay out with the reason named (ADR-0051 decision 62).
- Forge's `PlayerInteractEvent.RightClickBlock` is passed on from NeoForge's, and the cancellation result, block use and item use Forge's listeners set are written back to NeoForge's event (ADR-0051 decision 61).
- Forge mods nested in Forge mods with Forge's jar-in-jar now run as mods of their own, as MinecraftForge runs them, with the default config folder and each side's channel version test they may use (ADR-0051 decision 60). Cherished Worlds and its nested SpectreLib run on 26.3.
- The Mixin check now reads MixinExtras `@WrapOperation` and `@ModifyExpressionValue`, including a name pattern for the target method, captured target arguments, `@Local` parameters, and `require`/`allow` counts (ADR-0051 decision 59). TerraBlender, GlitchCore and BiomesOPlenty `26.3` pass the check against NeoForge's patched game.
- Forge's `ItemTossEvent` is passed on from NeoForge's, which both loaders post from the same toss hook (ADR-0051 decision 58). The 2.4.3 `forge-hello` drop probe had made `forgeOnNeoForgeHello` leave that mod out.
- Forge's `NewRegistryEvent` and `DataPackRegistryEvent.NewRegistry` are posted once from NeoForge's, and a Forge mod's `dataPackRegistry` adds the registry to NeoForge's event (ADR-0051 decision 57). TerraBlender now runs in the `26.1.2` and `26.2` server corpus; on `26.3` its MixinExtras mixins kept it out until decision 59. Forge registries made with `NewRegistryEvent.create` stay out of scope.
- The Mixin check now reads MixinExtras `@Local` on `@Inject` handlers, `@ModifyVariable`, and captured locals at a field access, so Ping-Wheel and Sound Physics Remastered pass the client pre-check (ADR-0051 decision 56).
- Pass Forge's `ItemTooltipEvent` on to Forge mods on Minecraft `26.1.2` under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 55). NeoForge `26.1.2.122`'s event has no tooltip display, so the host takes it from the event's item stack the way both patched games read it. Iceberg, durabilitytooltip, Advancement Plaques and Highlighter now run in the `26.1.2` server corpus (10 to 14 of 31 Forge mod files).
- Construct a Forge mod whose construction reads `Minecraft` inside `Minecraft`'s constructor, where MinecraftForge constructs its mods, on a client under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 54), instead of leaving it out. The host holds such mods back from FML's construct stage, together with the Forge mods that require them. At that point it opens NeoForge's registries, constructs the mods, sends Forge's `RegisterEvent` to their buses only, closes the registries and gives their key mappings the keys saved in `options.txt`. A failure there stops the game with FML's error. `-Dplexus.forgeOnNeoForge.lateConstruction=off` leaves such mods out as before. In the corpus this covers Simple Voice Chat on all five `26.x` versions and Mouse Tweaks on `26.1.x`. Both ran in client windows on all five versions; neither registers registry entries. When late mods add creative tabs, NeoForge's tab order is made again after emptying its private default tab list. Forge's key mapping event, which closes its bus after the first post when an early Forge mod listened, is opened again for the late mods. A test mod that registers a block, an item, a tab and a key mapping passed in a 26.2 window, and a 26.2 client that constructs it late joined a dedicated server and used the server's IDs.
- Pass Forge's GUI overlay layers and name tag event on to Forge mods in a NeoForge client under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 52). Layers a Forge mod adds in `AddGuiOverlayLayersEvent` are registered with NeoForge's GUI layers next to the matching vanilla layer, and NeoForge's name tag events give one Forge `RenderNameTagEvent` per entity. Simple Voice Chat, which these were for, did not run with this alone, because its constructor reads `Minecraft` before NeoForge has made it (see decision 54).
- On a client, leave out a Forge mod whose construction reads `Minecraft` under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 53), with `PLEXUS-COMPAT-229` and the call chain, instead of letting it stop the client at startup. NeoForge constructs mods before the client's `Minecraft` exists, and MinecraftForge after. The pre-launch check follows each `@Mod` class's construction within its jar; on the corpus Forge jars it names Simple Voice Chat (all five `26.x` versions), Mouse Tweaks and ModernUI (`26.1.x`). With them installed, the Forge on NeoForge client now reaches the world on all five versions. Decision 54 now constructs these mods instead; this rule applies when it is turned off.
- Keep a table of members MinecraftForge's patches add that NeoForge adds with another shape under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 50), and rewrite a Forge mod's call of one, as its class loads, to NeoForge's member of the same effect. The first entry is `MappedRegistry.unfreeze()`, which becomes NeoForge's `unfreeze(true)`; the game's classes are not changed.
- Skip a Forge mod's access transformer line that names a class or member the game does not have, and log one warning with the jar and the line (ADR-0051 decision 51), as both engines apply such a line to nothing. UniLib, CraftPresence, No Chat Reports and TerraBlender `26.1.1` now run in the Forge on NeoForge client where they were left out only for such lines.
- Pass Forge's client command registration and client reload listener events on to Forge mods in a NeoForge client under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 49), and let them use Forge's client command source. With them spark runs in the Forge on NeoForge client on all five `26.x` versions.
- On a client, skip an access transformer line whose method takes a client class the client does not have under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 48), as decision 40 already does for other game classes. Only a dedicated server, which lacks every client class, still names such a line.
- Offer Forge's mod container the jars built for Fabric or Quilt and Forge under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 46), as MinecraftForge runs them as Forge mods (CustomSkinLoader Universal). When the Forge checks leave such a jar out, it is left out: its other side does not run either, as on MinecraftForge, so no second Mixin starts next to FML's and a Fabric side that is only a stub, such as JourneyMap's, does not run.
- Check a Forge mixin into a class of the game's libraries, such as authlib or Brigadier, against that class instead of leaving the mod out under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 47). On MinecraftForge's game test server without Fabric mods, Forge's Mixin left such a class as it was and the mod ran on; No Chat Reports now runs in a 26.3 client.
- Answer Forge's permission API with NeoForge's under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 43). Forge mods' permission nodes become NeoForge nodes, so NeoForge's permission handler, or a permission mod's such as LuckPerms, decides for them; without one the answers are the nodes' defaults, as on MinecraftForge. Simple Voice Chat and spark now run on the game test server.
- Give FML a Forge mod jar without its service provider files that name no class the jar has (ADR-0051 decision 44), which NeoForge's FML refuses and MinecraftForge accepts (spark's relocated adventure files).
- Let Forge's dist cleaner choose the Forge mods' classes it cleans as it does on MinecraftForge (ADR-0051 decision 45). On a player's Forge it leaves a mod's classes alone, so a member marked `@OnlyIn` for the other side no longer stops a mod such as Simple Voice Chat.
- Let Forge mods name Forge's GUI layers (`ForgeLayer`, `ForgeLayeredDraw`) and client command handler (`ClientCommandHandler`, `ClientCommandSourceStack`) on a server under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 42). They behave there as on MinecraftForge's own server: the layers work, and the command source fails on a client class.
- Let Forge mods read the Forge and Minecraft versions from Forge's `ForgeVersion` and `MCPVersion` under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 41). They give the same values as on MinecraftForge. `ForgeVersion.getStatus` and `getTarget` are still left out.
- Stop leaving out Forge mods under `-Dplexus.forgeOnNeoForge=on` for access transformer lines that no Forge game could match (ADR-0051 decision 40): a member with an SRG name, or a method whose descriptor names a game class the game does not have. Both loaders skip such a line. TerraBlender now runs on the `26.1.1` game test server.
- Let Forge mods name Forge's `IClientItemExtensions` on a server under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 39). The interface fails to link on a server, on MinecraftForge's own server as well, so a mod uses it on a client only. Iceberg, Advancement Plaques and Highlighter now run on the `26.2` and `26.3` game test servers.
- Give Forge's loading mod list Forge's own records of the Forge mods' files under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 38), made with Forge's `mods.toml` parser and scan before FML starts. Forge mods may now read their files, dependencies and scan data through `ModList` and `LoadingModList`. Lookups of `forge`, `minecraft` and NeoForge mods answer `null`.
- Run Forge's own `RuntimeDistCleaner` on the classes of Forge mods under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 37), through a class processor of the host jar, so Forge's `@OnlyIn` behaves as on Forge. Forge mods may now name `OnlyIn`.
- Check the captured locals of a Forge mod's `@Inject` against NeoForge's patched game under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 36), at `HEAD`, `TAIL`, `RETURN` and calls, instead of leaving every such mod out. Forge mods may also use their own `FMLModContainer` through `FMLJavaModLoadingContext.getContainer` and Forge's log markers.
- Run Forge Config API Port under `-Dplexus.forgeOnNeoForge=on` on every `26.x` version (ADR-0051 decision 35). The mod carries a copy of NeoForge's config API for Forge, which stopped NeoForge with a module clash. When such copies match NeoForge's own classes, FML now gets the jar without them, and the mod links to NeoForge's real API. Copies that differ leave the mod out with `PLEXUS-COMPAT-229`.
- Run Forge mods whose `pack.mcmeta` NeoForge `26.1.0` and `26.1.1` would stop on, under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 34). Those releases now read such metadata as NeoForge `26.1.2` does, with Minecraft's fallback type. UniLib, CraftPresence and Sound Physics Remastered now run on the `26.1` and `26.1.1` game test servers.
- Run Forge mods with event network channels and `isRemotePresent` under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 32). The remote check is answered from NeoForge's channel negotiation, since Forge's own handshake does not run. On a server, Forge's client events no longer leave a mod out, as Forge never posts them there (decision 33). Ping-Wheel now runs on the `26.1`, `26.1.1`, `26.2` and `26.3` game test servers.
- Run Forge mods that nest plain libraries with Forge's jar-in-jar under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 30). NeoForge's FML loads the nested libraries itself. A mod is still left out when a nested jar is a mod, an FML jar, a loader service or has Mixin configurations, when a nested library has a class the host already has, or when another jar nests the same library with another version.
- Pass Forge's `ScreenEvent.MouseButtonPressed.Post` and `MouseButtonReleased.Post` on in a client game, with the result Forge's listeners set written back to NeoForge's event (ADR-0051 decision 31). With decision 30, libIPN `6.9.0` now runs on the `26.1.2` and `26.2` game test servers.
- Pass Forge's screen and input events on in a client game under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1` to `26.3`, ADR-0051 decision 29): 14 `ScreenEvent` and `InputEvent` events built from getters only (mouse button, drag and scroll, key pressed and released, `Closing`, and the input key, mouse button and scroll events), with cancellation passed back to NeoForge. `Opening`, `Init`, `Render`, `CharacterTyped`, `BackgroundRendered` and the mouse button `Post` events with a result are still left out. Verified in one `26.2` client window with a NeoForge test driver; the other releases were checked for the event shapes only.
- Check Forge mods' `@ModifyConstant` mixins against NeoForge's patched game (ADR-0051 decision 26): typed single-value `@Constant` entries (`int`, `float`, `long`, `double` or string), that each target method loads the constant, the handler's types and static modifier, and the `require` count (default the configuration's `injectors.defaultRequire`, else `1`) and `allow` limit. Other `@ModifyConstant` features still leave the mod out. Sound Physics Remastered runs on the `26.1.2`, `26.2` and `26.3` game test servers.
- Pass Forge's `ItemTooltipEvent` with the constructor shape of the running release (ADR-0051 decision 25): the 4-argument shape on `26.1` and `26.1.1` and the 6-argument shape on `26.2` and `26.3`; decision 55 added `26.1.2`. When a release has no shape for an event, only the Forge mods that name it (and the mods that require them) are left out with `PLEXUS-COMPAT-229`, with the event and what the shapes lack. durabilitytooltip runs on the `26.2` game test server.
- Add the test mods `forge-on-neoforge-tooltip`, `forge-on-neoforge-constant` and `forge-on-neoforge-constant-unfit` and the `26.x` `compatibilityMatrix` scenarios `forgeOnNeoForgeTooltip` and `forgeOnNeoForgeModifyConstant`.
- Keep block state IDs below the number of block states when NeoForge's registries are opened again for a Forge mod constructed late (ADR-0051 decision 54). Plexus Mod Loader applies NeoForge's frozen snapshot again after freezing (`RegistryManager.revertToFrozen()`), as 2.4.3 does for Fabric mods next to NeoForge (ADR-0026 31). Without it, a dedicated server's IDs could differ from those of a joining client.
- Call NeoForge's event getters that javac declares only as access bridges (`getMouseX()`, `getKeyEvent()` of the screen events, declared in package-private superclasses) when passing NeoForge events on to Forge mods (`ForgeEventGetters`, ADR-0051 decision 29). The host skipped every bridge method and could not pass these events on, although the pre-launch check said they hold.
- Leave out a Forge mod whose `mods.toml` says `clientSideOnly = true` on a dedicated server under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 28), as MinecraftForge's own discovery skips it there. Mouse Tweaks, EuphoriaPatcher and ShoulderSurfing are such mods; none of them ran on a server before.
- Add an opt-in diagnosis for Forge on NeoForge (ADR-0051 decision 27): with `-Dplexus.forgeOnNeoForge.diagnose=all` (or `corpusForgeOnNeoForge -PforgeOnNeoForgeDiagnose`), every check runs on every Forge mod of the launch and each mod gets one log line with all its reasons, not only the first check it fails. The mods that run are the same with or without it.

### Verification

- Windows 11 and Java 25: root check, build-logic check, installer build, headless version suites, real-mod corpus and server installation across all nine supported versions. The 1.20.1 Quilt corpus loaded 445 mods in the game test and 373 on a dedicated server.
- Real Forge and NeoForge jar tests passed. Automated client-window tests and dedicated server joins passed, with one late-sync join on each of the five 26.x versions. Official launcher CLI installation was checked in isolated directories on 26.3 and 1.21.11.
- The owner deferred manual game UI, SDK debugger and installer-window QA to 3.0.0. Those checks were not run for 2.5.0. Forge on NeoForge remains experimental and off by default.

## 2.4.3 — 2026-12-06

### Summary

Plexus Mod Loader 2.4.3 lets Plexus mods extend a system instead of replacing it, warns about NeoForge mods that name classes the running NeoForge lacks, and fixes block state IDs that ran past the state count when Fabric mods run next to NeoForge.

### What's New

- Let mods extend a system instead of replacing it (`ADR-0056`). A mod lists extension classes under `extendsSystems` in `plexus.mod.json` and requests the capability `system.provider.extend`. Any number of mods may extend the same point, and Plexus Mod Loader calls their extensions around whichever implementation is active, so a replacement cannot drop them. The order is fixed before start: `before` and `after`, then mod dependencies, then mod ID. An extension that throws while the game runs is turned off on its own (`PLEXUS-SYSTEM-011`). New PREVIEW types: `SystemExtension`, `GameBrandExtension`.
- Split systems into points that are replaced one by one: a `replacesSystems` entry may name a `point`, and an entry without one still replaces the whole system, so existing mods keep working. `plexus:game_brand` has one point, `brand`, and now accepts extensions there.
- Let systems require other systems. Plexus Mod Loader creates them in that order, a provider can look up only the systems its system requires (`SystemContext.systems()`), and implementations that implement the new `SystemLifecycle` start before any mod entrypoint and stop after the mods' shutdown tasks, in reverse order.
- List every system point in `.plexus/startup-report.json` with its extensions in call order, and log each extension at start.
- Warn with `PLEXUS-COMPAT-231` when a NeoForge mod names NeoForge classes that the running NeoForge release does not have (for example 26.1 Lambda Dynamic Lights on NeoForge 26.1.0.19-beta). The mod still loads, as under NeoForge, but may stop with `NoClassDefFoundError` where it uses them (ADR-0026 29).
- Give the less common codes their own one-line reason in the mod list and the not-loaded notice: a loader that does not run in this game, MinecraftForge with NeoForge, another Minecraft or Java version, a damaged mod file, game code changes that cannot be applied, host class copies that do not match, failed name translation, and Quilt mods that load only when needed.

### Improvements & Fixes

- Fix block state IDs when Fabric mods run next to NeoForge (ADR-0026 31). Opening NeoForge's registries for the Fabric mods and freezing them again baked the block registry a second time, and every state's ID ended up the state count higher (on 26.2, 32366 states with a highest ID of 64731). Plexus Mod Loader now applies NeoForge's frozen registry snapshot again afterwards, as NeoForge does when a client leaves a world, so the IDs start from 0 again.
- Run the Minecraft 1.20.1 Quilt corpus with QSL (Quilted Fabric API 7.7.0). `corpusQuilt` loads 440 mods (was 190) and `corpusQuiltServer` loads 372 (was 192). Mods that stop a server with QSL are left out with their reasons, most checked against real Quilt Loader. CristelLib 1.1.2 stays out because of a Plexus Mod Loader limit: QSL's resource loader Mixin does not reach `PackResources` when CristelLib is installed.
- `quiltLoaderReference` runs real Quilt Loader on versions before 26.1 too (the obfuscated server jar with FabricMC's intermediary), and `-PquiltReferenceWith` and `-PquiltReferenceOnly` pick the jars to compare.
- Check Forgified Fabric API next to NeoForge 26.2 in the corpus run (`neoForgeForgifiedFabricApiGameTest`). A Fabric mod's recipes behind Fabric conditions load as with Fabric API, from the data pack Plexus Mod Loader has added since 2.1.9. Two results differ from Fabric API: a chest's `PlayerBlockBreakEvents.AFTER` gets no block entity, and an `ALLOW_ENCHANTING` refusal does not reach the enchanting table. Both come from Forgified Fabric API's own code, and Plexus Mod Loader leaves them as they are.
- Ask again after 2, 5 and 10 seconds when a pinned download (MinecraftForge, Fabric API, intermediary mappings, the server installer's files) answers HTTP 404, 408, 429 or 5xx. A short Forge Maven outage no longer leaves the Forge mods out with `PLEXUS-COMPAT-206`; an outage longer than about 17 seconds still does.
- Give FML's Java language loader the version NeoForge's class path gives it (`11.0`, not the file name's `11.0.16`), so a `loaderVersion` range between the two behaves as under NeoForge and matches the `PLEXUS-COMPAT-217` check.
- Check a MinecraftForge mod's Mixin configurations as Forge's Mixin 0.8.7 finds them: a configuration shipped by another installed jar keeps the mod, and a `MixinConfigs` name with `.json@`, which Mixin refuses, leaves the mod out with `PLEXUS-COMPAT-209`.

### Release Workflow

- Announce each new release in the project's Discord channel with a bot (`.github/scripts/announce-discord.py`).

### Verification

- Release verification (`2026-12-05` to `2026-12-06`, Java 25, Windows 11, source `8abdb536`): `check --rerun-tasks` (588 s), `build-logic` `check`, the headless suite and `serverInstallTest` on all 9 versions, `compatibilityCorpus` on all 9 versions, `neoForgeFabricGameTest` on 26.2 (highest block state ID 32365 of 32366 states), `corpusFabricNeoForge` on 1.21.1 and 1.20.4, and `realJarTests` passed. Corpus counts match 2.4.2 apart from the QSL change on 1.20.1 and tasks added since. A stalled download failed one 26.1 corpus task once and it passed on rerun; `ForgeInjectionPointsTest` was fixed to run against a real Forge client jar (`cf8514db`, `8ae56ba5`, test only). No client window task ran.

## 2.4.2 — 2026-11-29

### Summary

Plexus Mod Loader 2.4.2 adds one mod list for every loader's mods, opened from the title screen or the NeoForge and Forge mods screen, and makes the notice of mods that did not load name only the mods you added, by name, with an error code and a one-line reason.

### What's New

- Add a mod list that shows every mod Plexus Mod Loader ran or found in this launch, whatever its loader (Plexus, Fabric, Quilt, Forge, NeoForge), with its version, a loader badge and whether it runs; mods that do not run show their `PLEXUS-*` code and a one-line reason, and mods bundled in another mod sit under it (`ADR-0060`). Open it with the Plexus Mods button at the top left of the title screen or the top right of NeoForge's and Forge's own Mods screen, or with the Mod list button on the notice.
- Name each mod you installed that did not load in the title-screen notice by its display name, version and loader, with its code and a one-line reason (for example `Mod Menu 11.0.5 (Fabric) - PLEXUS-COMPAT-224: Plexus Mod Loader cannot run it on the game as NeoForge patches it yet`). The notice names up to six mods and points to the mod list for the rest. English and Korean texts.

### Improvements & Fixes

- Keep expected exclusions out of the notice and the title and loading-screen counts: modules bundled in an installed mod (such as the Fabric API modules left out next to NeoForge 21.1), mods for the other side, other copies of a mod, and mods the host's own build replaces now show only in the mod list and in `logs/latest.log` (`ADR-0060`). The log keeps every line it had.
- Count a Fabric mod for Minecraft 1.20.1, 1.20.4, 1.21.1 and 1.21.11 as installed when it runs from its copy translated to Mojang's names. Before, such a mod that did not load (Zoomify without Fabric API, `PLEXUS-COMPAT-111`) got no notice, and loaded ones were counted as bundled on the title screen.
- Wrap the notice to the window so that it stays readable in narrow windows (checked in 9:16 windows of 506x900 and 360x640 on 1.21.1). When the text does not fit the window's height, the list of mods stops with a pointer to the mod list.

### Verification

- Release verification (`2026-11-28` to `2026-11-29`, Java 25, Windows 11, source `fc048aac`): `check --rerun-tasks` (333 s), `build-logic` `check` (34 s), the headless suite, `serverInstallTest`, and `compatibilityCorpus` on all 9 versions, and 36 client window tasks (the 34 of earlier releases plus `neoForgeModCountClient` on 26.2 and 26.3) passed on the first run. Corpus load / not-loaded counts match 2.3.2, 2.4.0 and 2.4.1 for every task. The notice, the mod list and both Plexus Mods buttons were checked in real 1.21.1 NeoForge windows with Fabric mods, at 1600x900, in 9:16 windows of 506x900 and 360x640, and in Korean.

## 2.4.1 — 2026-11-24

### Summary

Plexus Mod Loader 2.4.1 lets the experimental Forge on NeoForge opt-in (`-Dplexus.forgeOnNeoForge=on`, Minecraft 26.1 to 26.3) load data-only (`lowcodefml`) Forge mods and answer Forge's `ModList.getMods()`, and fixes a false access transformer rejection and a pack metadata crash on 26.1, so more corpus Forge mods start server side (8 of 33 on 26.2, up from 5).

### What's New

- Load data-only (`lowcodefml`) Forge mods under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`, ADR-0051 decision 23, commit `c3cf9723`): `ForgeOnNeoForgeLibraries.languageReasons` keeps `lowcodefml` jars and `ForgeModsToml.translate` drops `modLoader`/`loaderVersion` so NeoForge's FML loads them with its default language loader and its own mod container for resources and data (logging `"Forge on NeoForge: <jar> is a data-only mod (modLoader lowcodefml); NeoForge's FML loads it with its own mod container, for its resources and data (ADR-0051 23)"`). Such mods are not in Forge's `ModList`, while the runtime summary line `"NeoForge's FML runs N MinecraftForge mod file(s) with Forge's own mod container"` still counts them.
- Support Forge's `ModList.getMods()` under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`, ADR-0051 decision 24, commit `fce05e9d`): `ForgeModInfosPatch` rewrites the single `getstatic SORTED_LIST` in `fmlcore`'s `ModList.getMods()` to `invokestatic ForgeModListHooks.mods()Ljava/util/List;` (with a pre-launch check requiring exactly one read, else leaving out all Forge mods with `"Forge's ModList cannot be set up"`), returning the mod infos of Forge containers held by Forge's `ModList` after `ForgeModList.publish` (empty before), and `ForgeOnNeoForgeScope` allows `ModList.getMods`.

### Improvements & Fixes

- Skip all `ModLinkVerifier.CLIENT_PACKAGES` (`client`, `realms`, `blaze3d`, `renderpearl` for `26.3`, `realmsclient`) instead of only `net/minecraft/client/` and `com/mojang/blaze3d/` in `ForgeOnNeoForgeAccessTransformers` on dedicated servers (commit `a3e6299b`), fixing false-positive rejections such as `CraftPresence` `2.7.1`'s `accesstransformer.cfg` targeting `com.mojang.realmsclient.RealmsMainScreen`.
- Add `ForgePackMetadataCheck` to `ForgeOnNeoForgeLibraries.check` (commit `819310c8`): on NeoForge releases whose `ResourcePackLoader.readMeta` has no `com/google/gson/JsonParseException` catch (`26.1.0.19-beta`, `26.1.1.15-beta`; unlike `26.1.2.122`, `26.2.0.93`, `26.3.0.98`), leave out under `PLEXUS-COMPAT-229` Forge mods whose `pack.mcmeta` declares `min_format` (and `max_format`) overlapping formats 17 to 81 without `supported_formats` (and their dependents), avoiding `JsonParseException` crashes on `26.1` (`UniLib` 1.2.1, `CraftPresence` 2.7.1) and leaving out `Sound Physics` 1.5.2 on `26.1`/`26.1.1`. Only this rejection is checked.
- Exclude multi-loader `cwb-*.jar` from `corpusForgeOnNeoForge` across all `26.x` versions (commits `c3cf9723`, `819310c8`) because its NeoForge entry (`CWB$NeoForge`) loads `com.mojang.blaze3d.platform.Window` on the server (`NoClassDefFoundError`) at mod construction.

### Verification

- Unit tests and `check`: root `check` at `a3e6299b` passed (exit 0, 110 s; Gradle 967 actionable tasks, 221 executed, 99 from cache, 647 up-to-date), and `:plexus-bridge-forge:test` passed at `819310c8`. New and updated tests include `ForgeModsTomlTest.aLowCodeModGetsFmlsDefaultLanguageLoader`, `ForgeOnNeoForgeLibrariesTest.aLowCodeModIsKept`, `ForgeModInfosPatchTest` (2 tests: `26.2` and `26.3` `fmlcore`), `ForgeOnNeoForgeScopeTest` (28 tests), `ForgeOnNeoForgeAccessTransformersTest.realmsClassesAreClientOnly` (7 tests), and `ForgePackMetadataCheckTest` (7 tests).
- Server-side integration and corpus runs (game test server only, Java 25, Windows 11, `2026-11-23`; no client window run):
  - At `a3e6299b`: `26.2` (`compatibilityMatrix`, `corpusForgeOnNeoForge`, `forgeOnNeoForgeDungeonsAndTaverns`, `forgeOnNeoForgeChunky`, `forgeOnNeoForgeNoChatReports`, exit 0, 1021 s), `26.3` (same tasks, exit 0, 1036 s), `26.1.2` (23 Forge on NeoForge and corpus scenarios, exit 0, 807 s), and `26.1`/`26.1.1` (22 Forge on NeoForge scenarios including `forgeOnNeoForgeDataOnly`, `forgeOnNeoForgeDungeonsAndTaverns`, `Chunky`, and `NCR` passed).
  - At `819310c8` (run `s5`): `corpusForgeOnNeoForge` passed on `26.1` (exit 0, 74 s), `26.1.1` (exit 0, 64 s), and `26.2` (exit 0, 75 s).
  - Final re-run at `819310c8`: on `26.1` and `26.1.1`, the 19 Forge on NeoForge scenarios of `compatibilityMatrix` plus `corpusForgeOnNeoForge`, `forgeOnNeoForgeDungeonsAndTaverns`, `forgeOnNeoForgeChunky`, and `forgeOnNeoForgeNoChatReports` passed (23 each, 882 s and 884 s), with 4 corpus Forge mods running on each; root `check` passed (33 s).
  - Server-side `corpusForgeOnNeoForge` Forge mods running (baseline `7a4f26f5` -> after): `26.1` `3/30` -> `4/30` (`+ dungeons-and-taverns 5.2.0`), `26.1.1` `3/30` -> `4/30` (`+ dungeons-and-taverns 5.2.0`), `26.1.2` `4/30` -> `5/30` (`+ dungeons-and-taverns 5.2.0`), `26.2` `5/33` -> `8/33` (`+ dungeons-and-taverns 5.3.2`, `UniLib 1.2.1`, `CraftPresence 2.7.1`), `26.3` `4/31` -> `7/31` (`+ dungeons-and-taverns 6.0.2`, `UniLib 1.2.1`, `CraftPresence 2.7.1`). `UniLib` and `CraftPresence` construct and disable themselves on the server (`"Disabling UniLib, as it is client side only."`, `"Disabling CraftPresence, as it is client side only."`), as under MinecraftForge; their client side was not run.
- Release verification (`2026-11-23` to `2026-11-24`, Java 25, Windows 11, source `e56ff418`): `check --rerun-tasks` (539 s), `build-logic` `check` (57 s), the headless suite, `serverInstallTest`, and `compatibilityCorpus` on all 9 versions, and all 34 client window tasks passed. Corpus load / not-loaded counts match `2.4.0` for every task, and the new `forgeOnNeoForgeDungeonsAndTaverns` passed on every `26.x` version. `gameTests` on `26.1.1` timed out once on `native_showcase:swimming_mob_swims_under_water` and passed on a rerun (97 required tests).

## 2.4.0 — 2026-11-23

### Summary

Plexus Mod Loader 2.4.0 extends the experimental Forge on NeoForge opt-in (`-Dplexus.forgeOnNeoForge=on`, Minecraft 26.1 to 26.3) with broader Forge event forwarding, `ForgeRegistries` views, extension-method override checks, `@Mod.EventBusSubscriber` support, Forge mod configs and config screens in NeoForge's mod list, lifecycle `enqueueWork`, and play-phase `SimpleChannel` networking over NeoForge payloads.

### What's New

- Forward 10 more NeoForge game events to Forge mods under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`), raising `ForgeEventPairs` to 20 pairs (16 installed on a server, 20 in a client via `Where.ANY` and `Where.CLIENT` gated on `PlexusFml.isClient()`): `PlayerEvent$PlayerLoggedInEvent`, `PlayerEvent$PlayerLoggedOutEvent`, `PlayerEvent$PlayerRespawnEvent`, `PlayerEvent$PlayerChangedDimensionEvent`, `TickEvent$PlayerTickEvent$Pre`/`$Post`, and client-only `TickEvent$ClientTickEvent$Pre`/`$Post` (only after `Minecraft.gameLoadFinished` is true) and `TickEvent$RenderTickEvent$Pre`/`$Post`.
- Forward NeoForge's `AddServerReloadListenersEvent` to Forge's `AddReloadListenerEvent` in `ForgeReloadListeners`, passing `getServerResources().fullRegistries().lookup()` (exposing pre-reload tags rather than `lookupWithUpdatedTags()`), unwrapping Forge's `WrappedStateAwareListener.wrapped()` via core reflection, adding each listener under `plexus_forge_on_neoforge:reload_listener_<n>` while skipping duplicate listener instances, and leaving out mods that call `AddReloadListenerEvent.getConditionContext`.
- Forward NeoForge's `RegisterKeyMappingsEvent` to Forge's `RegisterKeyMappingsEvent` once per NeoForge event on clients in `ForgeKeyMappings`, reading NeoForge's private `options` field with core reflection so Forge mods can register key bindings into `Options.keyMappings`.
- Patch `ForgeRegistries.<clinit>` with `ForgeRegistriesPatch` (applied by `NeoForgeGameHost` to Forge's universal module next to `ForgeRegistryObjectPatch` via `PatchedClassReference`) under `-Dplexus.forgeOnNeoForge=on` on Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`, redirecting `init()` to `ForgeRegistryHooks.initForgeRegistries()` and each `active(ResourceKey)` call to `ForgeRegistryHooks.gameRegistry(Object)Object` plus `checkcast IForgeRegistry` without writing Forge's private state or copying Forge code.
- Back patched `ForgeRegistries` built-in registry fields with `ForgeRegistryView`, a `java.lang.reflect.Proxy` implementing `IForgeRegistry` that lazily resolves `BuiltInRegistries.REGISTRY.getValue(key.identifier())` via public `MethodHandles`, supporting `DeferredRegister.create(IForgeRegistry, String)` and answering `getRegistryKey`, `getRegistryName`, `getValue`, `getKey`, `containsKey`, `containsValue`, `isEmpty`, `getKeys`, `getValues`, `getEntries`, `getResourceKey`, `getHolder` (by key, by name, or by value), `getDefaultKey`, iteration, and `Iterable` default methods (throwing `UnsupportedOperationException` with `PLEXUS-COMPAT-229` on unanswered members and `IllegalStateException` with `PLEXUS-COMPAT-229` for keys not in `BuiltInRegistries`).
- Add `ForgeOnNeoForgeExtensions` (`plexus-runtime-impl`, compat) and run it from `ForgeOnNeoForgeLinks.check` under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`): reads Forge's top-level `IForge*` extension interfaces in `net/minecraftforge/common/extensions/` and `net/minecraftforge/client/extensions/` from the loader jar containing `net/minecraftforge/common/extensions/IForgeItem.class` (resolving each game class from `self()`, or `TARGETS_WITHOUT_SELF` for the 9 interfaces without one) and leaves out a Forge mod under `PLEXUS-COMPAT-229` when a non-`@Mixin` class declares an instance method matching an extension method's name and descriptor whose game class is among its supertypes and no game or NeoForge class (`net/minecraft/`, `com/mojang/`, `net/neoforged/`) among those supertypes declares that name and descriptor, reporting `<n> override(s) of Forge extension methods that <host>'s game does not call: <Class>.<method> overrides <IForgeX>.<name><descriptor>, which only MinecraftForge's patch adds to <GameClass>; NeoForge's game does not call it`. No calls or overrides are rewritten, and capabilities (`net/minecraftforge/common/capabilities/*`, `AttachCapabilitiesEvent`) stay left out.
- Register Forge `@Mod.EventBusSubscriber` classes under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`) via `ForgeEventSubscribers` (host), which builds Forge's `ModFileScanData` from NeoForge's scan data (`@Mod` and `@Mod.EventBusSubscriber` annotations with values, lists, and maps copied and `net.neoforged.fml.loading.modscan.ModAnnotation$EnumHolder` converted to `ModFileScanData$EnumData`) and passes it from `ForgeLanguageLoader.loadMod` through `ForgeModContainer.create` to Forge's `FMLModContainer` so Forge's `AutomaticEventSubscriber.inject` registers subscribers during mod construction.
- Patch `Mod.EventBusSubscriber.Bus.<clinit>` with `ForgeEventBusPatch` (Forge bridge, applied by `NeoForgeGameHost` through `PatchedClassReference` to the module with package `net.minecraftforge.fml.common` in Forge's `javafmllanguage` jar), replacing the single `invokestatic Bindings.getForgeBus()` call with `invokestatic ForgeEventBusHooks.forgeBus()` (`() -> BusGroup.DEFAULT`, same descriptor, length, and stack map frames; refusing any other call count with `IllegalStateException` / `PLEXUS-COMPAT-229`) so `Bus` initialization does not fail on `Bindings.<clinit>` reading `FMLLoader.moduleLayerManager`.
- Forward NeoForge's `FMLConstructModEvent` to Forge's `FMLConstructModEvent` (`ModLoadingStage.CONSTRUCT`) in `ForgeModContainer` right after `constructMod()`, and forward 7 more NeoForge game events in `ForgeEventPairs` under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`), bringing totals to 20 game events on a server and 27 in a client: client-only `ClientPlayerNetworkEvent$LoggingIn`, `$LoggingOut`, and `$Clone` (`Where.CLIENT`), plus `ServerAboutToStartEvent`, `LevelEvent$Load`, `LevelEvent$Unload`, and `PlayerEvent$Clone`; allow these in scope, stop leaving out `ServerLifecycleEvent.BUS`, and leave out `LevelEvent.BUS` (`Save`, `CreateSpawnPosition`, and `PotentialSpawns` are not forwarded).
- Run Forge mods' `CLIENT`, `COMMON`, and `SERVER` configs through Forge's own `ConfigTracker`, `ModConfig`, `ConfigFileTypeHandler`, and `ForgeConfigSpec` under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`): `ForgeConfigPatch` patches Forge's `fmlcore` jar via `PatchedClassReference` to redirect `Bindings.getConfigConfiguration()` to `ForgeConfigHooks.configConfiguration()` and `FMLConfig.getConfigValue(FMLConfig$ConfigValue)` to `ForgeConfigHooks.defaultConfigPath(Object)` (returning NeoForge's `FMLConfig.defaultConfigPath()`, with `ForgeOnNeoForgeLibraries` declining every Forge mod with `PLEXUS-COMPAT-229` and `config hooks missing: ...` if either call count is not 1); `ForgeConfigs` loads `CLIENT` (on clients) and `COMMON` once before the first `FMLCommonSetupEvent` under a lock and loads/unloads `SERVER` configs from `getWorldPath(LevelResource.ROOT)/serverconfig` on `ServerAboutToStartEvent` (`HIGH`) and `ServerStoppedEvent` (`LOW`); `ForgeEnvironment` sets `FMLLoader`'s private static `production` to `true` (verified by `ForgeEnvironmentCheck`); scope allows the config classes, registration methods, `FMLEnvironment.production`, and `FMLLoader.isProduction` while leaving out `ConfigTracker` and `ModConfig.acceptSyncedConfig` (server-to-client sync, `loadDefaultServerConfigs`, and exit `forceUnload` are not implemented).
- Expose Forge mods' `ConfigScreenHandler$ConfigScreenFactory` to NeoForge's mod list under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`) by overriding `ForgeModContainer.getCustomExtension` for NeoForge's `IConfigScreenFactory` with `ForgeConfigScreens` (`java.lang.reflect.Proxy` using `MethodHandles.publicLookup()` to invoke `screenFunction().apply(Minecraft.getInstance(), parent)`), and allow `ConfigScreenHandler`, `ConfigScreenHandler$ConfigScreenFactory`, and `MinecraftForge.registerConfigScreen` in scope.
- Run work queued with Forge's `ParallelDispatchEvent.enqueueWork` under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`) by having the first Forge container in each stage queue `stage.getDeferredWorkQueue().runTasks()` onto NeoForge's `ParallelDispatchEvent.enqueueWork`, and allow `enqueueWork` in scope.
- Add test mod `forge-on-neoforge-config` (`forge_on_neoforge_config`) with `compatibilityMatrix` scenario `forgeOnNeoForgeConfig` (`26.x`) and `26.2` client window task `forgeOnNeoForgeClient`, extend `forgeOnNeoForgeEvents` for `ServerAboutToStartEvent`, `LevelEvent$Load`, `PlayerEvent$Clone`, `LevelEvent$Unload`, and `enqueueWork`, and add server-only scenario `forgeOnNeoForgeNoChatReports` (`26.x`, running `NoChatReports-FORGE-*.jar`, not in `compatibilityCorpus` until it passes).
- Add `GameModuleLayers.define(Configuration, List<ModuleLayer>, Predicate<String>)` (implemented by `GameClassLoader`, with the boolean overload delegating) so only selected named modules in a layer pass through class transformers (`a25f69b8`).
- Add play-phase Forge networking transform rules and game hooks under `-Dplexus.forgeOnNeoForge=on` (Minecraft `26.1`–`26.3`, ADR-0051 decision 22 as amended in `f4e2a4ef`; `bb953fd4`): `ForgeNetworkRules` (`plexus-bridge-forge`) defines three `RedirectCall` (`0`, `DISABLE_RULE`, both sides) `TransformRuleDefinition`s — `plexus:forge_channel_send_protocol` (`Channel.toVanillaPacket(Connection, Object)`: `Connection.getProtocol()` -> `ForgeNetworkHooks.connectionProtocol`), `plexus:forge_channel_validate_protocol` (`Channel.validate(...)`), and `plexus:forge_packet_distributor_server` (`PacketDistributor.getServer()`: `ServerLifecycleHooks.getCurrentServer()` -> `ForgeNetworkHooks.currentServer`) — backed by `ForgeNetworkHooks` in `plexus-game-v26_1`, `v26_2`, and `v26_3` (`connectionProtocol(Connection)` via `connection.getPacketListener().protocol()`, `IllegalStateException` without a listener; `currentServer()` set at the head of `MinecraftServer.createLevels` in `GameHooks.onCreateLevels` and cleared in `LifecycleHooks.onServerStopped`). `ForgeNetworkRules.missing(universal)` verifies exactly one call per target method before launch so `ForgeOnNeoForgeLibraries.mods` leaves out every Forge mod with `network hooks missing` (`PLEXUS-COMPAT-229`) on mismatch, and `NeoForgeGameHost` adds the three rules in `transformRules(gameLayerPackage)`, adds Forge's universal jar in `transformTargetJars()`, and transforms only `net.minecraftforge.forge` in the loader library layer when Forge mods are handed over.
- Carry play-phase Forge channels as NeoForge payloads in `ForgeNetworking` (NeoForge host jar, via `MethodHandles`/`MethodHandleProxies`, wired from `ForgeModContainer.constructMod`; `bb953fd4`, `f983e7fc`): on NeoForge's `RegisterPayloadHandlersEvent` (first Forge container to get it), registers each Forge channel from `NetworkRegistry.buildChannelVersions()` outside the `forge`/`minecraft` namespaces in name order via `registrar(String.valueOf(version)).optional().executesOn(HandlerThread.NETWORK).playBidirectional(new CustomPacketPayload$Type(name), StreamCodec.of(encoder, decoder), handler)` (`ForgePayload.write` encoder, remaining-bytes `ForgePayload.create(name, new FriendlyByteBuf(...))` decoder, handler writing a dataless payload into a new buffer for in-memory connections and dispatching `CustomPayloadEvent(name, payload, new CustomPayloadEvent$Context(connection), 0)` to `NetworkRegistry.findTarget(name).dispatch(event)` with a log line when unhandled; log `Forge on NeoForge: <n> Forge channel(s) carried as NeoForge payloads [<names>] (ADR-0051 22)`), registers client-side handlers on `RegisterClientPayloadHandlersEvent.register(Type, HandlerThread, IPayloadHandler)` on the network thread (`Forge on NeoForge: client handlers for <n> Forge channel(s) (ADR-0051 22)`), and calls Forge's public `LogicalSidedProvider.setServer` (NeoForge's `ServerLifecycleHooks.getCurrentServer()` per call) and on clients `setClient` (`Minecraft.getInstance()`) once via `installWorkQueues`.
- Allow play-phase Forge `SimpleChannel` networking APIs in `ForgeOnNeoForgeScope` (`ONLY_MEMBERS` converted to `Map.ofEntries`; `bb953fd4`, `05abe78b`): `ChannelBuilder` (`named`, `networkProtocolVersion`, `optional`, `acceptedVersions`, `simpleChannel`), `Channel` (`send`, `reply`), `Channel$VersionTest`, `Channel$VersionTest$Status` (named by `VersionTest` lambdas; the host does not consult version tests), `SimpleChannel` (`messageBuilder`, `build`, `send`, `reply`), `SimpleChannel$MessageBuilder` (`encoder`, `decoder`, `consumerMainThread`, `consumerNetworkThread`, `add`), `PacketDistributor` (`PLAYER`, `SERVER`, `ALL`, `with`, `noArg`), `PacketDistributor$PacketTarget`, `CustomPayloadEvent` (no members), and `CustomPayloadEvent$Context` (`getSender`, `isClientSide`, `isServerSide`, `enqueueWork`, `setPacketHandled`, `getPacketHandled`, `getConnection`).
- Read remaining Forge network payload bytes into a `byte[]` wrapped with `Unpooled.wrappedBuffer` instead of `ByteBuf.readBytes(int)` in the NeoForge host payload codec under `-Dplexus.forgeOnNeoForge=on` (`994245ed`), avoiding unreleased buffers allocated from the connection buffer's allocator.
- Gate Forge channel sends on peer channel support under `-Dplexus.forgeOnNeoForge=on` (ADR-0051 decision 22 second amendment, `7a7bfe9a`, `1ee0a299`): add four `RedirectCall` rules in `ForgeNetworkRules` (seven in all: `plexus:forge_distributor_player_channel`, `plexus:forge_channel_connection_channel`, `plexus:forge_distributor_all_channel`, and client-only `plexus:forge_distributor_server_channel`), game-layer hooks `ForgeNetworkHooks.sendIfChannel`/`broadcastIfChannel` and `client/ForgeNetworkClientHooks.sendIfChannel` (`26.1`, `26.2`, `26.3`), and `HostChannels` in `plexus-bridge-api` backed by NeoForge's `NetworkRegistry.hasChannel(Connection, ConnectionProtocol, Identifier)` and `ICommonPacketListener.getConnection()`, dropping messages for peers without the channel with a once-per-channel log (`Forge on NeoForge: messages on Forge channel <id> are not sent to a peer that does not have it (ADR-0051 22)`) while passing connections without NeoForge's payload setup.
- Replace `mods.toml` `[[mixins]]` entries in `ForgeModsToml.addMixins` with deduplicated manifest `MixinConfigs` entries only (`287708bb`) so FML does not abort on non-existent `mods.toml` `[[mixins]]` names that Forge ignores.
- Add the 26.x `corpusForgeOnNeoForge` scenario (`407803a1`, `da4d51ba`, not in `compatibilityCorpus`) running `neoforge-gametest-harness` with the corpus's Forge jars (excluding `notOnGameTestServer` and `brokenUnderForge`) on NeoForge's game test server under `-Dplexus.forgeOnNeoForge=on`.

### Improvements & Fixes

- Skip synthetic bridge methods when resolving event getters in `ForgeGameEvents.getter(Class, name)` and `ForgeEventPairCheck.missing` so player events resolve the specific `Player` getter instead of a `LivingEntity` or `Entity` bridge method.
- Add pre-launch hook checks `missingReloadListeners` and `missingKeyMappings` to `ForgeEventPairCheck` (invoked from `ForgeOnNeoForgeLibraries` before registration), declining all Forge mods with `reload listener event forwarding hooks missing: ...` or `key mapping event forwarding hooks missing: ...` if expected hooks are missing.
- Extend `ForgeOnNeoForgeScope` to allow `TickEvent$PlayerTickEvent` (+`$Pre`, `$Post`), `TickEvent$ClientTickEvent` (+`$Pre`, `$Post`), `TickEvent$RenderTickEvent` (+`$Pre`, `$Post`), `entity.living.LivingEvent`, `entity.player.PlayerEvent` and its four inner events, `AddReloadListenerEvent`, and `client.event.RegisterKeyMappingsEvent`, while keeping `AddReloadListenerEvent.getConditionContext` excluded.
- Pin `forge261`/`forge2611`/`forge2612` and `neoforge261`/`neoforge2611`/`neoforge2612` universal jars in `gradle/libs.versions.toml` with `forgeEventJars261`, `forgeEventJars2611`, and `forgeEventJars2612` test configurations so `ForgeEventPairCheckTest` checks every event pair, reload listener hook, and key mapping hook against all five 26.x releases, and add `ForgeOnNeoForgeScopeTest.theConditionContextOfTheReloadListenerEventIsNamed`.
- Update the `ForgeGameEvents` log line to report 16 events on a server and 20 in a client, and log reload listener and key mapping forwarding from `ForgeReloadListeners` and `ForgeKeyMappings`.
- Extend `ForgeEventPairCheck.missingRegistration` to verify that `ForgeRegistries.class` fits `ForgeRegistriesPatch` and `IForgeRegistry` declares the 15 answered methods (`ForgeRegistriesPatch.VIEW_METHODS`, name and descriptor), declining all Forge mods with `registry event forwarding hooks missing: ...` on failure.
- Extend `ForgeOnNeoForgeScope` to allow `IForgeRegistry` (the answered names plus `iterator`, `forEach`, and `spliterator`) and the 26 built-in registry fields of `ForgeRegistries`, while keeping `ForgeRegistries.BIOMES`, `PAINTING_VARIANTS`, the 9 `RegistryHolder` fields, `IForgeRegistry.register`/`tags`/`getSlaveMap`/`getCodec`/`getDelegate`/`getDelegateOrThrow`, `ForgeRegistry`, `NewRegistryEvent`/`makeRegistry`, `@ObjectHolder`, and `RegisterEvent.getForgeRegistry` excluded with `PLEXUS-COMPAT-229`.
- Add `ForgeRegistriesPatchTest` across all five Forge universal jars, expand `ForgeEventPairCheckTest.registrationHolds` to run on all five NeoForge/Forge release pairs (`26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`, with the negative test expecting the two new missing items), and update `ForgeOnNeoForgeScopeTest` (`forgeRegistryLookupsRun` and `forgeOnlyRegistriesAndUnansweredMembersAreNamed`).
- Add `ForgeOnNeoForgeExtensionsTest` (`plexus-runtime-impl`, made-up class files covering targets from `self()` and `TARGETS_WITHOUT_SELF`, shared NeoForge vs Forge-only overrides including subclasses of a mod class, skipping `@Mixin` classes and classes not extending the game class, and methods declared by the game class itself) and `ForgeExtensionTargetsTest` (`plexus-bridge-forge`, real Forge universal jars of all five releases verifying every extension interface has a game class—including public `self()` on `IForgeFont` and `IForgeLivingEntity` and `IForgeGpuTexture` without `self()` on Forge `26.3-66.1.0`, whose game class moved to `com/mojang/renderpearl/api/textures/GpuTexture`—and `IForgeItem` maps to `Item` with `getEntityLifespan`).
- Extend `forge-on-neoforge-registries` (F-N4 follow-up) to read every `IForgeRegistry` field of `ForgeRegistries` reflectively and call `isEmpty()` and `getDefaultKey()` on each, updating `forgeOnNeoForgeRegistries` to expect `[forge_on_neoforge_registries] ForgeRegistries fields without a game registry: [BIOMES, PAINTING_VARIANTS]` and `[forge_on_neoforge_registries] ForgeRegistries fields with a default key: [BLOCKS, CHUNK_STATUS, ENTITY_TYPES, FLUIDS, ITEMS, MEMORY_MODULE_TYPES, SENSOR_TYPES, VILLAGER_PROFESSIONS]`.
- Add a pre-launch check in `ForgeOnNeoForgeLibraries` requiring Forge's `javafmllanguage-*.jar` to contain exactly one `Bindings.getForgeBus()` call, declining every Forge mod with `event subscriber bus hook missing: ...` otherwise.
- Extend `ForgeOnNeoForgeScope` to allow `Mod$EventBusSubscriber` and `Mod$EventBusSubscriber$Bus` while continuing to check listeners' event classes and leaving out `FMLJavaModLoadingContext.get()` for mods' own calls.
- Add `ForgeEventBusPatchTest` against the pinned `26.2` and `26.3` `javafmllanguage` jars (test configurations `forgeEnvironment262`/`263`, catalog entry `forge263-javafmllanguage` added), checking redirection of the single call to the hook, unchanged method code lengths, and refusal of a patched class.

### Verification

- Extend `forge-on-neoforge-events` with player event, player tick, client/render tick, and `AddReloadListenerEvent` listeners plus a game-test-server mock player journey (join, tick, Nether teleport, respawn, remove), add the client-only `forge-on-neoforge-key-mapping` test mod, and update `forgeOnNeoForgeEvents`, `forgeOnNeoForgeLinkCheck`, and `forgeOnNeoForgeClient` expectations.
- Pass `:plexus-bridge-forge:test`, `:plexus-runtime-impl:test`, `spotlessApply`, test mod jars, `compileNeoForgeHostJava`, and root `check` (`26.3` default, `61 s`) on Java 25 and Windows 11 (`2026-11-22`, detached Gradle steps with `-Xmx3g --max-workers=4`, `>= 12 GB` free memory, `gradlew --stop` between steps).
- Pass all 13 headless Forge on NeoForge scenarios one version at a time on `26.1` (`393 s`), `26.1.1` (`436 s`), `26.1.2` (`431 s`), and `26.3` (`459 s`), and all 17 headless scenarios on `26.2` (`606 s`), with no failure on the first run (`forgeOnNeoForgeChunky`, full `compatibilityMatrix`, `compatibilityCorpus`, `serverInstallTest`, `build-logic check`, other window tasks, and benchmarks were not run).
- Pass the `forgeOnNeoForgeClient` client window scenario on `26.2` (`82 s`), verifying `20 NeoForge game event(s)`, `RegisterKeyMappingsEvent received`, `key mapping in the game's options: true`, `RenderTickEvent.Pre`/`Post`, `ClientTickEvent.Pre`/`Post`, `PlayerLoggedInEvent for PlexusDev`, `PlayerTickEvent.Pre`/`Post` on `SERVER` and `CLIENT`, `reload listener applied: prepared`, and `PlayerLoggedOutEvent for PlexusDev` on quit (client windows on `26.1.x` and `26.3` were not run).
- Add `test-mods/forge-on-neoforge-registries` (`forge_on_neoforge_registries`, compiled against Forge `26.2` API, `minecraft` `[26.1,27)`, Forge `[62,)`) and the `forgeOnNeoForgeRegistries` game-test-server scenario (with `neoforge-gametest-harness`, added to the 26.x `compatibilityMatrix` list), verifying `DeferredRegister.create(ForgeRegistries.ITEMS, ...)` registration (`forge_on_neoforge_registries:probe_item`), lookups through `ForgeRegistries.ITEMS`, `BLOCKS`, `MOB_EFFECTS`, `ENTITY_TYPES`, and `SOUND_EVENTS`, `All 1 required tests passed`, the world save line, and no `PLEXUS-COMPAT-229`.
- Pass `:plexus-bridge-forge:test`, `:plexus-runtime-impl:test`, `forgeOnNeoForgeRegistries` and `forgeOnNeoForgeContent` on `26.2` (`139 s` for both plus the runtime tests), and root `check` (`26.3` default, `37 s`, 117 tasks executed) on Java 25 and Windows 11 (`2026-11-22`, detached Gradle with `-Xmx3g --max-workers=4`, `gradlew --stop` after each step).
- Pass all headless Forge on NeoForge scenarios one version at a time on the first run: 14 tasks (the 13 earlier ones plus `forgeOnNeoForgeRegistries`) on `26.1` (`443 s`), `26.1.1` (`443 s`), `26.1.2` (`367 s`), and `26.3` (`473 s`), and 18 tasks on `26.2` (`533 s`, adding `forgeOnNeoForgeHello`, `forgeOnNeoForgeDiagnosed`, `forgeOnNeoForgeFallback`, and `forgeBesideNeoForge`), with all four `forge_on_neoforge_registries` lookup lines printing `true` on every version (client window with this mod, `compatibilityCorpus`, full `compatibilityMatrix`, and `serverInstallTest` were not run).
- Measure runtime scope coverage over the cached `26.2` corpus folder (41 Forge-only jars, per jar): jars naming an excluded `ForgeRegistries`/`IForgeRegistry` item drop from 9 to 4 (BiomesOPlenty: `ForgeRegistries.FLUID_TYPES`; supermartijn642corelib: `CONDITION_SERIALIZERS`, `IForgeRegistry.register`, `RegisterEvent.getForgeRegistry`; Xaero's Minimap and World Map: `IForgeRegistry.register`, `RegisterEvent.getForgeRegistry`), while runnable jars stay 6 because each has other blockers (no corpus run was made).
- Pass the updated `forgeOnNeoForgeRegistries` scenario (F-N4 follow-up, matching Forge `26.2-65.1.5` `GameData.init()` defaulted registries except data-pack `PAINTING_VARIANTS`) on `26.1` (`46 s`), `26.1.1` (`41 s`), `26.1.2` (`43 s`), `26.2` (`69 s`), and `26.3` (`53 s`).
- Add test mods `forge-on-neoforge-extension-override` (`forge_on_neoforge_extension_override`, item `lifespan_item` overriding `getEntityLifespan(ItemStack, Level)` and making an `ItemEntity` on `ServerStartedEvent` to log `[forge_on_neoforge_extension_override] getEntityLifespan called by the game: true`) and `forge-on-neoforge-extension-unfit` (`forge_on_neoforge_extension_unfit`, item class `FuelItem` overriding `getBurnTime(ItemStack, RecipeType)`), both compiled against Forge `26.2` API (`minecraft` `[26.1,27)`, Forge `[62,)`), and add game-test-server scenario `forgeOnNeoForgeExtensions` (with `neoforge-gametest-harness`, added to the `26.x` `compatibilityMatrix` list) verifying `constructed`, `getEntityLifespan called by the game: true`, `[Plexus Mod Loader] PLEXUS-COMPAT-229 1 Forge mod file(s) are NOT loaded: NeoForge hosts the game`, `1 override(s) of Forge extension methods that`, `ForgeOnNeoForgeExtensionUnfit$FuelItem.getBurnTime overrides IForgeItem.getBurnTime(`, `All 1 required tests passed`, the world save line, and not `[forge_on_neoforge_extension_unfit] constructed`.
- Pass `:plexus-runtime-impl:test`, `:plexus-bridge-forge:test`, and root `check` (`26.3` default, `30 s` after `spotlessApply` formatted one call in `ForgeOnNeoForgeLinks` reported by `:plexus-runtime-impl:spotlessJavaCheck`) on Java 25 and Windows 11 (`2026-11-22`, detached Gradle `-Xmx3g --max-workers=4`).
- Pass all headless Forge on NeoForge scenarios one version at a time on the first run: 15 tasks (the 14 earlier ones plus `forgeOnNeoForgeExtensions`) on `26.1` (`511 s`), `26.1.1` (`508 s`), `26.1.2` (`483 s`), and `26.3` (`559 s`), and 19 tasks on `26.2` (`626 s`), with `getEntityLifespan called by the game: true` and the `FuelItem` reason on every version (client window, `compatibilityCorpus`, full `compatibilityMatrix`, and `serverInstallTest` were not run).
- Run the extension-override check offline over the cached `26.2` corpus folder (41 Forge-only jars, against NeoForge `26.2.0.93`'s patched client and universal jar and Forge's universal jar): 1 jar flagged (fusion `1.3.16`, 17 overrides of `IForgeBlockStateModel` methods taking Forge's `ModelData`; already left out by the scope check); the 6 jars the scope check lets run (Chunky, dungeons-and-taverns, EuphoriaPatcher, fast-ip-ping, Prism, sound-physics-remastered) stay runnable, and BiomesOPlenty's matches are in `@Mixin` classes skipped by this check.
- Add test mod `forge-on-neoforge-event-subscriber` (`forge_on_neoforge_event_subscriber`, Forge `26.2` API, `minecraft` `[26.1,27)`, Forge `[62,)`, with `mergetool-api` added to its compile path for `Dist`) with a no-argument mod constructor and nested `ModBus` (`bus = MOD`, `FMLCommonSetupEvent`), `DefaultBus` (no bus: `FMLLoadCompleteEvent`, `ServerStartedEvent`), `ForgeBus` (`bus = FORGE`, `ServerStartingEvent`), and `ClientOnly` (`value = Dist.CLIENT`, `ServerStartedEvent`) classes, plus game-test-server scenario `forgeOnNeoForgeEventSubscriber` (added to the `26.x` `compatibilityMatrix` list) expecting `[forge_on_neoforge_event_subscriber] constructed`, `... mod bus subscriber got FMLCommonSetupEvent`, `... default bus subscriber got FMLLoadCompleteEvent`, `... Forge bus subscriber got ServerStartingEvent`, `... default bus subscriber got ServerStartedEvent`, `All 1 required tests passed`, and the world save line, and forbidding `PLEXUS-COMPAT-229` and `client only subscriber`.
- Pass `forgeOnNeoForgeEventSubscriber`, `:plexus-bridge-forge:test`, and `:plexus-runtime-impl:test` on `26.2` (`452 s` together, with `ForgeEventBusPatch`), and pass root `spotlessCheck` and `check` (`26.3` default, `41 s`) on Java 25 and Windows 11 (`2026-11-22`).
- Pass all headless Forge on NeoForge scenarios one version at a time on the first run: 16 tasks (the 15 earlier ones plus `forgeOnNeoForgeEventSubscriber`) on `26.1` (`531 s`), `26.1.1` (`526 s`), `26.1.2` (`500 s`), and `26.3` (`447 s`), and 20 tasks on `26.2` (`597 s`), with all four subscriber lines on every version (client window for client-only subscribers, `compatibilityCorpus`, full `compatibilityMatrix`, and `serverInstallTest` were not run).
- Re-check runtime scope coverage over the cached `26.2` corpus folder (41 Forge-only jars, per jar; no corpus run was made): runnable stays 6, `Mod$EventBusSubscriber` no longer blocks, and jars now one or two items from running are Highlighter (`FMLConstructModEvent`), durabilitytooltip (`ItemTooltipEvent`), AdvancementPlaques (`FMLClientSetupEvent.enqueueWork`, `FMLConstructModEvent`), CraftPresence (`ConfigScreenHandler`, `ConfigScreenHandler$ConfigScreenFactory`), NoChatReports (`ClientPlayerNetworkEvent`, `$LoggingIn`), and UniLib (`ModList.getMods`).
- F-N6 slices B to F (`2026-11-22`, branch `worktree-forge-on-neoforge-fn3`, commits `4f998dec`, `c6072b47`, `5be824de`, `4c9a7633`, `0bed5a32`, `29ab32dd`, `fd78c27f`): unit tests passed (`--no-daemon`, small heap): `ForgeEventPairCheckTest` (every pair on all five releases `26.1`, `26.1.1`, `26.1.2`, `26.2`, and `26.3`), `ForgeOnNeoForgeScopeTest`, `ForgeConfigPatchTest` (`26.2` and `26.3` `fmlcore`), `ForgeEnvironmentCheckTest` (including the pinned jars), `ForgeEnvironmentTest`, and `ForgeOnNeoForgeLibrariesTest`; host and test mods compile. Offline link check confirmed all 75 night-config references of Forge's config classes resolve in NeoForge's night-config `3.9.0`.
- F-N6 slices B to F verified on 2026-11-22 (Java 25, Windows 11, one Gradle run at a time after free memory reached 12 GB, `-Xmx3g --max-workers=4`, every step passed on its first run): at commit `1d7c1192` (code `4f998dec`..`766485ea` plus docs), 26.2 headless (1028 s) passed `:plexus-bridge-forge:test`, `:plexus-runtime-impl:test`, `forgeOnNeoForgeEvents`, `forgeOnNeoForgeLinkCheck`, `forgeOnNeoForgeEventSubscriber`, `forgeOnNeoForgeConfig` (about 12 minutes only because downloading `guava-33.6.0-jre.jar` left a 730 s gap in the log), `forgeOnNeoForgeChunky`, and `forgeOnNeoForgeNoChatReports` (`Forge on NeoForge: 20 NeoForge game event(s) passed on to Forge mods (experimental, F-N3)`, `FMLConstructModEvent received`, `ServerAboutToStartEvent (server present true)`, `LevelEvent.Load (level present true)`, `LevelEvent.Unload (level present true)`, `PlayerEvent.Clone (was death true, original forge_mock)`, `work queued in common setup ran 1 time(s)`, `COMMON config loaded from forge_on_neoforge_config-common.toml: count 10, enabled false`, `common setup: COMMON config loaded before it true, count 10, corrected file holds count = 10 true`, `SERVER config loaded from forge_on_neoforge_config-server.toml: greeting hello`, `server started: SERVER config in the world's serverconfig folder true, file exists true`; No Chat Reports 2.20.2 `NoChatReports-FORGE-26.2-v2.20.2.jar` ran with Forge's own mod container and its common and server Mixins, no `PLEXUS-COMPAT-229`); all headless Forge on NeoForge scenarios per version (17 tasks; 21 on 26.2) passed (26.1 1396 s, 26.1.1 627 s, 26.1.2 936 s, 26.2 613 s, 26.3 565 s); root `check` (26.3 default) passed in 40 s; 26.2 client window `forgeOnNeoForgeClient` (83 s) logged `27 NeoForge game event(s)`, `Forge's config tracker loaded 1 COMMON and 1 CLIENT config(s) of Forge mods`, `CLIENT config loaded from forge_on_neoforge_config-client.toml: scale 1.5`, `NeoForge's mod list gets the config screen: Forge on NeoForge Config settings` (via `IConfigScreenFactory.getForMod` in work queued with Forge's `enqueueWork`), `ClientPlayerNetworkEvent.LoggingIn (player present true)`, and `work queued in common setup ran 1 time(s)`. At commit `0a2af071`, `forgeOnNeoForgeNoChatReports` passed on 26.1 (129 s), 26.1.1 (97 s), 26.1.2 (93 s), and 26.3 (109 s; `NoChatReports-FORGE-26.1-v2.19.0.jar` on 26.1-26.1.2, `NoChatReports-FORGE-26.3-v2.21.0.jar` on 26.3) and was added to the 26.x `compatibilityCorpus`. Not run: full `compatibilityCorpus`, full `compatibilityMatrix`, `serverInstallTest`, other windows, No Chat Reports' client side (its client Mixins), and `bhmenu`/`boatiview`; corpus Forge-only jars run on NeoForge (headless, server side) are Chunky 1.5.4 and No Chat Reports (11 of 41 pass the runtime scope check on the cached 26.2 corpus, up from 6 before F-N6 B-F, which is not a claim that they run).
- Corpus scope check only (cached `26.2` folder, 41 Forge-only jars; not a claim of running): 11 jars pass scope (up from 6; newly passing: `bhmenu`, `boatiview`, `CraftPresence`, `Highlighter`, `NoChatReports`).
- Forge on NeoForge play-phase networking unit tests (`2026-11-22`, Java 25, Windows 11, small heap, `--no-daemon`): `ForgeNetworkRulesTest` 7 passed (the three rules planned and executed against the five pinned Forge universal jars with one call each before, none after, hook call present, unchanged code length, and `CheckClassAdapter`; NeoForge's universal jar failing with three `has no method` lines; rules on both sides and not on `net/minecraft/` classes), `ForgeOnNeoForgeLibrariesTest` 6 passed, and `ForgeOnNeoForgeScopeTest` 28 passed (including `aSimpleChannelOfThePlayPhaseRuns`, `networkingBeyondThePlayPhasesSimpleChannelIsNamed`, and a rerun after `05abe78b`).
- Headless Forge on NeoForge networking (`2026-11-22`, Java 25, Windows 11): added `test-mods/forge-on-neoforge-network` (`forge_on_neoforge_network`) and scenario `forgeOnNeoForgeNetwork` in `compatibilityMatrix` for `26.x` (`1627af9c`). First run on `26.2` passed (9 log lines: channel built, `1 Forge channel(s) carried as NeoForge payloads [forge_on_neoforge_network:main]`, sent to `ALL` with no players, mock player on `EmbeddedChannel` got 2 packet(s), `codec round trip: id forge_on_neoforge_network:main, 33 byte(s), read to the end true, written again the same true`). All headless Forge on NeoForge scenarios at `1627af9c` (18 per version, 22 on `26.2`, including `forgeOnNeoForgeNetwork`) passed on the first run, one version at a time: `26.2` `1988 s`, `26.1` `731 s`, `26.1.1` `754 s`, `26.1.2` `770 s`, `26.3` `805 s`, with `forgeOnNeoForgeNetwork` passing the codec round trip on every version (`05abe78b` and `f983e7fc` do not change the server path).
- Window `forgeOnNeoForgeClient` on `26.2` (`2026-11-22`, Java 25, Windows 11): first run at `05abe78b` failed after `336 s` at NeoForge's `Client network registry lock` with `IllegalStateException: Some clientbound payloads are missing client-side handlers: [forge_on_neoforge_network:main]`; after `f983e7fc` registered client-side handlers on `RegisterClientPayloadHandlersEvent`, it passed in `111 s` — client logged in and sent ping 1 (`PacketDistributor.SERVER`), `server got ping 1 on the server thread: true, from a player: true, server side: true`, client got pong 2 (`reply`, `send(MSG, Connection)` through `Channel.toVanillaPacket` and `validate`), 101 (`PLAYER`), and 1001 (`ALL`) on the Netty Local IO thread (`consumerNetworkThread`) with each pong's `enqueueWork` running on the client thread, and the other expected lines of the task held. Single player uses vanilla's in-memory connection (payload objects, no encoding); the byte path is covered by the headless `ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC` round trip, not a dedicated server plus remote client.
- Cached `26.2` corpus scope check (41 Forge-only jars, `ForgeOnNeoForgeScope.unsupported`): 12 of 41 jars passed after networking (was 11) before `05abe78b`, and allowing `Channel$VersionTest$Status` also let `supermartijn642configlib` pass; no corpus jar beyond Chunky and No Chat Reports was run and no corpus gain is claimed.
- Root `check` at `f983e7fc` passed (`154 s`, `--max-workers=2`, Java 25, Windows 11).
- Unit tests and `javap` checks: `ForgeNetworkRulesTest` passed (7 tests: seven rules planned on the client side and executed against the five Forge universal jars), `ForgeNetworkHooksTest` passed (3 tests in each of the `26.1`, `26.2`, and `26.3` game layers), `ForgeModsTomlTest` passed (5 tests), and `javap` verified `NetworkRegistry.hasChannel(Connection, ConnectionProtocol, Identifier)` and `ICommonPacketListener.getConnection()` on all five NeoForge releases.
- Forge-on-NeoForge networking and events at `1ee0a299` (Java 25, Windows 11): `forgeOnNeoForgeNetwork` and `forgeOnNeoForgeEvents` passed on `26.1` (`86 s`), `26.1.1` (`113 s`), `26.1.2` (`90 s`), `26.2` (`91 s`), and `26.3` (`107 s`); the `26.2` window `forgeOnNeoForgeClient` passed (`95 s`) with the round trip (pongs `2`, `101`, and `1001` on a negotiated connection). The drop path for peers without a Forge channel is covered by unit tests only (no run with a peer lacking the mod).
- First F-N8 corpus measurement (`corpusForgeOnNeoForge` on `26.2`, at `287708bb`, `57 s`, game test server): passed with `33` Forge jars given — FML ran `5` with Forge's own mod container (`boatiview` `0.0.9`, `Chunky` `1.5.4`, `No Chat Reports` `2.20.2`, `Prism` `1.1.2`, `supermartijn642configlib` `1.1.8a`; server side only) and left out `28` with `PLEXUS-COMPAT-229` (`21` Forge API out of scope, `6` host checks, `1` Mixin check: Sound Physics Remastered `SoundEventMixin`). Not measured: client-side corpus window run, the `26.1`, `26.1.1`, `26.1.2`, and `26.3` corpora, and the NeoForge corpus beside the Forge one.

## 2.3.2 — 2026-11-22

### Summary

Plexus Mod Loader 2.3.2 adds a Buy Me a Coffee support link to the installer and release notes and extends the experimental Forge on NeoForge opt-in (`-Dplexus.forgeOnNeoForge=on`, Minecraft 26.1 to 26.3) with run environment access, display test registration, FML access transformers, Forge `ModList` and `ModLoadingContext` support, and clearer exclusion diagnostics.

### What's New

- Show an underlined "Support Plexus Mod Loader on Buy Me a Coffee" link (with a translated label in the Korean UI) at button font size under the Install button in the installer window and under the message in client and dedicated server install completion dialogs, opening https://buymeacoffee.com/rigelx2b in the browser and hiding the link when the desktop cannot open a browser or no `https` link was set at build time.
- Allow Forge mods under `-Dplexus.forgeOnNeoForge=on` (Minecraft 26.1, 26.1.1, 26.1.2, 26.2, and 26.3) to read `Dist`, `FMLEnvironment.dist`, `FMLLoader.getDist()`, and `FMLLoader.getGamePath()` by downloading SHA-1-checked `mergetool-api` and `modlauncher` (`10.2.6` on 26.2 and 26.3, `10.2.4` on 26.1) from the pinned Forge installer, verifying Forge's `Dist` and `FMLLoader` shapes in `ForgeEnvironmentCheck` (`PLEXUS-COMPAT-229` on mismatch), and setting `FMLLoader`'s private static `dist` and `gamePath` fields via `MethodHandles.privateLookupIn` in `ForgeEnvironment` (called from `PlexusFml.start` before FML starts only when Forge mods are handed over), while other `FMLEnvironment`/`FMLLoader` members (such as `FMLEnvironment.production`, `FMLLoader.isProduction`, and `FMLLoader.getLoadingModList`) and Forge's `OnlyIn` still exclude the mod with `PLEXUS-COMPAT-229`.
- Let Forge mods under `-Dplexus.forgeOnNeoForge=on` register display tests by allowing `IExtensionPoint`, `IExtensionPoint$DisplayTest`, and `FMLJavaModLoadingContext` (`getModBusGroup`, `registerExtensionPoint`, and `registerDisplayTest`, with other members still excluding the mod), storing the registered display test in Forge's `FMLModContainer` without NeoForge's own compatibility checks reading it.
- Apply Forge mods' `META-INF/accesstransformer.cfg` files with NeoForge's own FML access transformer engine under `-Dplexus.forgeOnNeoForge=on` (measured on 26.2 headless startup at -0.019 s warm cache and +0.239 s cold cache versus no access transformers, both within the no-AT run-to-run spread in `docs/PERFORMANCE.md` measurement 15), while pre-start checking in `ForgeOnNeoForgeAccessTransformers` excludes mods under `PLEXUS-COMPAT-229` whose lines are not `public` or `protected` with optional `-f` in `<access> <class> [<member>]` form (`+f` is not allowed) or that name classes or members absent from the patched NeoForge game.
- Support Forge's `ModList` (9 members: `isLoaded`, `getModContainerById`, `getModObjectById`, `getModContainerByObject`, `getLoadedMods`, `forEachModContainer`, `forEachModInOrder`, `applyForEachModContainer`, and `size`), `ModLoadingContext` (`ModLoadingContext.get()`, `getContainer`, `getActiveNamespace`, `registerExtensionPoint`, and `registerDisplayTest`), `ModContainer` (9 members), and `IModInfo` (`getModId`, `getDisplayName`, `getDescription`, `getVersion`, and `getNamespace`) under `-Dplexus.forgeOnNeoForge=on`, verifying `ModList`/`ModLoadingContext` shape in `ForgeModListCheck` (`PLEXUS-COMPAT-229` on mismatch) and managing state in `ForgeModList`, which prepares an empty `ModList` before FML starts, fills it with all Forge mod containers when the first Forge mod is constructed, and sets the active container around Forge mod construction and lifecycle event posts.

### Improvements & Fixes

- Use `plexus.sponsorUrl` in `gradle.properties` as the single source for the support link across the installer build (packaged as `META-INF/plexusmodloader/sponsor.properties` and read by `SponsorLink`), the website, and `.github/scripts/release-notes.py`, which appends a support line linking to the same page at the end of release notes.
- Introduce `PLEXUS-COMPAT-230` (previously reusing `PLEXUS-COMPAT-229`) to stop startup if setting Forge's loader state or preparing Forge's `ModList` fails at startup.
- Clarify exclusion and loading diagnostics with clearer messages for missing `@Mod` classes, missing classes/fields/methods in `ForgeEnvironmentCheck`, Mixin audit counts per kind with a `Mixin audit failure:` line, side reporting in FML loading problems, "Fabric or Quilt" wording for the shared-Mixin exclusion, and `DECLINED_BY_HOST`, together with narrower exception catches.
- Add the `startupBenchmarkForgeOnNeoForgeAccessTransformer` startup benchmark task for Minecraft 26.2 and an optional second Plexus variant in `StartupBenchmarkTask` (build tooling only).

### Verification

- Expand Forge on NeoForge coverage in `compatibilityMatrix` (`-Dplexus.forgeOnNeoForge=on`) across all five 26.x releases with five new scenarios — `forgeOnNeoForgeEnvironment`, `forgeOnNeoForgeExtensionPoint`, `forgeOnNeoForgeAccessTransformer`, `forgeOnNeoForgeAccessTransformerUnfit`, and `forgeOnNeoForgeModList` (13 scenarios per 26.x release; 17 on 26.2 with `forgeOnNeoForgeHello`, `forgeOnNeoForgeDiagnosed`, `forgeOnNeoForgeFallback`, and `forgeBesideNeoForge`) — verifying `Dist`/`FMLEnvironment`/`FMLLoader` setup (`ForgeEnvironmentCheck`), `IExtensionPoint` display tests, NeoForge FML access transformer application and `PLEXUS-COMPAT-229` pre-checks (`ForgeOnNeoForgeAccessTransformers`, rejecting `+f`), `PLEXUS-COMPAT-230` diagnostics, and `ForgeModList`/`ForgeModListCheck`.
- Add `forge-on-neoforge-environment` to `forgeOnNeoForgeClient` on `26.2` (89 s), verifying `"constructed: FMLEnvironment.dist = CLIENT, FMLLoader.getDist() = CLIENT, isDedicatedServer() = false"`, `"Bootstrap.bootStrap: FMLEnvironment.dist = CLIENT"`, `"FMLLoader.getGamePath() is FMLPaths.GAMEDIR: true"`, and world reload from disk.
- Measure NeoForge FML access transformer overhead in `PERFORMANCE` measurement 15 on 2026-11-19 (`26.2` warm `-0.019 s`, cold `+0.239 s` vs no AT, within spread) to confirm delegating Forge mods' `META-INF/accesstransformer.cfg` to NeoForge FML's own engine.
- Confirm the installer support link layout via a screenshot of the built `2.3.2` installer window (Korean UI) on 2026-11-22, showing the link unclipped at the same font size as the Install and Advanced buttons.
- Validate the release on Java 25 and Windows 11 (2026-11-21 to 2026-11-22, branch tip `ff68d0c8`, sequential `--no-daemon --max-workers=4` runs gated on at least 12 GB available memory and 20 GB free on `C:`) with `check --rerun-tasks` (335 s, after reflowing a comment in `ff68d0c8` to pass `:plexus-installer:spotlessJavaCheck`), `build-logic` `check` (39 s), the headless suite (`serverBootSmokeTest`, `worldCreateSaveTest`, `gameTests` with 97 required tests, and `compatibilityMatrix`) across all 9 versions (`1.20.1` in 299 s, `1.20.4` in 167 s, `1.21.1` in 167 s, `1.21.11` in 167 s, `26.1` in 547 s, `26.1.1` in 573 s, `26.1.2` in 564 s, `26.2` in 617 s on a rerun after the first attempt was stopped by an external low-memory reaper while downloading NeoForge files, `26.3` in 581 s), `serverInstallTest` across all 9 versions on the first run (`1.20.1` in 96 s, `1.20.4` in 143 s, `1.21.1` in 90 s, `1.21.11` in 95 s, `26.1` in 99 s, `26.1.1` in 90 s, `26.1.2` in 84 s, `26.2` in 79 s, `26.3` in 78 s), `compatibilityCorpus` across all 9 versions with corpus load counts identical to 2.3.1 and `forgeOnNeoForgeChunky` completing 25 chunks (100.00%) with Chunky 1.5.4 on all five 26.x versions (`1.20.1` in 1165 s, `1.20.4` in 561 s, `1.21.1` in 497 s, `1.21.11` in 350 s on a rerun after a transient Forge Maven HTTP 404 for `roimfs-1.0.0.jar`, `26.1` in 693 s, `26.1.1` in 641 s, `26.1.2` in 738 s, `26.2` in 964 s, `26.3` in 1134 s), and all 34 sequential client window tasks spaced 20 s apart passing on the first run (`exit=0`), with full results in `docs/verification/2.3.2/release.md`.

### Known Limitations

- Keep Forge on NeoForge experimental and off by default (`-Dplexus.forgeOnNeoForge=on`, Minecraft 26.1 to 26.3 only), verified only with test mods and headless Chunky 1.5.4; the number of runnable corpus Forge mods did not increase measurably with run environment and display test support (0 more), and the access transformer and `ModList` effects on the corpus were not counted.
- Limit Forge's `ModList` to the Forge mods the host runs (excluding NeoForge mods, other loaders' mods, `minecraft`, and `forge`, so `ModList.isLoaded` returns `false` for NeoForge mods), set the active container only during construction and lifecycle events (not game or registry events), and still leave out mods using mod-file-reading `ModList` members (`getMods`, `getModFiles`, `getModFileById`, `getAllScanData`, `forEachModFile`, `applyForEachModFile`), `IModInfo.getOwningFile`, `IModInfo.getDependencies`, `IModFileInfo`, `ModContainer.addConfig`, `ModLoadingContext.registerConfig`, `ModLoadingContext.extension`, `FMLJavaModLoadingContext.get`, or `FMLJavaModLoadingContext.getContainer`.
- Leave display tests registered by Forge mods unused by NeoForge.
- Cover only Minecraft 26.2 in Forge on NeoForge client windows, with no client window having run a Forge mod with access transformers or Mixins from the corpus (Prism passes the offline client checks but has no window task).
- Continue leaving out Forge mods with `MixinConfigs` when Fabric or Quilt mods are present and keeping `ForgeRegistries` members excluded.
- Restrict Forge registration to `DeferredRegister` with shared registry keys and bridged events to 10 game events, 4 lifecycle events, and `RegisterEvent`, with config, networking, client rendering, `@Mod.EventBusSubscriber`, and `enqueueWork` unimplemented.
- Retain client mod initialization at Minecraft's initialization point when using Fabric API's own build beside NeoForge 21.1 (`"GameOptions has already been initialised"`), omit QSL from 1.20.1 Quilt and mixed-loader corpus runs, and keep bundled Quilt Loader `0.31.0-beta.4` rejecting mods requiring `quilt_loader >=0.31.0`.
- Require a human for the manual QA checklist (`MANUAL_QA_CHECKLIST`) and installer window checks.

## 2.3.1 — 2026-11-19

### Summary

Plexus Mod Loader 2.3.1 extends the experimental Forge on NeoForge opt-in (`-Dplexus.forgeOnNeoForge=on`, Minecraft 26.1 to 26.3) to run Forge mods' Mixin configurations, `MinecraftForge.EVENT_BUS`, and `FMLPaths` behind pre-start Mixin compatibility checks, allowing Chunky 1.5.4 to load and run headlessly.

### What's New

- Hand over MinecraftForge mods' `MixinConfigs` to NeoForge's FML on Minecraft 26.1, 26.1.1, 26.1.2, 26.2, and 26.3 under `-Dplexus.forgeOnNeoForge=on` by translating them into `[[mixins]]` entries in `ForgeModsToml.addMixins` (skipping duplicates), while excluding Forge mods with `MixinConfigs` under `ForgeOnNeoForgeScope.SHARED_MIXIN` when Fabric or Quilt mods share Mixin (`ForgeOnNeoForgeScope.split` with `sharedMixin`).
- Allow `MinecraftForge.EVENT_BUS` (`EventBusMigrationHelper.register(Object)` over Forge's `BusGroup.DEFAULT`) in `ForgeOnNeoForgeScope` so Forge mods can register `@SubscribeEvent` listeners on already-forwarded game events, while continuing to exclude `MinecraftForge.initialize` and `MinecraftForge.registerConfigScreen`.
- Allow Forge's `FMLPaths` (except `FMLPaths.setup` and `FMLPaths.loadAbsolutePaths`) by adding `fmlloader-` to `ForgeOnNeoForgeLibraries.PREFIXES` and calling `FMLPaths.loadAbsolutePaths` in `ForgePaths` once with NeoForge's `FMLPaths.GAMEDIR.get()` before the first Forge mod is constructed so `FMLPaths.CONFIGDIR.get()` resolves to the game's `config` folder.

### Improvements & Fixes

- Add `ForgeOnNeoForgeMixins` (invoked from `ForgeOnNeoForgeLinks.check`) to inspect side-matching Forge mixin classes via the JDK class-file API before launch and exclude unfit mods under `PLEXUS-COMPAT-229`, verifying `@Mixin` targets against FML-transformed classes (NeoForge's patched game jar, loader-defined jars, vanilla, mods, and the mod's own jar, using loader libraries only for `@Shadow` supertype lookups), `@Inject`/`@Redirect`/`@ModifyArg`/`@ModifyArgs`/`@Overwrite` methods, `@At`/`@Slice` targets, `@Accessor`/`@Invoker` members, and `@Shadow` fields and methods.
- Exclude Forge mods that rely on Mixin features `ForgeOnNeoForgeMixins` does not verify—configuration `plugin`s, shipped `refmap`s (missing refmap files still fit), MixinExtras annotations, `@ModifyVariable`, `@ModifyConstant`, captured locals other than `NO_CAPTURE`, selector patterns, `@Desc`, other Mixin annotations, and other injection points—while keeping access transformers, coremods, `META-INF/jarjar/metadata.json`, `FMLLoader`, and `FMLEnvironment` excluded.

### Verification

- Add unit tests in `ForgeOnNeoForgeMixinsTest` and expand `ForgeOnNeoForgeScopeTest`, `ForgeModsTomlTest`, and `ForgeOnNeoForgeLibrariesTest` to cover pre-start Mixin checks, shared-Mixin exclusion, `MinecraftForge.EVENT_BUS` and `FMLPaths` scoping, `[[mixins]]` translation, and `fmlloader` resolution.
- Add `test-mods/forge-on-neoforge-patched-mixin` and `test-mods/neoforge-chunky-driver`, and widen `test-mods/forge-mixin`'s `loaderVersion` and Forge `versionRange` from `[65,)` to `[62,)` so it runs on Minecraft 26.1, 26.1.1, and 26.1.2 as well as 26.2 and 26.3 (`forgeGameTest` and `compatibilityMatrix`).
- Add `forgeOnNeoForgeMixin` and `forgeOnNeoForgeSharedMixin` to `compatibilityMatrix` across all five 26.x releases to verify `PLEXUS-COMPAT-229` rejection of Forge-patched targets alongside passing `forge-mixin` runs and `SHARED_MIXIN` exclusion next to `fabric-entrypoint-only`.
- Add `forgeOnNeoForgeChunky` to `compatibilityCorpus` across Minecraft 26.1, 26.1.1, 26.1.2, 26.2, and 26.3 to verify `Chunky-Forge-*.jar` (1.5.4) loads without `PLEXUS-COMPAT-229`, registers `/chunky`, and completes a 25-chunk overworld pregeneration task.
- Validate the release on Java 25 and Windows 11 with `check` (263 s), `build-logic` `check` (22 s), the headless test suite (`serverBootSmokeTest`, `worldCreateSaveTest`, `gameTests`, and `compatibilityMatrix`, now including `forgeOnNeoForgeMixin` and `forgeOnNeoForgeSharedMixin` on 26.x) across all 9 supported Minecraft versions on the first run (`1.20.1` in 131 s, `1.20.4` in 163 s, `1.21.1` in 128 s, `1.21.11` in 145 s, `26.1` in 617 s, `26.1.1` in 437 s, `26.1.2` in 400 s, `26.2` in 554 s, `26.3` in 374 s), `serverInstallTest` across all 9 versions on the first run (`1.20.1` in 54 s, `1.20.4` in 86 s, `1.21.1` in 74 s, `1.21.11` in 68 s, `26.1` in 62 s, `26.1.1` in 59 s, `26.1.2` in 63 s, `26.2` in 63 s, `26.3` in 84 s), `compatibilityCorpus` across all 9 versions with loaded/not-loaded counts identical to 2.3.0 and `forgeOnNeoForgeChunky` finishing a 25-chunk pregeneration on all five 26.x versions (`1.20.1` in 383 s, `1.20.4` in 213 s, `1.21.1` in 193 s, `1.21.11` in 183 s, `26.1` in 454 s, `26.1.1` in 470 s, `26.1.2` in 613 s on a rerun after the first attempt was stopped by host memory pressure (not a test failure), `26.2` in 820 s, `26.3` in 809 s), and all 34 sequential client window tasks spaced 20 s apart passing on the first run (`exit=0`, including `forgeOnNeoForgeClient` on `26.2` (50 s)), with full results in `docs/verification/2.3.1/release.md`.

### Known Limitations

- Forge on NeoForge remains experimental and off by default (`-Dplexus.forgeOnNeoForge=on`, supporting Minecraft 26.1, 26.1.1, 26.1.2, 26.2, and 26.3 only); Chunky 1.5.4 is the only real corpus Forge mod verified, headlessly, while `Dist`, `FMLEnvironment`, `FMLLoader`, `FMLJavaModLoadingContext` members, access transformers, coremods, `ModList`, `IExtensionPoint`, and `ForgeRegistries` members still exclude the remaining corpus Forge-only jars.
- Forge mods with `MixinConfigs` are left out with `ForgeOnNeoForgeScope.SHARED_MIXIN` when Fabric or Quilt mods are present, and running mixed games with Fabric or Quilt mods alongside Forge on NeoForge is not supported yet.
- `ForgeOnNeoForgeMixins` excludes mods rather than trusting unsupported Mixin features—configuration `plugin`s, shipped `refmap`s, MixinExtras, `@ModifyVariable`, `@ModifyConstant`, captured locals other than `NO_CAPTURE`, selector patterns, `@Desc`, and other injection points—and performs no handler-signature, `ordinal`/`shift`, or `required`/`defaultRequire` checks (missing targets always leave the mod out).
- No client window has run a Forge mod's mixins (including Chunky's `IntegratedServerMixin`); client window verification for Forge on NeoForge covers Minecraft 26.2 only with no registered Forge content (the test block has no model or texture), and dedicated server runs reach only the EULA check before Forge mod construction.
- Forge registration remains limited to `DeferredRegister` with shared registry keys (`ForgeRegistries` members, `IForgeRegistry`, new registries, optional tag defaults, `@ObjectHolder`, standalone `RegistryObject.create`/`createOptional`, `RegisterEvent.getForgeRegistry`, `RegisterEvent$RegisterHelper`, the 11 Forge-only `ForgeRegistries.Keys` registries, and data pack registries leave the mod out) and is verified only for a block, `BlockItem`, and sound event.
- Bridged Forge events cover only 10 game events, 4 lifecycle events, and `RegisterEvent` for shared registries (excluding player, client tick/render, client mod bus, reload, network, and other events), and Forge listener priorities order Forge listeners only inside one normal-priority NeoForge listener; `@Mod.EventBusSubscriber`, `enqueueWork`, config, networking, and client rendering are not implemented.
- Forge mods are not counted in Plexus Mod Loader's own mod list, other loaders' mods cannot depend on them, and Forge's `ModList` and `ModLoadingContext.get()` are not set up.
- Client mod initialization stays at Minecraft's initialization point when using Fabric API's own build beside NeoForge 21.1 (`KeyBindingRegistryImpl.registerKeyBinding` throws `"GameOptions has already been initialised"`), Quilt Standard Libraries (QSL) remains omitted from 1.20.1 Quilt and mixed-loader corpus runs, and bundled Quilt Loader `0.31.0-beta.4` rejects mods requiring `quilt_loader >=0.31.0`.
- Manual verification checklists (`MANUAL_QA_CHECKLIST`) and installer window validation require a human operator.

## 2.3.0 — 2026-11-15

### Summary

Plexus Mod Loader 2.3.0 lets MinecraftForge mods register content through Forge's `DeferredRegister` with a registry key on Minecraft 26.1 to 26.3 under the experimental Forge on NeoForge opt-in (`-Dplexus.forgeOnNeoForge=on`, ADR-0051 F-N4), and adds a 60 s idle timeout with up to 3 attempts to player-facing downloads (Forge, NeoForge, Fabric API, intermediary mappings, and the installer) so transfers do not hang indefinitely when a server stops sending data mid-transfer.

### What's New

- Register content from MinecraftForge mods on NeoForge's game on Minecraft 26.1, 26.1.1, 26.1.2, 26.2, and 26.3 when the experimental opt-in `-Dplexus.forgeOnNeoForge=on` flag is enabled (ADR-0051 F-N4), forwarding NeoForge's `RegisterEvent` per registry through `ForgeModContainer` and `ForgeRegistration` to the Forge mod's bus group so `DeferredRegister.create` with vanilla or `ForgeRegistries.Keys` registry keys populates NeoForge's registries and updates `RegistryObject.get()` / `getHolder()`, verified by `forgeOnNeoForgeContent` across all five 26.x releases while leaving out `ForgeRegistries` members, `IForgeRegistry`, `DeferredRegister.makeRegistry`, `createOptionalTagKey`, `addOptionalTagDefaults`, standalone `RegistryObject.create` / `createOptional`, `RegisterEvent.getForgeRegistry`, `RegisterEvent$RegisterHelper`, and the 11 Forge-only `ForgeRegistries.Keys` registries under `PLEXUS-COMPAT-229`.

### Improvements & Fixes

- Add `ForgeEventPairCheck.missingRegistration` to verify before launch that NeoForge's `RegisterEvent` (`getRegistryKey()`, `getRegistry()`, `IModBusEvent`), Forge's `RegisterEvent` (3-argument constructor, `getBus(BusGroup)`, `register(ResourceKey, Identifier, Supplier)`), and the single `MappedRegistry.isIntrusive()` call in Forge's `RegistryObject` are present on the universal jars, declining every Forge mod under `PLEXUS-COMPAT-229` with `registry event forwarding hooks missing: <list>` if any hook is missing.
- Grant every Forge API module (`net.minecraftforge.*`) in NeoForge's library layer module read edges to FML's game layer via `NeoForgeGameHost` (`gameLayerDefined`) so Forge's `ForgeRegistries$Keys` can call Minecraft classes without `IllegalAccessError`, and rewrite the single `invokevirtual MappedRegistry.isIntrusive()Z` call in Forge's `RegistryObject.updateReference(Registry)` via `ForgeRegistryObjectPatch` to `invokestatic ForgeRegistryHooks.isIntrusive(Object)Z` (reading `unregisteredIntrusiveHolders` by reflection while keeping three-byte code offsets and stack map frames unchanged).
- Report the underlying wrapped exception in `ForgeModContainer` when a Forge mod fails construction on NeoForge, avoiding FML's formatting through Forge bindings that threw `NoClassDefFoundError: net/minecraftforge/fml/loading/FMLLoader` and masked the original cause.
- Prevent player-facing downloads from hanging indefinitely after headers arrive—where `HttpRequest.timeout` stops applying—by adding `IdleTimeoutDownload` (in `plexus-bridge-api` with a Java 17 copy in the installer) to send with `sendAsync`, cancel an attempt after 60 seconds without body data, and retry up to 3 attempts before failing with `HttpTimeoutException` across `ForgeInstallation.httpDownloader`, `FabricApiProvision`, `IntermediaryTranslations`, and `ServerInstaller.httpDownloader`.

### Verification

- Run the previously manual release-verification Forge-on-NeoForge scenarios in `compatibilityMatrix`, executing `forgeOnNeoForgeWorldTest`, `forgeOnNeoForgeServerBoot`, `forgeOnNeoForgeEvents`, `forgeOnNeoForgeContent`, `forgeOnNeoForgeLinkCheck`, and `forgeOnNeoForgeLinkCheckAlone` on every 26.x version as well as `forgeOnNeoForgeHello`, `forgeOnNeoForgeDiagnosed`, `forgeOnNeoForgeFallback`, and `forgeBesideNeoForge` on 26.2.
- Fix `serverInstallTest` on Minecraft 26.1, 26.2, and 26.3 by running phase 4 on the game test server with `-Dplexus.fabricApi=off` and asserting no Fabric API is added—preventing the Quilt test mod's nested Fabric mod from triggering automatic Fabric API provisioning whose registry sync leaves built-in registries unfrozen until `net.minecraft.server.Main` and causes `Unbound tags`—and updating phase 5 on the dedicated server to expect `PLEXUS-DISCOVERY-004` instead of exactly two Fabric mods.
- Fix `serverInstallTest` phases 6 and 7 on Minecraft 1.20.4 and 1.21.1—where installing the 26.x NeoForge test mods (`neoforge-gametest-harness`, `neoforge-early-service`, requiring NeoForge 21.11 or later) caused FML to leave them out with `PLEXUS-COMPAT-217`—by running `neoforge-fml4-hello` on NeoForge 20.4 and 21.1 (FML 2 and 4 on ModLauncher, ADR-0043) like `neoForgeWorldTest` and `neoForgeFml4ServerBoot` to check construction and a game test on the installed game test server (phase 6) and the EULA check on the dedicated server (phase 7), so `serverInstallTest` now passes on all 9 supported Minecraft versions.
- Add the matching `modCorpusForge` or `modCorpusNeoforge` task dependency to `corpusForgeClient`, `corpusNeoForgeClient`, `corpusFabricNeoForgeClient`, and `corpusFabricApiNeoForgeClient` so pre-26.1 client window tests (such as `corpusNeoForgeClient` on Minecraft 1.21.11) download Forge and NeoForge corpus mods in fresh worktrees instead of relying on `modCorpus` alone.
- Validate the release on Java 25 and Windows 11 with `check` (435 s), `build-logic` `check` (34 s), the headless test suite (`serverBootSmokeTest`, `worldCreateSaveTest`, `gameTests`, and `compatibilityMatrix`, now including the 26.x Forge on NeoForge scenarios) across all 9 supported Minecraft versions on the first run (`1.20.1` in 186 s, `1.20.4` in 222 s, `1.21.1` in 150 s, `1.21.11` in 154 s, `26.1` in 284 s, `26.1.1` in 277 s, `26.1.2` in 280 s, `26.2` in 371 s, `26.3` in 431 s), `serverInstallTest` across all 9 versions (`1.20.1` in 78 s, `1.20.4` in 135 s and `1.21.1` in 103 s as reruns after the phase 6 and 7 fix above, `1.21.11` in 99 s, `26.1` in 95 s, `26.1.1` in 91 s, `26.1.2` in 92 s, `26.2` in 93 s, `26.3` in 94 s), `compatibilityCorpus` across all 9 versions on the first run with loaded/not-loaded counts identical to 2.2.0 (`1.20.1` in 768 s, `1.20.4` in 333 s, `1.21.1` in 362 s, `1.21.11` in 421 s, `26.1` in 751 s, `26.1.1` in 704 s, `26.1.2` in 711 s, `26.2` in 884 s, `26.3` in 1143 s), and all 34 sequential client window tasks spaced 20 s apart passing (`exit=0`; 33 on the first run and `corpusNeoForgeClient` on `1.21.11` (82 s) on rerun after the corpus task dependency fix above, including `forgeOnNeoForgeClient` on `26.2` (75 s)), with full results in `docs/verification/2.3.0/release.md`.

### Known Limitations

- Forge on NeoForge is experimental and off by default; it has only been verified with test mods, and no real corpus Forge mods have been run yet.
- Forge registration works only with a registry key: `ForgeRegistries` members (such as `ForgeRegistries.BLOCKS`), `IForgeRegistry`, new registries (`DeferredRegister.makeRegistry`, `NewRegistryEvent`), optional tag defaults, `@ObjectHolder` and standalone `RegistryObject.create`, `RegisterEvent.getForgeRegistry`, `RegisterEvent$RegisterHelper`, the 11 Forge-only `ForgeRegistries.Keys` registries, and data pack registries exclude the mod with `PLEXUS-COMPAT-229`, and in the cached 26.2 corpus only 1 of 35 Forge-only mods registers with keys alone.
- Registration is verified for a block, its `BlockItem`, and a sound event only; no client window has run with registered Forge content, and the test block has no model or texture.
- Bridged Forge events are limited to 10 game events, 4 lifecycle events, and `RegisterEvent` for registries NeoForge shares; player events, client tick and render events, client mod bus events such as `RegisterKeyMappingsEvent`, `BlockEvent$BreakEvent`, `AddReloadListenerEvent`, network payload events, `NewRegistryEvent`, and all other Forge events are not forwarded.
- Forge listener priorities order Forge listeners only; all bridged Forge listeners run inside one NeoForge listener at normal priority.
- Client window execution for Forge on NeoForge is verified on Minecraft 26.2 only; on dedicated servers, runs were checked up to the EULA check.
- Fabric or Quilt mods in the same game as Forge on NeoForge are not supported yet.
- Forge mods are not counted in Plexus Mod Loader's own mod list, other loaders' mods cannot depend on them, and Forge's `ModList` and `ModLoadingContext.get()` are not set up.
- The installer's Java 17 copy of the download idle timeout was tested on Java 21 and 25 only, not on a Java 17 runtime.
- Client mod initialization stays at Minecraft's initialization point when using Fabric API's own build beside NeoForge 21.1 (`KeyBindingRegistryImpl.registerKeyBinding` throws `"GameOptions has already been initialised"`).
- Quilt Standard Libraries (QSL) remains omitted from Minecraft 1.20.1 Quilt corpus runs and beside Forge or NeoForge in corpus runs.
- Quilt Loader 0.31.0 final is not released; bundled `0.31.0-beta.4` rejects mods requiring `quilt_loader >=0.31.0`.
- Manual verification checklists (`MANUAL_QA_CHECKLIST`) and installer window validation require a human operator.

## 2.2.0 — 2026-11-14

### Summary

Plexus Mod Loader 2.2.0 adds experimental, opt-in Forge on NeoForge support (`-Dplexus.forgeOnNeoForge=on`, off by default) so NeoForge can host the game and run eligible MinecraftForge mods alongside NeoForge mods on Minecraft 26.1, 26.1.1, 26.1.2, 26.2, and 26.3, and extends `ModLinkVerifier` to inspect member references through mod subclasses of game classes.

### What's New

- Add experimental "Forge on NeoForge" support (`ADR-0051`), off by default and enabled with the JVM property `-Dplexus.forgeOnNeoForge=on`: when both MinecraftForge and NeoForge mods are installed on Minecraft 26.1, 26.1.1, 26.1.2, 26.2, and 26.3, NeoForge hosts the game and runs in-scope MinecraftForge mods inside it instead of letting MinecraftForge host and omitting NeoForge mods with `PLEXUS-COMPAT-221` (which remains the unchanged default behavior when the property is omitted).
- Download Forge's own API jars (`eventbus`, `forgespi`, `fmlcore`, `javafmllanguage`, `securemodules`, `unsafe`, and the Forge universal jar) on the player's PC from Forge's pinned installer libraries, verify them with SHA-1, and load them as NeoForge loader libraries without copying any Forge code into Plexus Mod Loader.
- Run `@Mod` constructors for in-scope Forge-only mods (Java `@Mod` classes using the `javafml` language loader without Mixin configurations, access transformers, coremods, or disallowed Forge APIs), and pass on 4 NeoForge-bridged Forge mod lifecycle events (`FMLCommonSetupEvent`, `FMLClientSetupEvent` or `FMLDedicatedServerSetupEvent`, and `FMLLoadCompleteEvent`) and 10 NeoForge game events bridged to Forge's event buses (server tick Pre/Post, level tick Pre/Post, `RegisterCommandsEvent`, `ServerStartingEvent`, `ServerStartedEvent`, `ServerStoppingEvent`, `ServerStoppedEvent`, and `EntityJoinLevelEvent` including cancellation).
- Fall back to MinecraftForge hosting the game as before with one log line when NeoForge cannot host (such as on Minecraft 1.20.1 where no NeoForge release exists, when `-Dplexus.neoforge=off` is set, or when NeoForge files cannot be prepared), with `-Dplexus.forge=always` overriding `-Dplexus.forgeOnNeoForge=on`.

### Improvements & Fixes

- Check all NeoForge-to-Forge event pairs against the launched release's actual NeoForge and Forge jars before startup via `ForgeEventPairCheck`, omitting every Forge mod with blocking finding `PLEXUS-COMPAT-229` if any pair does not hold, and omit out-of-scope Forge mods before game start with `PLEXUS-COMPAT-229` naming what the mod uses beyond the allowed Forge API.
- Link-check handed-over Forge mods against NeoForge's patched game before start—like Fabric and Quilt mods—so any Forge mod calling Minecraft members added only by MinecraftForge's patches (e.g. `Entity.canUpdate()`), including members reached through the mod's own subclasses of game classes, or overriding methods made final by NeoForge's patch is omitted with `PLEXUS-COMPAT-229` instead of crashing during play while NeoForge mods continue running, and repeat the omission check until no Forge mod requiring an omitted Forge mod remains so FML no longer stops the whole game over a missing dependency.
- Add a new mode to the shared link checker (`ModLinkVerifier`), used only by the Forge on NeoForge check, that also inspects members called on a mod's own classes extending game classes, leaving Fabric and Quilt link check results unchanged (Minecraft 26.2 `compatibilityMatrix` unchanged).
- Validate the release on Java 25 and Windows 11 with `check` (3 s; `:plexus-bridge-forge:test` and `:plexus-runtime-impl:test` rerun without cache in 26 s), `build-logic` `check` (11 s), the headless test suite across all 9 supported Minecraft versions (`1.20.1` in 168 s, `1.20.4` in 142 s, `1.21.1` in 120 s, `1.21.11` in 142 s, `26.1` in 311 s, `26.1.1` in 170 s, `26.1.2` in 159 s, `26.2` in 168 s, `26.3` in 155 s), `compatibilityCorpus` across all 9 versions (`1.20.1` in 442 s, `1.20.4` in 232 s, `1.21.1` in 244 s, `1.21.11` in 273 s, `26.1` in 632 s, `26.1.1` in 678 s, `26.1.2` in 616 s, `26.2` in 931 s, `26.3` in 874 s), the Forge on NeoForge scenario tasks across all 5 `26.x` versions (`26.1` in 159 s, `26.1.1` in 190 s, `26.1.2` in 1740 s, `26.2` in 292 s, `26.3` in 159 s), and all 34 sequential client window tasks spaced 20 s apart passing on the first run (`exit=0`), including `forgeOnNeoForgeClient` on `26.2` (77 s).

### Known Limitations

- Forge on NeoForge is experimental and off by default; it has only been verified with test mods, and no real corpus Forge mods have been run yet.
- Only 10 game events and 4 lifecycle events are passed on; player events (`PlayerEvent$PlayerLoggedInEvent`), client tick and render events, `RegisterKeyMappingsEvent` and other client mod bus events, `BlockEvent$BreakEvent`, `AddReloadListenerEvent`, network payload events, registry events, and all other Forge events are not bridged, nor are `enqueueWork`, registries, config, networking, client rendering, Mixin, access transformers, coremods, or `@Mod.EventBusSubscriber`; mods that need them are left out with `PLEXUS-COMPAT-229`.
- Forge listener priorities order Forge listeners only; all bridged Forge listeners run inside one NeoForge listener at normal priority.
- Client window execution for Forge on NeoForge is verified on Minecraft 26.2 only; on dedicated servers, runs were checked up to the EULA check (Forge mods are discovered and listed, while mod construction happens after EULA).
- Fabric or Quilt mods in the same game as Forge on NeoForge are not supported yet.
- Forge mods are not counted in Plexus Mod Loader's own mod list, other loaders' mods cannot depend on them, and Forge's `ModList` and `ModLoadingContext.get()` are not set up.
- The link check inspects constant-pool references only: overrides of Forge extension methods (which NeoForge never calls) and members with the same name and descriptor but a different meaning on NeoForge are not detected.
- Client mod initialization stays at Minecraft's initialization point when using Fabric API's own build beside NeoForge 21.1 (`KeyBindingRegistryImpl.registerKeyBinding` throws `"GameOptions has already been initialised"`).
- Quilt Standard Libraries (QSL) remains omitted from Minecraft 1.20.1 Quilt corpus runs and beside Forge or NeoForge in corpus runs.
- Quilt Loader 0.31.0 final is not released; bundled `0.31.0-beta.4` rejects mods requiring `quilt_loader >=0.31.0`.
- Manual verification checklists (`MANUAL_QA_CHECKLIST`) and installer window validation require a human operator.

## 2.1.10 — 2026-11-14

### Summary

Plexus Mod Loader 2.1.10 ports foreign custom payload handling to NeoForge 21.1 on Minecraft 1.21.1 to resolve packet encoding disconnects when running Fabric API beside NeoForge without Forgified Fabric API, enforces loaded Quilt data pack validation beside NeoForge in corpus runs, and introduces client window verification for Fabric API on NeoForge 21.1.

### Improvements & Fixes

- Port foreign payload handling from NeoForge 26.x (ADR-0026 §40) to NeoForge 21.1.265 on Minecraft 1.21.1 (FML 4 on ModLauncher) to prevent integrated server disconnects and `ClassCastException` errors in `CustomPacketPayload$1.writeCap` (`MinecraftUnregisterPayload` to Fabric API's `RegistrationPayload`) when Fabric API's networking registers `minecraft:register` and `minecraft:unregister` alongside NeoForge without Forgified Fabric API, adding adapter rule `plexus:custom_payload_encoding` to redirect `StreamCodec.encode` to `HostPayloadHooks.encode` via `ForeignPayloads.encoderFor`, adding `HostPayloadHooks` in `plexus-game-v1_21_1` with a dependency on `plexus-bridge-api`, and configuring `NeoForgeFml4GameHost` to apply `NeoForgeForeignPayloads` rules and register payload handlers (`NetworkRegistry.BUILTIN_PAYLOADS`, `PAYLOAD_REGISTRATIONS`) when no host mod provides `fabric-networking-api-v1`.
- Require loaded Quilt data pack mods to have their data packs enabled in `corpusQuiltNeoForge` saved worlds, failing the test when packs are omitted rather than logging the list and correcting the stale 2.1.9 limitation regarding Fabric API's resource loader and Quilt data packs on NeoForge 26.x.
- Add the `corpusFabricApiNeoForgeClient` client window task on Minecraft 1.21.1 to verify NeoForge 21.1.265 running the Fabric corpus alongside Fabric API's own build without Forgified Fabric API (joined world, ran for 200 client ticks, saved, and quit over 128 s), while keeping loaded and unloaded foreign mod counts identical across all 9 versions in `compatibilityCorpus`.
- Validate the release on Java 25 and Windows 11 with `check` (401 s), `build-logic` `check` (30 s), the headless test suite across all 9 supported Minecraft versions (1.20.1 in 164 s, 1.20.4 in 193 s, 1.21.1 in 150 s after updating the expected transformation plan to 71 rules for `plexus:custom_payload_encoding`, 1.21.11 in 157 s, 26.1 in 142 s, 26.1.1 in 205 s, 26.1.2 in 186 s, 26.2 in 191 s, 26.3 in 158 s), `compatibilityCorpus` across all 9 versions (1.20.1 in 348 s, 1.20.4 in 209 s, 1.21.1 in 216 s, 1.21.11 in 187 s, 26.1 in 391 s, 26.1.1 in 396 s, 26.1.2 in 412 s, 26.2 in 735 s, 26.3 in 745 s with the strengthened Quilt data pack assertion passing on 26.x), and 33 sequential client window tasks spaced 20 s apart with 32 passing on the first run and `launcherProfileForgeTest` 1.21.1 passing on isolated rerun (89 s) following an intermittent Balm `BalmClientRuntimeSpi` `NoSuchElementException`.

### Known Limitations

- Client mod initialization stays at Minecraft's initialization point when using Fabric API's own build beside NeoForge 21.1 (`KeyBindingRegistryImpl.registerKeyBinding` throws `"GameOptions has already been initialised"` once options exist), halting Fabric mods whose client entrypoints call a NeoForge build that reads FML's `ModList`.
- Quilt Standard Libraries (QSL) remains omitted from Minecraft 1.20.1 Quilt corpus runs (due to server crashes such as mixins into `Blocks` loading unmapped client class `euq`) and beside Forge or NeoForge in corpus runs.
- Quilt Loader 0.31.0 final is not released; bundled `0.31.0-beta.4` rejects mods requiring `quilt_loader >=0.31.0`.
- Manual verification checklists (`MANUAL_QA_CHECKLIST`) and installer window validation require a human operator.

## 2.1.9 — 2026-11-14

### Summary

Plexus Mod Loader 2.1.9 exposes bridged Fabric and Quilt mod resource and data packs alongside NeoForge 21.1 when using Forgified Fabric API, defers client mod initialization on NeoForge 21.1 to permit safe access to FML's `ModList` from foreign entrypoints, and introduces a dedicated client window task for Quilt mods running beside NeoForge 21.1.

### Improvements & Fixes

- Expose Fabric and Quilt mod resource and data packs via the new runtime class `ForeignModPacks` (`GameLayerContext.foreignResourcePacks` and `modPacks()`) when a host mod provides `fabric-resource-loader-v0` on NeoForge 21.1 without an active bridged resource loader, registering a synthetic `plexus/<mod id>` pack for each mod so title screens and servers no longer stop on missing assets or data such as JourneyMap core shaders (`journeymap:shaders/core/sepia_3.json`) or Road Architect and Pearlanium worldgen keys.
- Defer Fabric and Quilt client mod initialization on NeoForge 21.1 until after `ClientModLoader.begin` using the new startup rule `plexus:neoforge_fml4_client_mod_initialization` (`NeoForgeFml4ClientModInitialization`) when a host mod provides `fabric-key-binding-api-v1`, clearing `Minecraft.gameThread` during deferred execution via `GameLayer.runAsAtModInitializationPoint` (`PLEXUS-BOOTSTRAP-008` on reflection failure) so client entrypoints calling NeoForge library builds can access FML's `ModList` without throwing `NullPointerException`.
- Add the `corpusQuiltNeoForgeClient` window task on Minecraft 1.21.1, retain Forgified Fabric API in `corpusQuiltNeoForge` 1.21.1, and exclude `XDLib` 3.1.0 from the 1.21.1 Quilt and NeoForge client run due to conflicting screen render mixins in `ReceivingLevelScreen.render` and `ProgressScreen.render` with FancyMenu's `@WrapWithCondition`.
- Omit `Life Series` 1.5.10, `Advanced Graves` 1.0.0, and `Lucky Break` 3.0.0 from `corpusQuiltClient` 1.21.11 because interactive confirmation screens—specifically a custom `WorldWarningScreen` and experimental world settings prompts triggered by added dimensions and data packs lacking `KnownPack` metadata—blocked unattended automated client testing.
- Verify all nine supported Minecraft versions on Java 25 with `check` (30 s), `build-logic` `check` (27 s), headless suites (`serverBootSmokeTest`, `worldCreateSaveTest`, `gameTests` with 97 required tests, `compatibilityMatrix`) in 138-176 s per version, `compatibilityCorpus` on all nine versions with loaded and not loaded counts identical to 2.1.8, `examples/crystal-garden` (4 game tests), and 32 client window tasks run one at a time 20 s apart, 31 passed on the first run including new `corpusQuiltNeoForgeClient` 1.21.1 (56 loaded / 93 not loaded); `corpusQuiltClient` 1.21.11 stopped at the mods' confirmation screens and passed after the exclusion with nobody at the window (140 loaded / 124 not loaded, 64 s).

### Known Limitations

- Running Fabric API's standalone build alongside NeoForge 21.1 without Forgified Fabric API causes the integrated server connection to fail with a `ClassCastException` (`MinecraftUnregisterPayload` to `RegistrationPayload`) because Fabric API misinterprets NeoForge's `minecraft:unregister` payload, and client initialization remains at Minecraft's initialization point where Fabric mods calling NeoForge builds that read FML's `ModList` still stop.
- QSL remains excluded from Minecraft 1.20.1 Quilt corpus runs (where QSL causes server startup crashes, such as a mixin into `Blocks` loading the unmapped client class `euq`) and when running alongside Forge or NeoForge in corpus test runs.
- On NeoForge 26.x, Fabric API's resource loader is excluded (`PLEXUS-COMPAT-224`, `ADR-0030`), leaving most Quilt mods' data packs disabled in `corpusQuiltNeoForge`.
- Quilt Loader 0.31.0 final is not released; the bundled `0.31.0-beta.4` build continues to reject mods requiring `quilt_loader` `>=0.31.0`.
- Same-session alternating startup and memory measurements were not performed, and manual verification items (`MANUAL_QA_CHECKLIST` and the installer window) still require human testing.

## 2.1.8 — 2026-11-13

### Summary

Plexus Mod Loader 2.1.8 downgrades missing Fabric API client class references on dedicated servers to non-blocking notes, resolves Forge 1.20.1 block entity replacement `InjectionError` crashes, checks Yarn mixin string targets against Forge and NeoForge via reference maps, omits mods with invalid Mixin configurations pre-launch, enables QSL initialization entrypoints on the Minecraft 1.21.1 game test server, and updates project copyright attribution.

### Improvements & Fixes

- Demote unprovided classes under Fabric API's client package (`net/fabricmc/fabric/api/client/`) on dedicated servers from the blocking `PLEXUS-COMPAT-111` to a non-blocking `PLEXUS-COMPAT-113` note in `ModLinkVerifier` (such as when Quilted Fabric API omits client-only modules like `fabric-rendering-v1` with `HudRenderCallback`). Matching Fabric Loader behavior, referencing mods now load on dedicated servers if only client code accesses those classes, allowing `owo-lib` 0.12.6 to load on Minecraft 1.20.4 dedicated servers where it was previously blocked under 2.1.6 and 2.1.7.
- Fix an `InjectionError` when replacing block entities in place on MinecraftForge 1.20.1 (ADR-0050). Because MinecraftForge 1.20.1 recompiles `LevelChunk.setBlockEntity` such that the local variable holding the replaced block entity ends at the `setRemoved()` call, Fabric API's `fabric-lifecycle-events-v1` `WorldChunkMixin#onRemoveBlockEntity` threw an `InjectionError` when injecting after that call with `CAPTURE_FAILEXCEPTION` (previously described in 2.1.5 to 2.1.7 notes as a non-fatal logged error, but was an exception when reached). Added `InjectionPointReplacement.Placement.BEFORE_CALL` and updated `HostCapturedLocals` to move the injection immediately before the call when rule preconditions hold; `ForgeInjectionPoints` declares these rules for server and client `WorldChunkMixin` (reported as `PLEXUS-COMPAT-212`), ensuring the unload event fires before `setRemoved()`. Verified headless via the new probe check in `test-mods/fabric-host-patch-probe` on 1.20.1, 1.20.4, and 26.3 (client rule not verified in a window).
- Resolve `@Mixin(targets = "...")` string targets through the mixin's reference map in `HostRefmapNames` as Mixin does, ensuring mixins naming target classes with Yarn strings (e.g. private inner classes) are validated prior to launch on Minecraft versions before 26.1. Previously, these targets bypassed pre-launch checks, causing runtime crashes such as with Fabric API's `ModelLoaderBakerImplMixin` alongside NeoForge 21.1 (where NeoForge's patch removed the call targeted by `@WrapOperation`, triggering `PLEXUS-COMPAT-225` and leaving the client stuck on the title screen with unbaked block models). Incompatible mixins are now caught pre-launch and their mods are omitted with `PLEXUS-COMPAT-224` (or adjusted) instead.
- Omit Fabric or Quilt mods before launch with `PLEXUS-COMPAT-132` when their Mixin configuration for the current side is missing from the JAR, is not valid JSON, or is not a JSON object. Because Mixin's `Mixins.addConfiguration` aborts the game on such configurations (with errors rethrown by Fabric Loader and Quilt Loader), affected mods are excluded early rather than receiving a warning (`136`) and crashing at startup (such as Copper Equipment 1.9.0 for 1.20.1 referencing `copperequipment.mixins.json`, which is absent from its JAR). Warning `136` now applies solely to non-required configurations requiring a newer Mixin version, while configurations designated only for the other side are not reported.
- Invoke `BuiltInRegistries.bootStrap()` in `GameTestMain` when registries are not yet frozen on the Minecraft 1.21.1 game test server, matching the dedicated server `Main` behavior of Quilted Fabric API 11.0.0-alpha.3 and Fabric API's registry sync. This allows QSL `init` entrypoints (dispatched by `quilt_base` upon freezing) to execute during 1.21.1 game tests, where they previously failed to run without logging an error. The 1.20.1 game layer continues to freeze without `bootStrap()`, as Quilted Fabric API 7.7.0 runs QSL initialization directly in `Bootstrap` (where calling `bootStrap()` runs initialization twice and stops, re-checked 2026-11-12).
- Update the copyright holder from `_xyrz` to `rigelx2b` in `LICENSE`, `templates/LICENSE`, `examples/LICENSE`, and `README`.
- Verification suite passed across all 9 versions on Java 25 (2026-11-12 to 2026-11-13): `check`, `serverBootSmokeTest`, `worldCreateSaveTest`, `gameTests "-PplexusTests=*:*"`, `compatibilityMatrix` (205-246 s per version), and `compatibilityCorpus` all passed on the first run, along with 4 required `gameTests` in `examples/crystal-garden`. Corpus counts (loaded / not loaded) updated from 2.1.7: 1.20.4 `corpusQuilt` at 171 / 130 (was 158 / 145) and `corpusQuiltServer` at 171 / 130 (was 160 / 145); 1.21.1 `corpusQuilt` at 119 / 171 (was 121 / 171) and `corpusQuiltServer` at 109 / 125 (was 97 / 139). Client window tasks run sequentially 20 s apart passed 25 of 26 runs, including the new `corpusQuiltNeoForgeClient` 1.20.4 task (73 / 149), `corpusFabricNeoForgeClient` 1.20.4 (63 / 79) and 1.21.1 (17 / 37), `corpusNeoForgeClient` (1.20.4, 1.21.1, 1.21.11), `corpusForgeClient` (1.20.1, 1.20.4, 1.21.1, 1.21.11), `corpusQuiltClient` (1.20.1 at 261 / 790, 1.20.4 at 215 / 64, 1.21.1 at 146 / 132), `clientWorldReloadTest` across all 9 versions, `launcherProfileTest` 26.3, and `launcherProfileForgeTest` and `launcherProfileNeoForgeTest` on 1.21.11.

### Known Limitations

- Quilt mods running alongside NeoForge 21.1 (Minecraft 1.21.1) in a client window do not reach the world due to Plexus Mod Loader limitations beside NeoForge 21.1: (a) Fabric/Quilt mods initialize inside Minecraft's constructor before FML constructs NeoForge's `ModList`, causing client entrypoints calling NeoForge mods that read `ModList` to halt with `NullPointerException` (e.g. Ren's Timber 1.0.0 through NeoForge Architectury 13.0.11); (b) with upstream Fabric API, its networking intercepts NeoForge's `minecraft:unregister` payload as its own, terminating integrated server connections with `ClassCastException` (`MinecraftUnregisterPayload` to `RegistrationPayload`); (c) with Forgified Fabric API instead, Fabric and Quilt mod assets are unread, causing the first resource reload to fail on JourneyMap's core shader.
- QSL is still left out of Minecraft 1.20.1 Quilt corpus runs: with QSL, 466 mods load instead of 190, and mods stop the server one after another (a mixin into `Blocks` loads an unmapped client class `euq`); and QSL is still left out beside Forge or NeoForge in corpus runs.
- Quilt Loader 0.31.0 final is not released (latest `0.31.0-beta.6` on Quilt's Maven, 2026-11-12); Plexus Mod Loader bundles `0.31.0-beta.4`. A mod requiring `quilt_loader` `>=0.31.0` (Convenient Achievements 1.10.3 for 1.21.1) is refused, as real Quilt Loader's own `VersionRange` refuses `beta.4` and `beta.6` for `>=0.31.0`, waiting for the 0.31.0 release (not an upgrade task).
- Same-session alternating startup and memory measurements were not run.
- Manual checks (installer window, `MANUAL_QA_CHECKLIST`) need a person.
- Client window task `corpusQuiltClient` 1.21.11 did not reach the world within 300 s (143 / 124 loaded as before) in three runs, and the `v2.1.7` tag fails the same way on the same day, so it is not caused by 2.1.8 (it passed with 2.1.6 on 2026-11-09); Mojang's session server also answered 'Service unavailable' during these runs; the cause of the stop is not established.

## 2.1.7 — 2026-11-10

### Summary

Plexus Mod Loader 2.1.7 refreshes the brand identity across all loaders, installer interfaces, and early loading screens with a unified, hand-crafted pixel-art visual theme.

### Improvements & Fixes

- Replaced the brand visual identity with a pixel-art isometric cube in cyan, indigo, and purple across all interfaces and repository branding (`logo.svg`).
- Added a 36-frame 32x32 pixel-art loading animation (cycling every 2.16 s) to the early window and game loading overlays in 26.1, 26.2, and 26.3, replacing the previous 120-frame vector animation.
- Updated Forge and NeoForge early loading screens and spinners with clean 3x nearest-neighbour pixel scaling while preserving all loader-required image dimensions.
- Updated the installer's window, tray, and launcher profile icons via `ProfileIcon` to render crisp integer-scaled pixel art directly from pixel assets.
- Verified visual stability and launch integrity via unit tests (`check`) and real window reload and launcher profile tasks across modern target versions.

### Known Limitations

- Quilt corpus jars left out of client window runs (`brokenOnQuiltClient` in `plexus-bootstrap/build.gradle.kts`) because they stop the game or depend on outside services as under Quilt Loader: LAN Properties 1.0.0 (Sparkweave's Mixin plugin loads `UUIDUtil` before Mixin can apply LAN Properties' configuration), Utility Belt 2.0.1 (registers a key mapping before the client exists), Keybind Profiles 1.2 (missing library `me.wawwior.config`), Lightning Podoboo 1.0.12 (nested Polymer 0.7.1 makes `ClientboundCustomPayloadPacket.KNOWN_TYPES` immutable before QSL networking's client init), and Enchant Icon 1.1.1-13 (access widener not declared in `quilt.mod.json`; left out on every version) on 1.20.4; Create Empty Package 1.0.0 and Create: Dreams & Desires 0.1d (built against other Create releases), LambdaBetterGrass 1.5.2 (its `MainMixin` target is absent in 1.20.1), and standalone Locki 0.11.1 (uses QSL without declaring it) on 1.20.1; Icarus 4.2.0 (QSL classes missing from Quilted Fabric API 11.0.0-alpha.3; why it did not stop the game test server is not known) on 1.21.1; Even Better Moon & Sun 1.1.0 (Mixin descriptor mismatch between `ChunkAccess` and `LevelChunk`) on 1.21.11; and across all versions, Kit Tunes 0.7.0 (downloads a native library from the internet at client start and stops the game when that fails) and MineLights 2.3.8.4 (downloads `MineLights.exe` at client start, runs it as a separate lighting server process on the PC that displays tray notices, and searches the local network for lighting devices).
- owo-lib 0.11.2 on the Minecraft 1.20.1 dedicated server and XDLib 3.1.0 on 1.21.1 are left out of `corpusQuiltServer` because both replace the EULA check with an interactive console prompt that reads standard input, which headless runs lack (owo-lib 0.11.2 fails with `NoSuchElementException`).
- owo-lib 0.12.6 is not loaded on the Minecraft 1.20.4 dedicated server in `corpusQuiltServer` due to link check `PLEXUS-COMPAT-111` for missing Fabric API client rendering classes `HudRenderCallback` and `TooltipComponentCallback`.
- QSL in Minecraft 1.20.1 Quilt corpus runs and QSL beside Forge or NeoForge in corpus runs are still left out.
- A non-fatal Fabric API lifecycle-events `WorldChunkMixin` `setBlockEntity` injection error is still logged on Forge 1.20.1.
- Quilt mods next to NeoForge 20.4 and 21.1 in a client window were not run.
- Startup and memory optimization figures have no same-session alternating measurement.
- Upgrading Quilt API to `0.31.0-beta.4` remains pending.
- Manual checks (installer window and `MANUAL_QA_CHECKLIST`) still require a person.

## 2.1.6 — 2026-11-09

### Summary

Plexus Mod Loader 2.1.6 enables Quilt mod client windows on Minecraft 1.20.1, 1.20.4, 1.21.1, and 1.21.11 to reach a world with the real Quilt corpus (`corpusQuiltClient`), extending client window execution that previously ran only on 26.x. This release redirects Mixin injection points targeting Fabric and Quilt loader initialization hooks to Plexus Mod Loader's entry points when running without a Forge or NeoForge host, translates object-form Mixin entries in `quilt.mod.json`, packages Quilt Loader's `FileSystemUtil` within the Fabric bridge, supplies root paths for built-in container libraries, and eliminates premature game class loading during game test server data pack generation.

### Improvements & Fixes

- Move Mixin injection points targeting Fabric Loader and Quilt Loader initialization hooks (`Hooks.startClient` in the `Minecraft` constructor and `Hooks.startServer` in `Main.main`) to Plexus Mod Loader's `onModInitialization()V` via `InjectionPointReplacement.Placement.LOADER_HOOK`, `GameVersionAdapter.modInitializationCalls()` returning `ModInitializationCall` records across all seven version adapters, and the Fabric bridge's `LoaderHookCalls` (ADR-0049) when no Forge or NeoForge host runs the game (matching annotation string values only, moving only Fabric Loader's call when a class targets both loaders to keep `@Group` handlers satisfied, and logging one line per changed class), fixing target lookup failures in owo-lib's `MinecraftClientMixin` and `MainMixin` (`@Group clientFreezeHooks`) that stopped the game on 1.20.1 and 1.20.4.
- Read object-form `quilt.mod.json` Mixin entries (`{"config": ..., "environment": "client"}`) in `ModJarTranslator` using `MixinConfigEntry.parse` and `parseQuilt` to translate their reference maps to Mojang names and increment `IntermediaryTranslations.REVISION` from 3 to 4 to regenerate translated mod copies on first launch, fixing an `InvalidInjectionException` on target `class_310` from Quilted Fabric API's data generation `MinecraftClientMixin` at 1.21.1 client start.
- Pack Quilt Loader's JDK-only `org.quiltmc.loader.impl.util.FileSystemUtil` into the Fabric bridge and permit it through `QuiltBridge` link checks without triggering `PLEXUS-COMPAT-111` refusals, allowing Quilted Fabric API 9.0.0-alpha.8's client tags module and dependent mods to load in the 1.20.4 client.
- Give built-in mods of the Fabric Loader view (`java`, `fabricloader`, `mixinextras`) root paths by having `FabricModContainer.getRootPaths()` return the directory or jar via the new `FabricLoaderRuntime.BuiltInLibrary`, resolving "mixinextras has no root path" failures when mods like owo-lib on 1.20.4 traverse every mod container's root path.
- Write the game test server's generated data pack (`GeneratedDataPack`, across all seven game layers) empty structure file with the new `EmptyStructureFile` (hand-written gzip NBT with `DataVersion` read from `version.json`) and use its own `GenerationStepName` instead of `GenerationStep.Decoration`, preventing `SharedConstants`, NBT classes, and approximately 300 game classes from prematurely loading before mods' Mixin configurations apply.
- Run `corpusQuiltClient` on Minecraft 1.20.1, 1.20.4, 1.21.1, and 1.21.11 with each version's Quilt corpus and test mod `plexus-client-session` to join a saved world, run 200 client ticks, and save and quit (loading 261 / 790 foreign mods on 1.20.1 with QSL omitted, 215 / 64 on 1.20.4 with QSL and Quilted Fabric API, 146 / 132 on 1.21.1 with QSL, and 143 / 124 on 1.21.11), while including owo-lib in 1.20.4 `corpusQuiltServer` (160 / 145 loaded / not loaded, where owo-lib and nested Jankson remain unloaded due to link check `PLEXUS-COMPAT-111` for missing Fabric API client rendering classes `HudRenderCallback` and `TooltipComponentCallback`).
- Verify the 2026-11-09 release on Java 25 with `check`, `build-logic` `check`, headless suites on all 9 supported versions (`serverBootSmokeTest`, `worldCreateSaveTest`, `gameTests "-PplexusTests=*:*"`, and `compatibilityMatrix`, passing first time in 160 s on 1.20.1, 172 s on 1.20.4, 146 s on 1.21.1, 163 s on 1.21.11, 173 s on 26.1, 175 s on 26.1.1, 170 s on 26.1.2, 176 s on 26.2, and 194 s on 26.3), `compatibilityCorpus` across all 9 versions (passing first time in 1270 s on 1.20.1, 434 s on 1.20.4, 370 s on 1.21.1, 344 s on 1.21.11, 563 s on 26.1, 558 s on 26.1.1, 533 s on 26.1.2, 666 s on 26.2, and 583 s on 26.3; loaded / not loaded across `corpusFabric`, `corpusFabricForge`, `corpusQuilt`, and `corpusQuiltServer`: 1.20.1 57/34, 29/50, 190/883, 192/827 with QSL omitted; 1.20.4 98/69, 52/86, 158/145, 160/145 with QSL; 1.21.1 92/68, 56/83, 121/171, 97/139 with QSL; 1.21.11 90/78, 64/98, 123/141, 123/96; 26.1 91/71, 75/81, 118/115, 116/72; 26.1.1 94/74, 79/82, 72/118, 70/75; 26.1.2 97/74, 82/82, 73/117, 71/73; 26.2 98/73, 91/74, 135/125, 133/80; and 26.3 98/73, 91/74, 109/79, 112/34, matching 2.1.5 except 1.20.4 `corpusQuiltServer` at 160/145 due to owo-lib and nested Jankson), 4 passing tests in `examples/crystal-garden` (`build gameTests "-PplexusTests=crystal_garden:*" -PplexusLocalSdk` after `publishToMavenLocal`), and 34 window task runs executed one at a time 20 s apart (`corpusQuiltClient` on 1.20.1, 1.20.4, 1.21.1, and 1.21.11 run twice, the second time without MineLights; `clientWorldReloadTest` across all 9 versions; `corpusForgeClient` on 1.20.1, 1.20.4, 1.21.1, and 1.21.11; `corpusNeoForgeClient` on 1.20.4, 1.21.1, and 1.21.11; `corpusFabricNeoForgeClient` on 1.20.4 and 1.21.1; `launcherProfileForgeTest` on 1.20.1, 1.20.4, 1.21.1 passing on isolated rerun after a Balm 21.0.67 `BalmClientRuntimeSpi` `NoSuchElementException` in `sided_setup`, and 1.21.11; `launcherProfileNeoForgeTest` on 1.20.4, 1.21.1, and 1.21.11; and `launcherProfileTest` on 26.3).

### Known Limitations

- Quilt corpus jars left out of client window runs (`brokenOnQuiltClient` in `plexus-bootstrap/build.gradle.kts`) because they stop the game or depend on outside services as under Quilt Loader: LAN Properties 1.0.0 (Sparkweave's Mixin plugin loads `UUIDUtil` before Mixin can apply LAN Properties' configuration), Utility Belt 2.0.1 (registers a key mapping before the client exists), Keybind Profiles 1.2 (missing library `me.wawwior.config`), Lightning Podoboo 1.0.12 (nested Polymer 0.7.1 makes `ClientboundCustomPayloadPacket.KNOWN_TYPES` immutable before QSL networking's client init), and Enchant Icon 1.1.1-13 (access widener not declared in `quilt.mod.json`; left out on every version) on 1.20.4; Create Empty Package 1.0.0 and Create: Dreams & Desires 0.1d (built against other Create releases), LambdaBetterGrass 1.5.2 (its `MainMixin` target is absent in 1.20.1), and standalone Locki 0.11.1 (uses QSL without declaring it) on 1.20.1; Icarus 4.2.0 (QSL classes missing from Quilted Fabric API 11.0.0-alpha.3; why it did not stop the game test server is not known) on 1.21.1; Even Better Moon & Sun 1.1.0 (Mixin descriptor mismatch between `ChunkAccess` and `LevelChunk`) on 1.21.11; and across all versions, Kit Tunes 0.7.0 (downloads a native library from the internet at client start and stops the game when that fails) and MineLights 2.3.8.4 (downloads `MineLights.exe` at client start, runs it as a separate lighting server process on the PC that displays tray notices, and searches the local network for lighting devices).
- owo-lib 0.11.2 on the Minecraft 1.20.1 dedicated server and XDLib 3.1.0 on 1.21.1 are left out of `corpusQuiltServer` because both replace the EULA check with an interactive console prompt that reads standard input, which headless runs lack (owo-lib 0.11.2 fails with `NoSuchElementException`).
- owo-lib 0.12.6 is not loaded on the Minecraft 1.20.4 dedicated server in `corpusQuiltServer` due to link check `PLEXUS-COMPAT-111` for missing Fabric API client rendering classes `HudRenderCallback` and `TooltipComponentCallback`.
- QSL in Minecraft 1.20.1 Quilt corpus runs and QSL beside Forge or NeoForge in corpus runs are still left out.
- A non-fatal Fabric API lifecycle-events `WorldChunkMixin` `setBlockEntity` injection error is still logged on Forge 1.20.1.
- Quilt mods next to NeoForge 20.4 and 21.1 in a client window were not run.
- Startup and memory optimization figures have no same-session alternating measurement.
- Upgrading Quilt API to `0.31.0-beta.4` remains pending.
- Manual checks (installer window and `MANUAL_QA_CHECKLIST`) still require a person.

## 2.1.5 — 2026-11-09

### Summary

Plexus Mod Loader 2.1.5 enables Fabric mods to run in client windows alongside NeoForge 20.4.253 by isolating foreign network payloads, bridges local captures on host-patched delegate methods such as `RenderRegionCache.createRegion`, runs Origins 1.10.2 and Apoli 2.9.2 on Minecraft 1.20.1 by deferring method-ending and return hooks to a late transformation pass, resolves local variable table and private enum constructor incompatibilities on Forge 1.20.1 patched classes to include Cardinal Components API 5.2.3 and Metal Pipe 1.0.5 in `corpusQuiltForge`, retains QSL in Quilt corpus runs on 1.20.4 and 1.21.1, prioritizes standalone nested mod providers in `CrossLoaderModResolver`, and patches FML's `ModList` to query foreign mods across all supported pre-26.1 Forge and NeoForge versions.

### Improvements & Fixes

- Allow Fabric mods to run in a NeoForge 20.4.253 (Minecraft 1.20.4, FML 2) client window by adding `NeoForgeFml2ForeignPayloads` transformation rules to NeoForge 20.4's `NetworkRegistry` (`canSendPacket` clientbound/serverbound, `onModdedPacketAtServer`, `onModdedPacketAtClient`, `filterGameBundlePackets`) to delegate custom payloads to their own loaders and using `ForeignPayloads.Host` to inspect configuration and play registrations to distinguish NeoForge payloads from foreign ones (ADR-0026 point 40), resolving client negotiation disconnects ("Incompatible client! Please use NeoForge 20.4.253") and packet rejections ("Tried to send minecraft:register packet to a client that does not support it"), verified via `corpusFabricNeoForgeClient` on 1.20.4 (world reached, 200 client ticks, left) and 1.21.1.
- Support host-patched delegate methods by moving Fabric `@Inject` handlers that capture locals at `RETURN`/`TAIL` (such as Fabric API `fabric-block-view-api-v2` `ChunkRendererRegionBuilderMixin` with `CAPTURE_FAILHARD`) to the added overload holding the vanilla body through a bridge (`HostPatchAdjustments`) when a host loader's patch converts a vanilla method into a delegate (NeoForge 20.4.253 `RenderRegionCache.createRegion`) while keeping handlers without captured locals on the original method, fixing the "Invalid descriptor" client crash when building chunk meshes next to NeoForge 20.4.
- Enable Origins 1.10.2 / Apoli 2.9.2 to run on Minecraft 1.20.1 by running Plexus head hooks that can end a method (`HeadHookResult` `CANCEL_IF_TRUE`, `RETURN_IF_NON_NULL`, such as `plexus:block_break`) and hooks before a return (`InvokeHookBeforeReturn`) in the late transformation pass (`ClassTransformExecutor.transformLate`) after loader bridges' Mixin rather than the early pass (where an early `ireturn` shifted Apoli's `@At("RETURN", ordinal = 4)` in `ServerPlayerGameMode.destroyBlock`, causing "LVT ... has incompatible changes at opcode 177"), while keeping non-ending head hooks (`CONTINUE`) in the early pass, scoping `ParameterFrames.keepParameters` to methods with `InvokeHookBeforeReturn`, and updating `worldCreateSaveTest` expected log lines for two-pass transformation of classes such as `MinecraftServer`.
- Resolve incompatibilities with javac-compiled MinecraftForge 1.20.x patched classes on Forge 1.20.1 (Forge 47): rewrite Fabric/Quilt positional `LocalCapture` into MixinExtras `@Local` captures by type via `HostCapturedLocals` when each type maps to a single slot in the patched method (`PLEXUS-COMPAT-212` otherwise), allowing Cardinal Components API 5.2.3 to run in Forge's patched `FallingBlockEntity.tick`; and restore vanilla package access to enum constructors made private by Forge patches via `HostEnumConstructors` (read from the vanilla jar), allowing Metal Pipe 1.0.5 (`EnchantmentCategory` constant with a body) to run next to Forge 1.20.1, so `corpusQuiltForge` on 1.20.1 no longer leaves them out.
- Update cross-loader mod resolution (`CrossLoaderModResolver`) so that when multiple nested copies share a mod ID, a nested copy that only provides that ID and is the sole copy of its own mod ID wins (matching Quilt Loader's rule requiring the only copy of a required mod to load), fixing Quilted Fabric API 7.7.0 on 1.20.1 being omitted entirely when its `quilted_fabric_api_base` (providing `fabric-api-base` 0.4.31) lost to a newer nested `fabric-api-base` 0.4.32 in a Fabric mod.
- Retain QSL / Quilted Fabric API in `corpusQuilt` and `corpusQuiltServer` runs on Minecraft 1.20.4 and 1.21.1 (omitting Fabric API's own jar to avoid duplicate IDs), while excluding corpus mods that stop a server with QSL as they would under Quilt Loader (client classes loaded in init entrypoints, Regedit for 1.20.2, Tools of Perseus for 1.19.2, jars naming missing classes, Simple Voice Chat 2.6.27 for 1.21.1 whose nested QSL resource loader redirects the same `Language.loadDefault` call as Quilted Fabric API's resource loader, and Custom Player Models 0.6.27a using QSL lifecycle events not held by Quilted Fabric API 11.0.0-alpha.3), while continuing to leave QSL out of 1.20.1 Quilt corpus runs (where over ten mods load client classes in init entrypoints and CristelLib 1.1.2's Mixin plugin triggers a `NoSuchMethodError` on `PackResources.getActivationType` before QSL's resource loader injects `QuiltResourcePack`) and out of all corpus runs beside Forge or NeoForge.
- Enable FML `ModList` to query other loaders' mods on pre-26.1 Forge and NeoForge versions (ADR-0025): patch `ModList` instance lookups (`getModFileById` via `fileById`, `isLoaded` via `indexedMods`) via `ForgeModListPatch` `Shape.FORGE_1` on MinecraftForge 47 to 61 (Minecraft 1.20.1, 1.20.4, 1.21.1, 1.21.11) to delegate to Plexus Mod Loader's `ForeignModList` (`PLEXUS-COMPAT-211` if the code differs), verified on 1.20.1 answering for 29 foreign mods; and patch `ModList` in FML's `fml_loader` BOOT module via `Shape.NEOFORGE_MODLAUNCHER` on NeoForge 20.4.253 (FML 2) and 21.1.265 (FML 4) with responses supplied by `NeoForgeForeignModList` implementing `neoforgespi` (`PLEXUS-COMPAT-218` if the code differs), installed by `PlexusModLauncher` and verified on 1.21.1 (15 mods) and 1.20.4 (57 mods), resolving the limitation across all supported Forge and NeoForge versions.
- Verify the 2026-11-09 release on Java 25 with `check`, `build-logic` `check`, headless suites on all 9 supported versions (`serverBootSmokeTest`, `worldCreateSaveTest`, `gameTests *:*`, and `compatibilityMatrix`, 127-155 s per version; updating expected log lines for two-pass transformation of `MinecraftServer`), `compatibilityCorpus` on all 9 versions (loaded / not loaded: 1.20.1 `corpusFabric` 57/34, `corpusFabricForge` 29/50, `corpusQuilt` 190/883, `corpusQuiltServer` 192/827; 1.20.4 `corpusFabric` 98/69, `corpusFabricForge` 52/86, `corpusQuilt` 158/145, `corpusQuiltServer` 160/143; 1.21.1 `corpusFabric` 92/68, `corpusFabricForge` 56/83, `corpusQuilt` 121/171, `corpusQuiltServer` 97/139; 1.21.11 `corpusFabric` 90/78, `corpusFabricForge` 64/98, `corpusQuilt` 123/141, `corpusQuiltServer` 123/96; 26.1 `corpusQuilt` 118/115, `corpusQuiltServer` 116/72; 26.1.1 72/118 and 70/75; 26.1.2 73/117 and 71/73; 26.2 135/125 and 133/80; 26.3 109/79 and 112/34), separate development runs for `corpusQuiltForge` 1.20.1 (110 loaded / 909 not loaded, with Metal Pipe 1.0.5 and Cardinal Components API 5.2.3 included), `corpusFabricNeoForge` 1.21.1 (15/40) and 1.20.4 (57/80), and `corpusFabricForge` 1.20.1, and all 26 window tasks run one at a time 20 s apart (`clientWorldReloadTest` across all 9 versions; `corpusForgeClient` on 1.20.1, 1.20.4, 1.21.1, and 1.21.11; `corpusNeoForgeClient` on 1.20.4, 1.21.1, and 1.21.11; `launcherProfileForgeTest` on 1.20.1, 1.20.4, 1.21.1, and 1.21.11; `launcherProfileNeoForgeTest` on 1.20.4, 1.21.1, and 1.21.11; `corpusFabricNeoForgeClient` on 1.20.4 and 1.21.1; and `launcherProfileTest` on 26.3).

### Known Limitations

- QSL in the Minecraft 1.20.1 Quilt corpus runs (where over ten corpus mods load client classes in their init entrypoints and CristelLib 1.1.2's Mixin plugin triggers a `NoSuchMethodError` on `PackResources.getActivationType` before QSL's resource loader injects `QuiltResourcePack`) and QSL beside Forge or NeoForge in corpus runs are still left out.
- A non-fatal Fabric API lifecycle-events `WorldChunkMixin` `setBlockEntity` injection error is logged on Forge 1.20.1.
- Startup and memory optimization figures have no same-session alternating measurement.
- Upgrading Quilt API to `0.31.0-beta.4` remains pending.
- Manual checks (installer window and `MANUAL_QA_CHECKLIST`) still require a person.

## 2.1.4 — 2026-11-08

### Summary

Plexus Mod Loader 2.1.4 keeps obfuscated stack map frames unchanged in remapped pre-26.1 game jars so the Minecraft 1.20.1 Quilt game test server runs, fixes Forge 47 and NeoForge 20.4 startup, mod discovery, and enum extension issues so `corpusQuiltForge` passes on 1.20.1, and verifies installed launcher profiles on Forge 1.20.1, 1.20.4, 1.21.1, and 1.21.11 and NeoForge 1.20.4, 1.21.1, and 1.21.11 as well as Fabric client windows alongside NeoForge 21.1.265.

### Improvements & Fixes

- Keep the obfuscated jar's stack map frames as they are in remapped pre-26.1 game jars (remapper revision 5, regenerating remapped jars on first launch) and make `this` and parameters live in frames only inside methods changed by a Plexus transform rule (moving `ParameterFrames` into `ClassTransformExecutor` in the transform engine), fixing Mixin 0.8.7 local capture broken by revision 4's widened frames in Cardinal Components API 5.2.3's block-module implicit `@ModifyVariable` in `BlockInput.place` (1.20.1) and Fabric API's lifecycle `LocalCapture` in `LevelChunk.setBlockEntity` while keeping QSL passing on 1.20.1, 1.20.4 (Polymer), and 1.21.1.
- Include `corpusQuilt` on Minecraft 1.20.1 in `compatibilityCorpus` now that the 1.20.1 Quilt game test server runs past Cardinal Components API, loading 184 mods with 877 not loaded (leaving Graphene 1.5.0 out of that run because its server tick handler loads an unmapped client class) alongside 186 loaded / 821 not loaded on the 1.20.1 Quilt dedicated server.
- Fix startup crashes (`PLEXUS-COMPAT-208`) on Forge 1.20.1 (Forge 47) in installed launcher profiles, where `securejarhandler` 2.1.10 on the JVM class path needs `java.lang.invoke` opened and a `union:` URL handler, by passing the Java agent's JDK module access to the Forge game host, opening `java.lang.invoke`, and installing the `union:` URL handler shared with NeoForge, passing `launcherProfileForgeTest` on 1.20.1, 1.20.4, 1.21.1, and 1.21.11 and `launcherProfileNeoForgeTest` on 1.20.4, 1.21.1, and 1.21.11 (installed Forge and NeoForge launcher profiles on 1.20.1, 1.20.4, and 1.21.1 were unverified in 2.1.3).
- Fix NeoForge 20.4 (FML 2) stopping with "Missing language javafml version" by leaving out `javafml` mods whose `mods.toml` has an empty or missing `loaderVersion` before FML starts (`PLEXUS-COMPAT-217`), allowing multi-loader jars such as YACL 3.6.6 to run through the Fabric bridge so Zoomify finds YACL.
- Fix Forge 47 (Minecraft 1.20.1) stopping with "has mods that were not found" by leaving `javafml` jars whose `mods.toml` declares a mod with no matching `@Mod` class (data packs packaged as mods and multi-loader Quilt or Fabric jars carrying another loader's `mods.toml`, such as a Sinytra Connector placeholder) out of Forge discovery (`PLEXUS-COMPAT-209`) so multi-loader jars fall back to the Quilt or Fabric bridge, while leaving Forge 49 and later unaffected.
- Fix Forge's `RuntimeEnumExtender` failing with "Enum has create method but we could not find $VALUES" when a Fabric or Quilt access widener widens an enum's `$VALUES` field (such as `EnchantmentCategory` on Forge 1.20.1) by showing the plugin `$VALUES` with its compiled flags (`private static final synthetic`) and restoring the widened access afterwards.
- Pass `corpusQuiltForge` (Quilt mods next to Forge) on Minecraft 1.20.1 with 98 loaded mods, leaving Metal Pipe 1.0.5 (illegal access to Forge's private `EnchantmentCategory` constructor) and Cardinal Components API 5.2.3 (local variable mismatch in Forge's patched `FallingBlockEntity.tick`) out of that run.
- Verify Fabric mods next to NeoForge 21.1.265 (Minecraft 1.21.1) in a game client window, passing `corpusFabricNeoForgeClient` after reaching the world, running 200 ticks, and leaving.
- Verify the 2026-11-08 release on Java 25 with `check`, `build-logic` `check`, headless runs on all 9 supported versions (`serverBootSmokeTest`, `worldCreateSaveTest`, `gameTests *:*`, and `compatibilityMatrix`, 172-213 s per version), `compatibilityCorpus` on all 9 versions (last-stage loaded / not loaded: 1.20.1 Quilt server 186 / 821, 1.20.4 111 / 153, 1.21.1 109 / 123, 1.21.11 123 / 96, and 26.1 Quilt server 116 / 72), and all 20 window tasks run one at a time 20 s apart (`clientWorldReloadTest` on 1.20.1, 1.20.4, 1.21.1, and 1.21.11, with 26.x not rerun as no 26.x game-layer code changed since 2.1.3; `corpusForgeClient` and `launcherProfileForgeTest` on 1.20.1, 1.20.4, 1.21.1, and 1.21.11; `corpusNeoForgeClient` and `launcherProfileNeoForgeTest` on 1.20.4, 1.21.1, and 1.21.11; `corpusFabricNeoForgeClient` on 1.21.1; and `launcherProfileTest` on 26.3).

### Known Limitations

- Running Fabric mods next to NeoForge 20.4.253 (Minecraft 1.20.4) in a client window disconnects the client during NeoForge 20.4 network negotiation ("Incompatible client! Please use NeoForge 20.4.253") when Fabric API networking is present, while headless runs are unaffected.
- Origins 1.10.2 / Apoli on Minecraft 1.20.1 does not run yet because Plexus block-break hooks change `ServerPlayerGameMode.destroyBlock` and Apoli's local capture there still fails.
- Pre-26.1 Quilt corpus runs still leave QSL out, as several corpus mods stop a server under QSL just as they would under Quilt Loader.
- On Minecraft 1.20.1 next to Forge, Metal Pipe 1.0.5 (illegal access to Forge's private `EnchantmentCategory` constructor) and Cardinal Components API 5.2.3 (local variable mismatch in Forge's patched `FallingBlockEntity.tick`) do not run.
- FML's `ModList` does not list other loaders' mods.
- Manual checks (installer window and `MANUAL_QA_CHECKLIST`) still require a person.

## 2.1.3 — 2026-11-08

### Summary

Plexus Mod Loader 2.1.3 runs Quilt Standard Libraries (QSL) and Quilted Fabric API on Minecraft 1.20.1, 1.20.4, and 1.21.1 with automatic first-launch downloads, enables Fabric and Quilt mods headless alongside NeoForge 20.4.253 (1.20.4) and 21.1.265 (1.21.1), and verifies game client windows on Forge 1.20.1, 1.20.4, and 1.21.1 and NeoForge 20.4 and 21.1.

### What's New

- Run Quilt Standard Libraries (QSL) / Quilted Fabric API on Minecraft 1.20.1, 1.20.4, and 1.21.1 (ADR-0048), automatically downloading pinned, SHA-512-checked Quilted Fabric API builds on first launch when an installed Quilt mod needs a QSL module (`PLEXUS-DISCOVERY-006` / `PLEXUS-DISCOVERY-007`, enabled by default like Fabric API and disabled via `-Dplexus.qsl=off`), verified on game test servers with Quilted Fabric API alone on 1.20.1, 1.20.4, and 1.21.1 and with Polymer (Lightning Podoboo) on 1.20.4.
- Run Fabric and Quilt mods headless in the same game as NeoForge 21.1.265 (Minecraft 1.21.1) and NeoForge 20.4.253 (1.20.4) with one shared Mixin, passing `corpusFabricNeoForge` (1.21.1: 15 loaded / 40 not loaded; 1.20.4: 48 / 80), `corpusFabricOnNeoForge` (1.21.1: 69 / 88; 1.20.4: 65 / 89), and `corpusQuiltNeoForge` (1.21.1: 72 / 194; 1.20.4: 77 / 179), while leaving out Fabric API's own build when Forgified Fabric API is present on 1.21.1, not listing other loaders' mods in FML's `ModList`, and leaving client windows unchecked for this combination.
- Verify Forge and NeoForge game client windows one window at a time using the real-mod corpus with the `plexus-client-session` driver (reaching the world, running 200 client ticks, and leaving), passing `corpusForgeClient` on Minecraft 1.20.1, 1.20.4, 1.21.1, and 1.21.11 and `corpusNeoForgeClient` on 1.20.4 (NeoForge 20.4.253), 1.21.1 (21.1.265), and 1.21.11 (21.11.48).

### Improvements & Fixes

- Preserve the obfuscated jar's stack map frames in remapped pre-26.1 game jars with `this` and parameters kept live in every frame (remapper revision 4, `ParameterFrames`), fixing implicit `@ModifyVariable` injections (such as QSL's `EnchantmentMenu`) that recomputed frames broke because Mixin 0.8.7 reads locals from frame kinds, avoiding Minecraft client library downloads in the installer just for the remap, and regenerating remapped jars on first launch.
- Fix game test server startup on Minecraft 1.20.1, 1.20.4, and 1.21.1 so it no longer re-runs `BuiltInRegistries.bootStrap` before tests (performing only freeze and validate), ensuring QSL `init` entrypoints run once.
- Fix launcher world quick play (`--quickPlaySingleplayer`) on Forge 1.21.1 and 1.20.x by starting Forge's game event bus before the integrated server so `ServerStartingEvent` reaches mods, preventing Xaero's Minimap and World Map from disconnecting the player ("Error loading server world map properties") and passing client window verification on Forge 1.21.1 (`corpusForgeClient`).
- Fix Forge 1.20.x SRG translation so a Mixin method selector that is a bare SRG name of an overloaded method receives the Mojang descriptor unless overrides give the ID other descriptors, resolving Entity Model Features' `MixinModelPart` picking the wrong `render` overload on Forge 1.20.4.
- Fix Forge 1.20.x SRG translation so a Mixin method selector that names its owner, such as `Lnet/minecraft/client/renderer/entity/layers/ParrotOnShoulderLayer;m_117317_` (Entity Texture Features' `MixinShoulderParrotFeatureRenderer` `@ModifyArg`), also receives the Mojang descriptor when the Mojang name is overloaded, preventing Mixin from picking the wrong `render` overload and crashing the Forge 1.20.4 client ("failed injection check, (0/1) succeeded").
- Fix the Forge and NeoForge ModLauncher bridge so the class loader handed to launch plugins in `initializeLaunch` builds a class with the other launch plugins and transformers applied, under the plugin's name, as ModLauncher does, allowing Mixin's class metadata to see access transformer changes and resolving Forgified Fabric API's `@ModifyVariable` failing with `LVTGeneratorError` ("Could not locate method metadata for renderHitOutline") on NeoForge 21.1 where an access transformer made `LevelRenderer.renderHitOutline` public.
- Fix loader detection for NeoForge 20.4 mods whose `mods.toml` names no loader (Entity Texture Features, BadOptimizations, ImmediatelyFast, Mouse Tweaks, and Dynamic FPS) by recognising them as NeoForge mods from their classes so NeoForge runs instead of MinecraftForge leaving 31 NeoForge mods out (`PLEXUS-COMPAT-221`), with the NeoForge 20.4 client window reaching the world and leaving after 200 ticks.
- Fix `IllegalAccessError` failures on Forge 1.20.1 and NeoForge 21.1 when Mixins target library classes (such as FancyMenu targeting LWJGL's `GLFW`) by using the library class untransformed as under ModLauncher instead of making an empty class in the game class loader.
- Update `PLEXUS-COMPAT-303`, `PLEXUS-COMPAT-308`, and `PLEXUS-COMPAT-311` messages to name QSL's releases (1.20.1, 1.20.4, and 1.21.1) instead of saying QSL has no release for 26.x.

### Known Limitations

- On the Minecraft 1.20.1 Quilt game test server, the Cardinal Components API 5.2.3 block module stops on an implicit `@ModifyVariable` in `BlockInput.place` where the obfuscated frames chop parameters.
- Origins 1.10.2 / Apoli on Minecraft 1.20.1 does not run yet because Plexus block-break hooks rewrite `ServerPlayerGameMode.destroyBlock`.
- Pre-26.1 Quilt corpus runs still leave QSL out, as several corpus mods stop a server under QSL just as they would under Quilt Loader.
- On Minecraft 1.20.1, `corpusQuiltForge` stops at Cardinal Components' `FallingBlockEntity` Mixin next to Forge (`PLEXUS-COMPAT-225`), before the `RuntimeEnumExtender` `$VALUES` point.
- Manual checks (installer window and `MANUAL_QA_CHECKLIST`) still require a person.

## 2.1.2 — 2026-11-08

### Summary

Plexus Mod Loader 2.1.2 enables Fabric API alongside MinecraftForge on Minecraft 1.20.1 and 1.20.4, runs Quilt mods headless on 1.20.1, 1.20.4, 1.21.1, and 1.21.11, and verifies Forge 61.2.5 and NeoForge 21.11.48 in game client windows on 1.21.11.

### What's New

- Run Fabric API next to MinecraftForge on Minecraft 1.20.1 (Forge 47.4.28) and 1.20.4 (Forge 49.2.13) by opening reviewed host-final methods (specifically `Ingredient.toNetwork` for `CustomIngredientImpl`), reported as informational `PLEXUS-COMPAT-228` (ADR-0047), extending automatic Fabric API download (ADR-0046) to Forge on both versions, and passing headless real-mod runs (`corpusFabricForge`) with `fabric-recipe-api-v1` loaded (1.20.1: 29 loaded / 50 not loaded; 1.20.4: 52 / 86; 1.21.1, 1.21.11, 26.2, and 26.3 unchanged and passing).
- Run Quilt mods headless on Minecraft 1.20.1, 1.20.4, 1.21.1, and 1.21.11, bundling Quilt Config 1.3.3 (Apache-2.0) and Quilt Loader's QuiltConfig API saving configs as JSON5, preserving Mixin refmap keys during intermediary-to-Mojang translation, and resolving `@Accessor` and `@Invoker` names inside target classes, verified on dedicated servers up to the EULA check (1.20.1: 189 loaded / 821 not loaded; 1.20.4: 111 / 153; 1.21.1: 109 / 123; 1.21.11: 123 / 96) and on game test servers (1.20.4: 112 / 153; 1.21.1: 115 / 173; 1.21.11: 123 / 141).
- Run Forge and NeoForge in game windows on Minecraft 1.21.11 with Forge 61.2.5 and NeoForge 21.11.48, verified using real-mod sets in development environments and installed launcher profiles joining a world for 200 ticks and leaving via the new `plexus-client-session` test mod.
- Add an optional pinned Quilted Fabric API download for Minecraft 1.20.1, 1.20.4, and 1.21.1 (`PLEXUS-DISCOVERY-006` added, `PLEXUS-DISCOVERY-007` failed), disabled by default and enabled via `-Dplexus.qsl=on` (ADR-0048), noting that pre-26.1 Quilt Standard Libraries (QSL) / Quilted Fabric API do not run yet due to differing stack map frames in remapped game jars and that no QSL exists for 1.21.11 or 26.x.

### Improvements & Fixes

- Fix launch stops (`PLEXUS-TRANSFORM-002` under rule `plexus:server_tick_events`) in installed launcher profiles with Fabric API next to Forge 1.21.11 by excluding the obfuscated Minecraft jar on the JVM class path from library inspection so host-patch checks inspect Forge's patched classes.
- Fix Forge's `field_to_method` coremod failure ("Field climateSettings is not private") when Fabric API widens field access, and exclude mods overriding unreviewed host-final methods with `PLEXUS-COMPAT-224` instead of stopping the game.
- Fix automatic Fabric API downloads being triggered by multi-loader universal jars that the host loader already runs, such as CustomSkinLoader next to Forge.
- Fix pre-launch and compatibility handling on Minecraft 1.20.1, 1.20.4, and 1.21.1 by excluding Forge mods with missing language loaders (such as libIPN needing Kotlin for Forge) with `PLEXUS-COMPAT-209`, renaming nested jars under `META-INF/jars/` from SRG to Mojang names on Forge 1.20.x, allowing Plexus Mods alongside NeoForge 20.4 and 21.1 without stopping launch, and treating dual-manifest jars requiring neoforge (such as Entity Culling for 1.20.4) strictly as NeoForge mods.
- Keep Fabric and Quilt mods separate from NeoForge 20.4 (1.20.4) and 21.1 (1.21.1), where NeoForge's boot-layer Mixins in FML and ModList require further development.
- Keep game windows on Minecraft 1.20.1, 1.20.4, and 1.21.1 unverified pending individual mod fixes (Xaero's World Map disconnects on Forge 1.21.1; Entity Model Features Mixin descriptor fails on Forge 1.20.4; FancyMenu Mixin into LWJGL GLFW fails with an IllegalAccessError between modules on Forge 1.20.1 and NeoForge 21.1; Entity Texture Features and BadOptimizations fail mod construction on NeoForge 20.4; Cardinal Components API block module stops the 1.20.1 Quilt game test server).

### 주요 변경

#### Fabric·Quilt
- Minecraft 1.20.1(Forge 47.4.28) 및 1.20.4(Forge 49.2.13)에서 MinecraftForge 옆 Fabric API를 실행할 수 있도록 지원합니다. Forge가 `final`로 지정한 `Ingredient.toNetwork`를 Fabric API의 `CustomIngredientImpl`이 오버라이드할 때, 사전에 검토된 호스트 `final` 메서드 목록(여기서는 정확히 `Ingredient.toNetwork`)에 한해 해당 Fabric·Quilt 클래스에 메서드를 개방하고 정보 코드 `PLEXUS-COMPAT-228`을 기록합니다(ADR-0047). 목록에 없는 호스트 `final` 메서드는 게임을 멈추는 대신 `PLEXUS-COMPAT-224`와 함께 모드를 제외하며, Fabric API가 필드 접근 범위를 넓혔을 때 Forge의 `field_to_method` 코어모드가 실패(`Field climateSettings is not private`)하던 문제를 해결했습니다. 헤드리스 실제 모드 실행(`corpusFabricForge`)에서 1.20.1은 29개 로드 / 50개 미로드, 1.20.4는 52개 로드 / 86개 미로드되었고 `fabric-recipe-api-v1`이 정상 로드되었으며, 1.21.1, 1.21.11, 26.2, 26.3은 변경 없이 통과했습니다.
- 자동 Fabric API 다운로드(ADR-0046)가 1.20.1 및 1.20.4의 Forge 환경에서도 Fabric API를 자동으로 추가하도록 확장되었습니다. 또한 `CustomSkinLoader`의 유니버설 jar처럼 호스트 로더가 자체 실행하는 다중 로더 지원 jar로 인해 자동 Fabric API 다운로드가 잘못 트리거되던 동작을 수정했습니다.
- Quilt 모드가 Minecraft 1.20.1, 1.20.4, 1.21.1, 1.21.11에서 헤드리스로 실행됩니다. 중첩 모드를 포함한 실제 Quilt 모드 세트의 로드 / 미로드 결과는 전용 서버(EULA 확인까지)에서 1.20.1 189 / 821, 1.20.4 111 / 153, 1.21.1 109 / 123, 1.21.11 123 / 96이며, 게임 테스트 서버(월드 생성, GameTest, 저장)에서 1.20.4 112 / 153, 1.21.1 115 / 173, 1.21.11 123 / 141입니다(1.20.1 게임 테스트 서버는 `Cardinal Components API` 블록 모듈로 인해 정지됨). `Quilt Config` 1.3.3(Apache-2.0) 및 Quilt Loader의 `QuiltConfig` API를 번들하고 모드 설정 파일은 JSON5로 저장하며, Intermediary에서 Mojang 매핑으로 변환할 때 Mixin refmap 키를 유지하고 대상 클래스 내부의 `@Accessor` 및 `@Invoker` 이름을 정상 해석합니다.
- 26.1 이전 Quilt Standard Libraries(QSL) 및 Quilted Fabric API는 재매핑된 게임 jar의 스택 맵 프레임 차이로 Mixin이 실패하여 아직 기본 실행되지 않습니다. 1.20.1, 1.20.4, 1.21.1용 고정 빌드 다운로드(`PLEXUS-DISCOVERY-006` 추가, `PLEXUS-DISCOVERY-007` 실패)를 구현했으나 기본값은 꺼짐 상태이며 `-Dplexus.qsl=on`으로 활성화할 수 있습니다(ADR-0048). 1.21.11 및 26.x용 QSL은 제공되지 않습니다.

#### Forge·NeoForge
- 설치된 런처 프로필 실행 시 JVM 클래스패스의 난독화된 Minecraft jar를 라이브러리로 인식하지 않도록 수정하여 호스트 패치 검사가 Forge의 패치 클래스를 정상 참조하도록 개선했습니다. 이를 통해 설치된 프로필의 Forge 1.21.11 환경에서 Fabric API 실행 시 발생하던 기동 중단(`PLEXUS-TRANSFORM-002`, 규칙 `plexus:server_tick_events`)을 해결했습니다.
- 1.20.1, 1.20.4, 1.21.1 환경의 Forge·NeoForge 호환성을 개선했습니다. 설치되지 않은 언어 로더를 요구하는 Forge 모드(`Kotlin for Forge`가 필요한 `libIPN`)는 전체 모드 실행을 멈추지 않고 실행 전 `PLEXUS-COMPAT-209`로 안전하게 제외합니다. Forge 1.20.x에서 `META-INF/jarjar/` 외에 `META-INF/jars/` 경로의 중첩 jar도 SRG에서 Mojang 이름으로 매핑을 변환하며, `mods.toml`과 `neoforge.mods.toml`을 모두 포함하고 `mods.toml`에서 `neoforge`를 요구하는 jar(1.20.4용 `Entity Culling`)는 NeoForge 전용 모드로만 인식합니다.
- NeoForge 20.4(1.20.4) 및 21.1(1.21.1) 환경에 Plexus 모드가 함께 존재해도 기동이 중단되지 않도록 수정했습니다(해당 버전의 NeoForge 모드는 `ModList`를 통해 Plexus 모드를 조회하지 않음). 단, FML 부트 레이어의 NeoForge 자체 Mixin 및 `ModList` 처리가 추가로 필요하여 NeoForge 20.4 및 21.1 옆에서의 Fabric 및 Quilt 모드 실행은 아직 지원되지 않습니다.

#### 게임 창 검증
- Minecraft 1.21.11에서 Forge 61.2.5 및 NeoForge 21.11.48 환경의 실제 모드 세트 게임 창 검증(개발 환경 및 설치된 런처 프로필에서 월드 진입, 200틱 유지, 퇴장)을 통과했습니다. 1.x 버전의 Forge 및 NeoForge 창 테스트는 200틱 동안 플레이하고 월드를 종료하는 신규 테스트 모드 `plexus-client-session`을 통해 구동되었습니다.
- 1.20.1, 1.20.4, 1.21.1의 게임 창 실행은 개별 모드 이슈로 인해 아직 완료되지 않았습니다. Forge 1.21.1에서는 `Xaero's World Map`에 의한 플레이어 연결 끊김, Forge 1.20.4에서는 `Entity Model Features`의 Mixin 디스크립터 실패, Forge 1.20.1 및 NeoForge 21.1에서는 `FancyMenu`의 LWJGL `GLFW` 대상 Mixin 오류(모듈 간 `IllegalAccessError`로 인한 Plexus 모드 로더 한계), NeoForge 20.4에서는 `Entity Texture Features` 및 `BadOptimizations`의 모드 인스턴스 미생성으로 중단되어 해당 버전들의 창 검증은 미완료 상태입니다.
- 2026-11-08 릴리스 전 검증으로 `check`, `build-logic`의 `check`, 9개 버전 헤드리스 검증(서버 부팅, 월드 저장, GameTest, 호환성 매트릭스, 1.x Quilt 및 Forge+Fabric API 실행이 추가된 실제 모드 코퍼스), 독립 프로젝트 `crystal-garden`, 9개 버전의 게임 창 내 클라이언트 월드 재접속(`clientWorldReloadTest`), 설치된 런처 프로필 3종(Fabric, Forge, NeoForge) 및 1.21.11 Forge/NeoForge 창 테스트를 모두 완료했습니다.

## 2.1.1 — 2026-11-08

### Summary

Plexus Mod Loader 2.1.1 automatically downloads a pinned Fabric API build on first launch when Fabric or Quilt mods are present without it, and runs Fabric API's recipe module next to NeoForge on Minecraft 26.1, 26.1.1, and 26.1.2.

### What's New

- Download the pinned Fabric API build for the current Minecraft version from Modrinth on first launch when the `mods` folder has Fabric or Quilt mods without Fabric API or Quilted Fabric API, checking it with SHA-512, keeping it in `.plexus/fabric-api/` in the game folder, and loading it as if it were in the `mods` folder.
- Show the Fabric API download in the early loading window and report `PLEXUS-DISCOVERY-004` in the log when it is added, or `PLEXUS-DISCOVERY-005` if the download fails, with the game still starting and reporting Fabric mods that need Fabric API as missing it as before.
- Use Fabric API from the `mods` folder instead when present, turn off automatic Fabric API with `-Dplexus.fabricApi=off`, and skip adding it next to Forge on Minecraft 1.20.1 and 1.20.4 or NeoForge on 1.20.4 and 1.21.1, where Fabric API cannot run yet.

### Improvements & Fixes

- Fix Fabric API's recipe module (`fabric-recipe-api-v1`) being left out with `PLEXUS-COMPAT-224` on Minecraft 26.1, 26.1.1, and 26.1.2 with NeoForge by letting NeoForge's `Ingredient.hashCode()` serve both loaders, running Fabric's code for every ingredient that is not a NeoForge custom ingredient so Fabric mods' recipe sync channels work next to NeoForge mods (verified headless on 26.1, 26.1.1, and 26.1.2).

## 2.1.0 — 2026-11-07

### Summary

Plexus Mod Loader 2.1.0 extends Fabric, Forge, and NeoForge mod support across Minecraft 1.20 and 1.21 versions, expands Native API events, content, and data edits, adds search to the installer's version list, and relicenses under the MIT License.

### What's New

- Run Fabric mods on Minecraft 1.20.1, 1.20.4, 1.21.1, and 1.21.11 by translating them to Mojang names on the player's computer as 26.x already does, verified with real mods on those versions and 26.3.
- Run Forge mods on Minecraft 1.20.1 (Forge 47.4.28), 1.20.4 (49.2.13), 1.21.1 (52.1.21), and 1.21.11 (61.2.5), renaming SRG member names in Forge 1.20.x and its mods to Mojang names once on the player's machine.
- Run NeoForge mods on Minecraft 1.20.4 (NeoForge 20.4.253), 1.21.1 (21.1.265), and 1.21.11 (21.11.48); 1.20.x/1.21.x Forge/NeoForge were verified headless only with real mods on dedicated and game test servers (client windows not run yet).
- Add Native API events and hooks: `PlayerEvents.TICK`, `InteractionEvents.ATTACK_BLOCK`, `BlockEvents.BREAK_CANCELLED`, `EntityEvents.LEFT_WORLD`, `ALLOW_DEATH`, `AFTER_DAMAGE`, `DROPS`, `KILLED_OTHER`, `EQUIPMENT_CHANGED`, `ChatEvents.SYSTEM_MESSAGE`, and `LootEvents.MODIFY`.
- Add Native API content for tool and armour materials, fuel, compostable and flammable items and blocks, `creativeTab(tab, after)`, villager and wandering trader trades, and `ConfigSpec` and `ModRegistry` for mod-owned data.
- Edit worldgen, trades, and loot in the Native API with `WorldgenRegistrar.removeSpawn`/`removeFeature`, `TradeRegistrar.removeVillagerTrades`/`removeWanderingTrades`, `LootTableEdits` (`addPool`, `removeItem`, `replaceItem`), and `LootDrops.random()`.
- Query craft, furnace, smoker, campfire, and stonecutter recipes via `WorldView.recipes()`, `RecipeLookup.all()`, and `ingredients()`, and access `ItemStackRef` enchantments, lore, unbreakable, and custom model data.
- Search the installer's Minecraft version list as you type, group versions by series, highlight the default version, install from the keyboard, and complete partial CLI versions such as `--minecraft 1.21`.

### Improvements & Fixes

- Fix game test server runs for Fabric mods touching built-in registries by freezing registries once before start so `minecraft:always_pass` is registered when Fabric API's registry sync loads (1.20.1, 1.21.1).
- Fix loading of Fabric mods that use Puzzles Lib's `LOAD` mixin on Minecraft 1.20.4 by dropping dead locals from recomputed stack map frames.
- Fix `PLEXUS-COMPAT-111` exclusions for Fabric mods that fill Fabric Loader's error window (such as ModernFix) by sending the error text to the log instead of leaving those mods out.
- Fix mod resource pack loading on NeoForge 20.4 by supporting its changed `Pack.Info` constructor.
- Fix a possible startup deadlock between the Fabric bridge's Mixin setup and FML's background mod scan.
- Fix Native API trade removals on 26.1-26.3 so trades added by mods are not removed, and report unknown items or professions in removals with `PLEXUS-TRADE-005`.
- Run fewer constant-pool passes during startup link checks and check other loaders only when a game member is missing, so startup link checks do less work.
- Reuse verified checksums for the remap cache key in the installer when reinstalling for a Minecraft version before 26.1.
- Keep Fabric or Quilt mods separate from Forge on 1.20.1/1.20.4 and NeoForge 20.4/21.1 for now, as they do not run together on those versions yet.
- License Plexus Mod Loader under the MIT License instead of MPL-2.0, with every jar carrying the new `LICENSE` in `META-INF`; earlier releases keep the license they were released with, and templates and examples stay MIT-0.

### 주요 변경

#### Fabric·Quilt
- 26.1 이전 버전(1.20.1, 1.20.4, 1.21.1, 1.21.11)에서 Fabric 모드를 플레이어 PC에서 Mojang 이름으로 번역해 실행합니다(ADR-0037). Quilt 모드는 이 버전들에서 판정까지만 했고 실행 검증은 하지 않았습니다. 실제 모드 묶음의 Fabric 모드는 1.20.1, 1.20.4, 1.21.1, 26.3에서 통과했습니다.
- 26.1, 26.1.1, 26.1.2에서 NeoForge가 호스트인 코퍼스 작업(창 작업 제외)이 통과합니다. 26.1.x NeoForge 호스트에서는 `fabric-recipe-api-v1`이 `PLEXUS-COMPAT-224`로 제외되어 Fabric 채널이 등록되지 않으며, `corpusFabricNeoForgeJoin`은 이를 기대값으로 반영합니다(`docs/verification/2.1.0/fabric-quilt.md` 9장).
- 1.21.11 실제 모드 묶음 실행은 레지스트리가 너무 늦게 고정되던 문제를 수정해 통과합니다. 26.2의 `corpusQuiltForge` 기대 개수는 이분 탐색으로 원인을 찾아 중첩된 `fabric-rendering-fluids-v1` 두 사본을 한 번만 세도록 122개 로드·121개 미로드로 갱신했습니다.

#### Forge·NeoForge
- 26.1 이전 버전에서 Forge·NeoForge 모드를 실행합니다(헤드리스 검증, ADR-0038·ADR-0043): Forge는 1.20.1(47.4.28)·1.20.4(49.2.13)·1.21.1(52.1.21)·1.21.11(61.2.5), NeoForge는 1.20.4(20.4.253)·1.21.1(21.1.265)·1.21.11(21.11.48). 이 조합에서는 `PLEXUS-COMPAT-206`·`PLEXUS-COMPAT-216`을 더 내지 않습니다. 1.20.1용 NeoForge는 Forge 47의 갈래라 Forge로 실행합니다.
- Forge 1.20.x에서는 Forge와 모드 jar의 SRG 멤버 이름을 플레이어 PC에서 한 번 Mojang 이름으로 바꿔 둡니다(이후 실행은 크기·수정 시각만 비교).
- `mods.toml`만 있는 NeoForge 20.4 모드는 의존 목록(`neoforge`/`forge`)으로 Forge 모드와 구분합니다. NeoForge 20.4가 바꾼 `Pack.Info` 생성자는 새 진단 코드 `PLEXUS-RESOURCE-012`로 다룹니다.
- 모든 ModLauncher 기반 FML(Forge 47 이후, NeoForge 20.4·21.1)에서 실행 플러그인을 게임 계층이 Minecraft 클래스를 읽기 전에 초기화해, ModernFix 같은 모드의 "loaded too early" Mixin 거부를 없앴습니다.
- 제한: 1.20.x·1.21.1에서 Forge 옆 Fabric 모드, NeoForge 20.4·21.1 옆 Fabric·Quilt 모드는 아직 함께 실행하지 않습니다. 클라이언트 창·설치한 런처 프로필은 검증 전입니다.

#### Native API
- 새 이벤트: `PlayerEvents.TICK`, `InteractionEvents.ATTACK_BLOCK`, `BlockEvents.BREAK_CANCELLED`, `EntityEvents.LEFT_WORLD`·`ALLOW_DEATH`·`AFTER_DAMAGE`·`DROPS`·`KILLED_OTHER`, `LootEvents.MODIFY`(ADR-0040, ADR-0042). 도구·방어구 재질, 연료·퇴비·가연성 설정, `creativeTab(tab, after)`, 마을 주민·떠돌이 상인 거래 추가, 결과물로 찾는 `WorldView.recipes()`, `ConfigSpec`, `ModRegistry`를 더했습니다.
- 게임 내용 제거와 데이터 조회 API를 더했습니다: `WorldgenRegistrar.removeSpawn`/`removeFeature`, `TradeRegistrar.removeVillagerTrades`/`removeWanderingTrades`, `LootTableEdits`(`addPool`, `removeItem`, `replaceItem`)와 `LootDrops.random()`, `EntityEvents.EQUIPMENT_CHANGED`, `ChatEvents.SYSTEM_MESSAGE`, `ItemStackRef` 마법 부여·설명(lore)·내구도 무한(unbreakable)·커스텀 모델 데이터, `RecipeLookup.all()`과 `ingredients()`를 지원합니다(ADR-0044, ADR-0045).
- 대상 버전은 1.20.1, 1.20.4, 1.21.1, 1.21.11, 26.1, 26.1.1, 26.1.2, 26.2, 26.3(9개 버전 전체)이며 각각 헤드리스 게임 테스트(`native_showcase:*` 96개 테스트)로 검증했습니다. 새 항목은 `@ApiStability`·JavaDoc·테스트를 함께 둡니다(`docs/verification/2.1.0/native-api.md`).

#### 설치 앱
- 설치 창에서 Minecraft 버전을 더 빨리 찾습니다. 검색 칸이 입력하는 대로 목록을 좁히고(`1.21`, `26.x`, `1.x`), 버전을 계열(26.x, 1.21.x, 1.20.x)로 묶어 보여 주며, 계열 제목을 누르면 접힙니다. 기본 버전을 강조하고, 목록에서 Enter를 누르면 설치합니다. 맞는 버전이 없으면 그렇다고 알려 줍니다. 명령줄은 `--minecraft 1.21`처럼 일부만 적으면 맞는 전체 버전을 알려 줍니다.
- 설치 창의 실제 화면 확인은 아직 사람이 하지 않았습니다(`docs/verification/2.1.0/installer.md` 4장).

#### 성능
- 26.1 이전 버전을 다시 설치할 때 조금 더 빨라졌습니다. 다시 매핑한 jar의 캐시 키가 이미 검증한 체크섬을 씁니다(측정: 1.20.1 재설치가 약 60 ms 줄었습니다).
- 시작할 때 링크 검사가 하는 일을 줄였습니다. JFR 프로파일에서 여섯 게임 JVM의 검사 아래 할당이 약 절반으로 줄었습니다. 프로파일 수치는 벤치마크 결과가 아니며, 벽시계 시작 시간 개선은 측정하지 않았으므로 주장하지 않습니다(`docs/PERFORMANCE.md` 측정 13).

#### 라이선스
- Plexus Mod Loader를 MPL-2.0에서 MIT License로 전환해 각 jar META-INF에 새 LICENSE를 담고, 구버전 라이선스와 템플릿·예제(MIT-0)는 유지합니다.

## 2.0.0 — 2026-11-05

### Summary

Promotes Minecraft 1.20.1, 1.20.4, 1.21.1, and 1.21.11 to supported versions with client-side Mojang remapping, advances the Plexus Mod Loader major release to 2.0.0 requiring the '>=2.0.0 <3.0.0' dependency range, introduces tick, attribute, and client input events to the Native API, expands Quilt mod compatibility, drops legacy 'poly' compatibility layers (ADR-0036), and adds initial loader comparison benchmark tasks.

### What's New

- Supported Minecraft Versions: Minecraft 1.20.1, 1.20.4, 1.21.1, and 1.21.11 are now supported versions (ADR-0033, ADR-0035), executed via client-side on-demand remapping to Mojang official names (ADR-0019) without redistributing remapped jars.
- Version Compatibility Boundaries: On pre-26.1 obfuscated versions (1.20.1, 1.20.4, 1.21.1, 1.21.11), Forge and NeoForge mods are left out (Forge `PLEXUS-COMPAT-206`, NeoForge `PLEXUS-COMPAT-216`; ADR-0033, ADR-0035). Plexus mods run there. Fabric's intermediary names are not translated yet, so a Fabric or Quilt mod runs only if it needs none of them: most released mods for these versions are left out with `PLEXUS-COMPAT-112` or `PLEXUS-COMPAT-126` (real mod sets: 2 of 10 Fabric mods on 1.20.1, 16 or 17 of 42 on the others). ADR-0034, which covers NeoForge on 1.20.1, 1.20.4, and 1.21.1, is still proposed.
- Native API: Added `ServerEvents.TICK_END`, `WorldEvents.TICK_START`, and `WorldEvents.TICK_END` firing at the end of each server tick and at the start and end of each level dimension tick.
- Native API: Added custom attribute definitions via `ContentRegistrar.attribute` and `AttributeDefinition`, as well as runtime attribute queries and modifications through `LivingEntityView`.
- Native API: Added `ClientEvents.KEY_INPUT`, `ClientEvents.MOUSE_BUTTON`, and `ClientEvents.MOUSE_SCROLL` observing keyboard and mouse inputs.
- Quilt Compatibility: Runs Quilt mods whose QSL entrypoints implement Fabric initializer interfaces (`PLEXUS-COMPAT-311`), treating dependencies on `quilt_base` as met.
- Quilt Compatibility: Runs Quilt mods requiring external language adapters when provided by loaded mods, rejecting missing adapters with `PLEXUS-COMPAT-312`.
- Windowing: The early loading window now opens as a background UI element on macOS.
- Benchmarks: Added `frameBenchmarkPureFabric` comparing client frame times against vanilla and pure Fabric Loader KnotClient, and added `startupBenchmarkPureNeoForge` and `tickBenchmarkPureNeoForge` (Minecraft 26.2) comparing against standalone NeoForge dedicated servers.
- Architecture Decisions: Proposed ADR-0034 (NeoForge on 1.20.1, 1.20.4, and 1.21.1; awaiting owner confirmation), accepted ADR-0035 promoting early versions with client-side remapping, and accepted ADR-0036 dropping legacy 'poly' compatibility layers.

### Improvements & Fixes

- Breaking Changes (Mod Developers): Dropped legacy 'poly' compatibility fallbacks; 'poly.mod.json' is no longer discovered or parsed (jars containing only 'poly.mod.json' fail mod discovery with `PLEXUS-DISCOVERY-002`), runtime bytecode remapping for legacy package 'dev.polymodloader.*' is removed, loader dependency ID 'poly' is removed, system/Gradle properties 'poly.*'/'poly<Name>' are ignored, and Gradle plugin ID marker 'dev.polymodloader.mod' is removed (ADR-0036).
- Breaking Changes (Mod Developers): Native mods must use 'plexus.mod.json', apply Gradle plugin 'dev.plexusmodloader.mod', and declare the 'plexus' dependency range as '>=2.0.0 <3.0.0'.
- Breaking Changes (Runtime & System): Dropped reading 'config/poly/backups.properties' and legacy backup directory names, renamed system replacement 'poly:game_brand' to 'plexus:game_brand', renamed worldgen structure piece to 'plexus:code_structure_piece', and removed installer legacy 'polymodloader-<version>' launcher profile handling.
- Game Layer: Implemented the Native API common (server) layer and the client layer in `plexus-game-v1_20_1`, `plexus-game-v1_20_4`, and `plexus-game-v1_21_1` (version adapter rules and hooks for content, commands, networking, world services, generated data, tags, attributes, entities, worldgen, input events, HUD, screens, renderers, particles, and tooltips), replacing the former boot skeletons. Rules are checked against the remapped game classes by `BuiltInRulesTest`.
- Game Layer: Added `GameTestMain` entrypoints for Minecraft 1.20.1 and 1.20.4, which have no `net.minecraft.gametest.Main`, so headless GameTest runs work there. Minecraft 1.20.1 has no configuration network phase, so declared configuration exchanges run as login queries.
- Game Layer: A mod jar written in the later data layout now works on 1.20.1, 1.20.4, and 1.21.1 (`LaterFormatPack`): older folder names such as `tags/blocks` and `loot_tables` are answered from the later files, and `models/item/<name>.json` from `items/<name>.json`. A definition that cannot become a model is `PLEXUS-RESOURCE-011`.
- Game Layer: A world with a mod's dimension no longer asks for a backup as an experimental world on versions before 26.1 (rule `plexus:mod_dimension_count`), and mod packs count as built in on 1.20.x.
- Build & Verification: Refined `serverBootSmokeTest` transformation rule count assertions per version family, expecting 52 rules on 1.20.1, 54 on 1.20.4 and 1.21.1, 53 on 1.21.11, and 54 on 26.x.
- Benchmarks: Excluded 26.2-format enchantment data pack mods from `startupBenchmarkQuilt` and `tickBenchmarkQuilt` to prevent world loading issues on 26.3.
- SDK: The `plexus-gradle-plugin` jar now bundles `META-INF/LICENSE` and `META-INF/THIRD_PARTY_NOTICES.md`, verified by `verifySdkRepository`.
- Discovery: Nested jar entries prefixed with dots are safely extracted to `nested.jar` within their hash directory instead of failing mod discovery.
- Forge: Forge files are downloaded over HTTP/1.1, because a Forge installer download stalled over HTTP/2.
- UI: Refreshed dialog and loading screen notices to clearly state "Not yet supported by Plexus Mod Loader" alongside updated Korean translations.

### 주요 변경

- Minecraft 1.20.1, 1.20.4, 1.21.1, 1.21.11을 정식 지원 버전으로 승격했습니다(ADR-0033, ADR-0035). 플레이어 PC에서 Mojang 공식 매핑을 받아 게임 jar를 온디맨드로 다시 매핑하여 실행하며, 매핑과 결과 jar는 재배포하지 않습니다.
- 26.1 이전 난독화 버전(1.20.1, 1.20.4, 1.21.1, 1.21.11)에서는 Forge 및 NeoForge 모드를 지원하지 않으며 감지 시 빠집니다(Forge는 `PLEXUS-COMPAT-206`, NeoForge는 `PLEXUS-COMPAT-216`, ADR-0033, ADR-0035). Plexus 모드는 실행됩니다. Fabric의 intermediary 이름은 아직 번역하지 않으므로 Fabric·Quilt 모드는 그 이름이 필요 없을 때만 실행되고, 이 버전들에 나온 모드 대부분은 `PLEXUS-COMPAT-112`나 `PLEXUS-COMPAT-126`으로 빠집니다(실제 모드 묶음: 1.20.1은 Fabric 모드 10개 중 2개, 나머지는 42개 중 16~17개). 1.20.1, 1.20.4, 1.21.1의 NeoForge를 다루는 ADR-0034는 아직 제안 상태입니다.
- Native API 대규모 확장:
  - 서버 및 차원별 틱 이벤트(`ServerEvents.TICK_END`, `WorldEvents.TICK_START`, `WorldEvents.TICK_END`) 추가.
  - 엔티티 속성 등록 및 변경(`ContentRegistrar.attribute`, `AttributeDefinition`, `LivingEntityView`).
  - 클라이언트 키보드 및 마우스 입력 관찰 이벤트(`ClientEvents.KEY_INPUT`, `MOUSE_BUTTON`, `MOUSE_SCROLL`).
- Quilt 호환성 개선: Fabric 초기화자 인터페이스를 구현한 QSL 진입점 실행(`PLEXUS-COMPAT-311`) 및 언어 어댑터 제공 시 진입점 지원(`PLEXUS-COMPAT-312`).
- macOS 초기 로딩 창 지원 추가.
- 순수 단일 로더(Fabric Loader, NeoForge)와의 비교 벤치마크 작업(`frameBenchmarkPureFabric`, `startupBenchmarkPureNeoForge`, `tickBenchmarkPureNeoForge`)을 추가했습니다. 아직 측정하지 않았으므로 이 버전에서는 성능 비교 수치를 주장하지 않습니다.
- SDK 및 빌드 개선: `plexus-gradle-plugin` 라이선스 파일 포함, 중첩 jar 추출 경로 처리, 로드되지 않은 모드 안내 문구 개선.
- Forge 파일을 HTTP/1.1로 받습니다. HTTP/2에서 Forge 설치 파일 다운로드가 멈춘 적이 있습니다.
- 1.20.1, 1.20.4, 1.21.1 게임 계층(`plexus-game-v1_20_1`, `plexus-game-v1_20_4`, `plexus-game-v1_21_1`)에 공통(서버) 계층과 클라이언트 계층을 구현했습니다. 콘텐츠·명령·네트워킹·월드 서비스·생성 데이터·태그·속성·엔티티·월드 생성, 입력 이벤트·HUD·화면·렌더러·파티클·툴팁 훅이 포함되며, 변환 규칙은 다시 매핑한 게임 클래스에 대해 `BuiltInRulesTest`로 확인했습니다. `clientWorldReloadTest`와 `launcherProfileTest`는 네 버전(1.20.1, 1.20.4, 1.21.1, 1.21.11)의 게임 창에서 통과했습니다. 사람이 직접 하는 `runClient` 확인은 하지 않았습니다.
- 1.20.1과 1.20.4에는 `net.minecraft.gametest.Main`이 없어 `GameTestMain` 진입점을 추가했습니다. 1.20.1에는 구성(configuration) 네트워크 단계가 없어 선언된 구성 교환을 로그인 쿼리로 실행합니다.
- 모드 개발자 안내 및 레거시 "poly" 호환 해제(Breaking Changes, ADR-0036):
  - 2.0.0 릴리스부터 Plexus 모드의 `"plexus"` 의존성 버전 범위가 `">=2.0.0 <3.0.0"`으로 변경되었습니다. 기존 `"<2.0.0"` 범위를 선언한 모드는 2.0.0에서 로드되지 않으므로 메타데이터 범위를 수정하여 다시 빌드해야 합니다.
  - 과거 리브랜딩 과정에서 임시 유지되었던 옛 이름 "poly" 호환 계층이 완전히 제거되었습니다.
  - `poly.mod.json` 메타데이터 탐색이 중단되며, 해당 파일만 있는 jar는 `PLEXUS-DISCOVERY-002`로 로드되지 않습니다(`plexus.mod.json` 필수).
  - 옛 패키지 `dev.polymodloader.*`를 참조하는 모드의 런타임 바이트코드 리매핑이 제거되었습니다(`dev.plexusmodloader.*` 패키지로 재컴파일 필요).
  - 의존성 ID `"poly"`가 제거되었습니다(`"plexus"` 필수).
  - `poly.*` 시스템 속성 및 `poly<Name>` Gradle 속성을 더 이상 읽지 않습니다.
  - 레거시 플러그인 ID `dev.polymodloader.mod` 마커가 제거되었습니다(`dev.plexusmodloader.mod` 사용).
  - 시스템 ID `poly:game_brand`가 제거되었습니다(`plexus:game_brand` 사용).
  - `config/poly/backups.properties` 및 옛 백업 폴더명을 더 이상 읽지 않습니다(디스크의 기존 파일은 삭제되지 않음).
  - CodeWorldgen 구조 조각 ID가 `poly:code_structure_piece`에서 `plexus:code_structure_piece`로 변경되었습니다.
  - 설치기의 옛 `polymodloader-<버전>` 프로필 처리 로직이 제거되었습니다.

## 1.10.0 — 2026-11-01

### Highlights

- Next to MinecraftForge 26.2 and 26.3, a client with all of Fabric API now joins a world and draws its chunks; before, joining broke on a networking error, and after that the first chunk stopped the game.
- Next to NeoForge 26.2 and 26.3, a Fabric mod's biome changes no longer stop the server at start.
- Next to NeoForge, a Fabric mod's own fluid no longer stops the server, and drowning, swimming, sinking and boats work in it; next to MinecraftForge, a boat at the bottom of such a fluid no longer rises.
- On the MinecraftForge client, `fabric-content-registries-v0` and `fabric-item-api-v1`, and the Fabric mods that need them, are no longer left out by Forge's patch.
- Next to MinecraftForge 26.2 and 26.3, a client with all of Fabric API now loads every module, and Sodium runs next to Forge again.

### 주요 변경

- MinecraftForge 26.2·26.3 옆에서 Fabric API 전체를 넣은 클라이언트가 월드에 들어가고 청크를 그립니다. 전에는 접속하는 순간 네트워크 오류가 났고, 그 뒤에는 첫 청크를 그릴 때 게임이 멈췄습니다.
- NeoForge 26.2·26.3 옆에서 Fabric 모드의 바이옴 변경이 서버를 시작할 때 멈추게 하던 문제를 고쳤습니다.
- NeoForge 옆에서 Fabric 모드가 만든 유체가 서버를 멈추게 하지 않고, 그 안에서 익사·수영·가라앉기·보트가 동작합니다. MinecraftForge 옆에서는 그런 유체 바닥의 보트가 떠오르던 문제를 고쳤습니다.
- MinecraftForge 클라이언트에서 `fabric-content-registries-v0`와 `fabric-item-api-v1`, 그리고 이 모듈이 필요한 Fabric 모드가 Forge의 패치 때문에 빠지던 문제를 고쳤습니다.
- MinecraftForge 26.2·26.3 옆에서 Fabric API 전체를 넣은 클라이언트가 모든 모듈을 로드하고, Sodium이 Forge 옆에서 다시 실행됩니다.

### Added

- New MinecraftForge host module `fabric-rendering-fluids-v1` (`6.0.4+plexus.forge.26.2`, `6.0.6+plexus.forge.26.3`, replacing the original even when it loads) in `plexus-fabric-api-forge-v26_2` and `plexus-fabric-api-forge-v26_3` (source set `src/fabricRenderingFluidsV1`). It is Forgified Fabric API's build of the module, the same code Plexus Mod Loader already ships for NeoForge, with the overlay check aimed at Forge's `BlockState.shouldDisplayFluidOverlay(BlockAndTintGetter, BlockPos, FluidState)`; `FluidRenderingRegistryImpl.isBlockTransparent(block, Forge's answer)` keeps Forge's answer unless a Fabric mod registered the block. The jar carries `LICENSE-fabric-rendering-fluids-v1`, and `THIRD_PARTY_NOTICES.md` has the new rows.
- New NeoForge host module `fabric-biome-api-v1` (`18.0.6+plexus.neoforge.26.2`, `20.1.1+plexus.neoforge.26.3`, replacing the original even when it loads) in `plexus-fabric-api-neoforge-v26_2` and `plexus-fabric-api-neoforge-v26_3` (source set `src/fabricBiomeApiV1`). It is Plexus Mod Loader's own build from Fabric API's own sources, written for NeoForge's `ChunkGenerator.refreshFeaturesPerStep()` and `ModifiableBiomeInfo`: after Fabric API changes a biome, the new class `NeoForgeBiomeInfo` gives the biome a new `ModifiableBiomeInfo` whose original holds the biome as Fabric API left it, so NeoForge's own modifiers start from it. A `BiomeAccessor` mixin sets the field. The 26.2 project's compiler now leaves out the varargs lint, because Fabric API's `BiomeSelectors` pass generic varargs on, as upstream.
- New class `ForgeForeignPayloads` in `plexus-bridge-forge`, Forge's side of `ForeignPayloads` (ADR-0026), installed by `ForgeGameHost` when Fabric or Quilt mods share the game (shared mixin). A `ForgePayload` whose id has a Forge channel (`NetworkRegistry.findTarget`) is written with Forge's own codec (`ForgeHooks.getCustomPayloadCodec`); the wire format of plugin channels is the same. Forge has no per-connection channel checks, so it needs no transform rules (NeoForge's side has some). The game layer hook `HostPayloadHooks.encode` (rule `plexus:custom_payload_encoding`) already asks `ForeignPayloads`. Unit test `ForgeForeignPayloadsTest`, with stand-ins for `ForgePayload`, `NetworkRegistry` and `ForgeHooks`.
- NeoForge's `fabric-content-registries-v0` host module (26.2, 26.3) now gives each Fabric fluid tag with a `FluidBehavior` a NeoForge `FluidType` (`FabricFluidType`, `NeoForgeFluidTypes`, mixin `FluidMixin` at the head of `Fluid.getFluidType`). `canSwim`, `canDrownIn`, `supportsBoating` and `move` delegate to the `FluidBehavior`. Water and lava tags map to NeoForge's own types.
- Next to MinecraftForge, two new `ForgeInjectionPoints` rules and a generated `@WrapOperation` bridge (`ItemWrap` kind `BLOCK_BREAK_RESET`); see Fixed.
- Build: window tasks `fabricFluidClient`, `forgeFluidClient` (`-Dplexus.forge=always`) and `neoForgeFluidClient` (26.2, 26.3), all with the whole Fabric API jar as a player has it. The test mod `fabric-custom-fluid` has a new client entrypoint `CustomFluidClient` (`-Dfabric_custom_fluid.clientProbe=true`): it switches to survival, teleports into the drowning pool and sprints; after 40 ticks it logs eyes in sludge, air below full and swimming while sprinting, and saves the screenshot `fluid.png`. `forgeFluidClient` also expects the rendering-fluids host module line and "joined the game".
- Test mod `fabric-custom-fluid`: pools in chunk 0 at min height + 220 (a drowning pig, a sprinting pig, an armor stand, a boat at the bottom and a boat on the surface), each with a water control; the fluid behaviour sets `enableDrowning`, `makeMobsFloat(false)`, `allowSwimming` and `allowBoats`. The armor stands and boats are ticked 10 times right where they are made, so the game test server cannot stop before their lines (`neoForgeFabricApiGameTest` on 26.2 once ended within 10 ticks). `forgeFabricApiGameTest`, `fabricApiGameTest` and `neoForgeFabricApiGameTest` check the fluid lines on 26.2 and 26.3 (armor stand sank 0.14, water 0.14; bottom boat rose 0.00, water 0.00; surface boat moved 0.03, water 0.03).
- `neoForgeFabricApiGameTest` (26.2, 26.3) now includes the test mod `fabric-biome-modification` and expects the NeoForge biome host module replacement line. It gives the same four lines as Fabric alone: the nether wastes generation settings have `minecraft:patch_cactus_desert: true`; the nether features per step have `minecraft:patch_cactus_desert: true` (26.2) or the nether generator is flat (26.3); plains base temperature 1.25; plains temperature sent to clients 1.25.
- Two new `InjectionPointReplacement.Placement` values (ADR-0032). `HOST_COVERS`: the host's own code already does what one injection handler does, so that handler is taken out (its injector annotations and its MixinExtras expression annotations, before Mixin starts) and the mod loads. `replaced` is `<mixin internal name>#<handler>[descriptor]`, `replacement` describes the host code, and every rule's comment says what differs. Used for four handlers per version next to MinecraftForge, see Fixed. `HOST_NEUTRAL_ARGUMENT`: a `@Redirect` of a call that the host replaced with an overload taking one more argument runs when the host passes its neutral value (`<call>#<owner>;<field>`, here `ModelData.EMPTY`), and otherwise the host's call runs as it is. New bridge class `HostNeutralArguments` (`plexus-bridge-fabric`).
- New bridge classes `HostTargetCalls` and `ReplacedReceiver` in `plexus-bridge-fabric`: when the host calls a method of the target class itself where vanilla called a method of some receiver (MinecraftForge's `Gui.drawScreen(...)` for `screen.extractRenderStateWithTooltipAndSubtitles(...)`), a `@WrapOperation` runs on the host's call. The receiver comes from the target's only public getter without parameters of that type (`Gui.screen()`), and the handler's `Operation` makes the host's call on the target. Logged as `PLEXUS-COMPAT-226`.
- `HostStaticCalls` (a host static helper that takes the vanilla receiver first) now also accepts helpers with no arguments of their own after the receiver. New `ForgeInjectionPoints` rules use it for Forge's screen key, char and mouse helpers (`ForgeHooksClient.onScreenKeyPressed`, `onScreenKeyReleased`, `onScreenCharTyped`, `onScreenMouseDrag`, `ForgeEventFactoryClient.onScreenMouseClicked`, `onScreenMouseReleased`).
- `HostPatchAdjustments.targetNotation` reads a target written as `owner.name(desc)` the way Mixin does; `HostReplacedCalls.retargeted` uses it too.
- Build: `ClientWorldReloadTask` has a new optional input `unexpectedOutput`, lines that fail the task if they appear. New window task `forgeFabricClientProbe` (26.2, 26.3; Forge, all of Fabric API and `fabric-client-probe`) expects the probe lines and the `GuiMixin` `226` line. `forgeFluidClient`, `forgeFabricClientProbe` and `forgeSodiumClient` fail on "are NOT loaded, because Plexus Mod Loader cannot run them as written" and on `PLEXUS-COMPAT-225`. `forgeSodiumClient` now exists on 26.3 too, not only 26.2.
- Test mod `fabric-client-probe`: new item `fabric_client_probe:tool` whose `allowContinuingBlockBreaking` returns true. At tick 90 the client renames the held stack and asks `MultiPlayerGameMode.sameDestroyTarget` (by reflection), then prints "breaking goes on when the held probe tool changes: true" and "breaking goes on when a held wooden pickaxe changes: false". The probe now prints 7 lines (was 5).

### Changed

- Next to MinecraftForge, `fabric-screen-api-v1`, `fabric-object-builder-api-v1`, `fabric-data-generation-api-v1` and `fabric-renderer-api-v1` are no longer left out by the Forge patch on the client. The counts of `corpusFabricForge` do not change (91 loaded, 74 not loaded on 26.2 and 26.3).
- In `corpusFabricForge` (headless, real mod set), the set has two copies of `fabric-rendering-fluids-v1`, which one host module now stands in for, so they count once: 26.2 reads "Foreign mods: 91 loaded, 74 not loaded" (91 / 75 before) and 26.3 the same. Only Architectury is left out by the Forge patch (`224`), unchanged.
- In `corpusFabricNeoForge` the counts do not change, "Foreign mods: 54 loaded, 62 not loaded" on 26.2 and 26.3, because the biome host module replaces a module that already loaded.
- Next to NeoForge, the original `fabric-menu-api-v1` and `fabric-screen-api-v1` load as Mixin bridges (`PLEXUS-COMPAT-226`) instead of Plexus Mod Loader's builds; this was already so in 1.9.0, and the client probe passes with them.

### Fixed

- Next to MinecraftForge 26.2-65.1.5 and 26.3-66.1.0 on the client with the whole Fabric API jar, joining a world broke: "Failed to encode packet 'clientbound/minecraft:custom_payload' (minecraft:register)", caused by "ClassCastException: ForgePayload cannot be cast to RegistrationPayload". Fabric API's networking registers the plugin-channel ids `minecraft:register` and `minecraft:unregister`, and its codec comes first in `CustomPacketPayload`'s codec, while Forge sends its channel list (`ChannelListManager`, channel `minecraft:register`) as a `ForgePayload`, which was then written with Fabric API's codec. `ForgeForeignPayloads` writes such a payload with Forge's codec. Seen in a window: `forgeFluidClient` joins the world on 26.2 and 26.3.
- Next to MinecraftForge on the client with the whole Fabric API jar, the game stopped when it first drew a chunk: `PLEXUS-COMPAT-225` at runtime for `fabric-rendering-fluids-v1`'s `FluidRendererMixin` (`modifyNonOverlayCheck`, a MixinExtras expression `? instanceof HalfTransparentBlock`) on `net.minecraft.client.renderer.block.FluidRenderer`, "Critical injection failure ... Scanned 0 target(s)". Forge (checked with `javap` in 26.2-65.1.5 and 26.3-66.1.0) replaced vanilla's overlay check in `FluidRenderer.tesselate` with `BlockState.shouldDisplayFluidOverlay(BlockAndTintGetter, BlockPos, FluidState)`, as NeoForge does (NeoForge's takes a `BlockAndLightGetter`). The check before the launch did not foresee it, because expression injection points are not checked. Fixed by the new host module `fabric-rendering-fluids-v1`.
- Next to NeoForge 26.2.0.93 and 26.3.0.98, a Fabric mod using `fabric-biome-api-v1` stopped the server at start: `ClassCastException` "Suppliers$NonSerializableMemoizingSupplier cannot be cast to net.neoforged.neoforge.common.util.Lazy" in `ChunkGenerator.refreshFeaturesPerStep`, called from `ServerLifecycleHooks.runModifiers`. The original module writes `ChunkGenerator.featuresPerStep` as a Guava memoizing `Supplier`, but NeoForge keeps a `Lazy` there and casts to it when its biome modifiers run. NeoForge's biome getters also read generation settings and the modified climate and effects (26.3 also attributes, 26.2 also spawn settings) from a `ModifiableBiomeInfo` whose original NeoForge took before Fabric API's changes. Fixed by the new host module `fabric-biome-api-v1`.
- Next to NeoForge, a Fabric mod's fluid stopped the server once it flowed ("Mod fluids must override getFluidType."), and after that drowning, swimming, sinking and boats did nothing. This is the NeoForge case that 1.9.0 listed as not fixed; the `FluidType` mapping in NeoForge's `fabric-content-registries-v0` host module fixes it, and `neoForgeFabricApiGameTest` covers it on 26.2 and 26.3.
- Next to MinecraftForge, a boat at the bottom of a Fabric fluid rose (0.72 blocks in 10 ticks; 0.00 in water), because the bridge for Forge's boat checks named the `isUnderwater` descriptor wrongly. `HostPatchAdjustments` `FluidWrap` `BOAT_SUPPORT` now covers `checkInWater()Z` and `isUnderwater()Lnet/minecraft/world/entity/vehicle/boat/AbstractBoat$Status;`.
- On the MinecraftForge client, the Forge build of `fabric-content-registries-v0` was left out (`224`) by its `LocalPlayerMixin`: Forge calls `isInWaterOrSwimmable()` where vanilla calls `isInWater()` in `LocalPlayer.shouldStopSwimSprinting`. New `ForgeInjectionPoints` rule.
- On the MinecraftForge 26.3 client, `fabric-item-api-v1` was left out (`224`) by its `MultiPlayerGameModeMixin`, so `fabric-content-registries-v0`, which depends on it, was too: Forge replaced `ItemStack.isSameItemSameComponents(mainHand, destroyingItem)` in `MultiPlayerGameMode.sameDestroyTarget` with `!destroyingItem.shouldCauseBlockBreakReset(mainHand)`. A new `ForgeInjectionPoints` rule and a generated `@WrapOperation` bridge (`ItemWrap` kind `BLOCK_BREAK_RESET`) reset breaking only when Forge's answer resets it and the Fabric handler (`allowContinuingBlockBreaking`) does not let it go on. Checked in game on 2026-11-01: breaking goes on when the held Fabric tool changes and stops when a wooden pickaxe changes, on Fabric alone, next to NeoForge and next to Forge (26.2 and 26.3, probe lines of `fabric-client-probe`).
- On the MinecraftForge client with the whole Fabric API jar (26.2-65.1.5, 26.3-66.1.0), four modules were left out (`PLEXUS-COMPAT-224`), and because Sodium nests `fabric-renderer-api-v1`, Sodium was left out too (`PLEXUS-COMPAT-111`), so `forgeSodiumClient` failed. All four load now, and so does Sodium. The fixes are Mixin bridges and rules; there are no new host modules.
  - `fabric-screen-api-v1`, input (6 injections): Forge's `KeyboardHandler` and `MouseHandler` call static helpers that take the screen first instead of `Screen.keyPressed`, `keyReleased`, `charTyped`, `mouseClicked`, `mouseReleased` and `mouseDragged`. New `ForgeInjectionPoints` rules move Fabric's `@WrapOperation` onto those helpers (`HostStaticCalls`, which now accepts helpers with no arguments of their own).
  - `fabric-screen-api-v1`, drawing (`GuiMixin`): Forge calls `Gui.drawScreen(...)` where vanilla calls `screen.extractRenderStateWithTooltipAndSubtitles(...)`. The new `HostTargetCalls` bridge hands Fabric's handler the receiver from `Gui.screen()`.
  - `fabric-object-builder-api-v1`: `HangingSignEditScreenMixin#init` is covered (`HOST_COVERS`). Forge's own texture-path handling in the hanging sign edit screen gives the same result as the Fabric handler.
  - `fabric-data-generation-api-v1`: `ModelProviderItemInfoCollectorMixin#filterItemsForProcessingMod` is covered (`HOST_COVERS`). Forge removed the code that makes block item models automatically, so there is nothing to filter.
  - `fabric-renderer-api-v1`, particles: `BlockMarkerMixin#getParticleMaterialProxy` and, on 26.2, `ScreenEffectRendererMixin#onReturnGetInWallBlockState`, on 26.3 `LevelExtractorMixin#captureViewBlockingPosition` are covered (`HOST_COVERS`). They capture the block position so a renderer-API model can pick a position-aware particle sprite; Forge does the same through per-position `ModelData`.
  - `fabric-renderer-api-v1`, chunks: `SectionCompilerMixin` redirects `ModelBlockRenderer.tesselateBlock(...J)V`, and Forge calls an overload with one more `ModelData` argument. `HOST_NEUTRAL_ARGUMENT` turns the `@Redirect` into a `@WrapOperation`: when Forge passes `ModelData.EMPTY` the Fabric renderer draws the block, and when the block has model data Forge's own call runs unchanged, so Forge mods' blocks (connected textures and the like) keep their data.
- The `SectionCompilerMixin` wrote its target as `owner.name(desc)`. The check before the launch did not normalize that form, so it missed the mismatch and the game stopped with `PLEXUS-COMPAT-225` at the first chunk. `HostPatchAdjustments.targetNotation` now normalizes it. It keeps a target only when it already is `L<owner>;...` (a semicolon before the member), so a dot-form owner that happens to start with "L" is converted too. Unit test `slashedOwnerNotationIsReadAsMixinsUsualOne`.
- A covered handler kept its MixinExtras `@Expression` annotation, and Forge 26.2 stopped with a `NullPointerException` in MixinExtras' `ExpressionInjectorWrapperTransformer`. Covered handlers now lose their expression annotations too.
- Losses of `HOST_COVERS` next to MinecraftForge: a Fabric renderer model that picks its particle sprite or its in-wall overlay sprite by position shows its default sprite in those places, and Fabric data generation makes no automatic block item models (Forge itself makes none). Forgified Fabric API leaves the in-wall capture out next to NeoForge as well.
- Unit tests in `HostFluidAndItemWrapsTest`: `staticHelperWithoutArgumentsOfItsOwnCarriesTheWrap`, `targetCallBridgeHandsTheHandlerTheReceiverFromTheTarget`, `replacedReceiverCallsTheHostWithTheTarget`, `neutralArgumentBridgeRunsTheRedirectOnlyForTheNeutralValue`, `injectionTheHostCoversIsTakenOutAndTheModRuns`, `slashedOwnerNotationIsReadAsMixinsUsualOne`; in `ForgeInjectionPointsTest`: `clientScreenAndRendererPointsFollowForgesCalls`.
- Verified on 2026-11-01 (the Forge client modules and Sodium): root `check`, `-p build-logic check` and the bridge unit tests; headless `corpusFabricNeoForgeClientMixins`, `corpusFabricForge`, `corpusFabricNeoForge`, `forgeFabricApiGameTest`, `neoForgeFabricApiGameTest` and `fabricApiGameTest` on 26.2 and 26.3, and `compatibilityMatrix` on 26.2 and 26.3. `corpusFabricForge` counts are unchanged (91 loaded, 74 not loaded; only Architectury is left out by `224`). Windows, one at a time: `forgeFluidClient` on 26.2 and 26.3 with the whole Fabric API jar (no module left out, no `225`, the screenshot shows blocks and hand drawn normally); `forgeSodiumClient` on 26.2 (Sodium loads and runs 200 ticks; it failed before) and on 26.3 (Sodium 0.9.3-beta.1 and Physics Mod 3.2.5 next to Forge 26.3-66.1.0 load, 200 client ticks, save and quit); `forgeFabricClientProbe`, `fabricClientProbe` and `neoForgeFabricClientProbe` on 26.2 and 26.3, with the same 7 probe lines everywhere.
- Not checked in game: the `HOST_COVERS` losses (position-aware particle sprites), and Forge mods' blocks with `ModelData` drawn by Forge next to the Fabric renderer (only the code path and a unit test).
- Verified earlier on 2026-11-01: root `check`; headless `fabricApiGameTest`, `forgeFabricApiGameTest` and `neoForgeFabricApiGameTest` on 26.2 and 26.3; `corpusFabricForge` and `corpusFabricNeoForge` on 26.2 and 26.3; windows, one at a time: `forgeFluidClient` and `neoForgeFluidClient` on 26.2 and 26.3 with the whole Fabric API jar, and `neoForgeFabricClientProbe` on 26.2 and 26.3 with the NeoForge biome host module. With the minimal module set earlier the same day, `fabricFluidClient`, `forgeFluidClient`, `neoForgeFluidClient` and `neoForgeFabricClientProbe` (26.2, 26.3) passed too.
- Still open: without `fabric-registry-sync-v0`, a Fabric mod's block registration fails on the 26.3 client ("This registry can't create intrusive holders"); registry sync is what reopens the built-in registries in Fabric API, so this is not treated as a Plexus Mod Loader bug.

## 1.9.0 — 2026-11-01

### Highlights

- Next to MinecraftForge 26.2 and 26.3, Fabric API's biome and content registries modules run as Plexus Mod Loader's own builds on Forge's hooks, so Balm and Puzzles Lib load there too; only Architectury is still left out by the Forge patch.
- On a NeoForge client, Continuity loads; only FancyMenu's Fabric build is still left out.
- NeoForge's title-screen line no longer keeps its translated "(N mods)" count in languages other than English.
- The mod counts on the loading screens and the title screen now tell the mods you installed from the ones bundled inside them, so Sodium and Iris next to NeoForge show `Fabric 2 (+13 included)`.
- Mods that are not loaded are shown: an amber line just above the progress bar on the loading screens, and a notice over the title screen that stays until you press OK.
- Sodium no longer stops the client next to NeoForge 26.2 and 26.3 while it builds chunk meshes.

### 주요 변경

- MinecraftForge 26.2·26.3 옆에서 Fabric API의 바이옴·콘텐츠 레지스트리 모듈을 Plexus 모드 로더가 Forge의 훅 위에 직접 구현한 모듈이 맡습니다. 이 모듈이 필요한 Balm과 Puzzles Lib도 로드되고, Forge 쪽에서 빠지는 Fabric 모드는 Architectury뿐입니다.
- NeoForge 클라이언트에서 Continuity가 로드됩니다. FancyMenu의 Fabric 빌드만 아직 빠집니다.
- NeoForge 타이틀 화면의 브랜딩 줄이 영어 외의 언어에서 번역된 모드 수 "(N mods)"를 그대로 남기던 문제를 고쳤습니다.
- 로딩 화면과 타이틀 화면의 모드 수가 직접 넣은 모드와 그 안에 들어 있는 모드를 나누어 보여 줍니다. NeoForge 옆의 Sodium과 Iris는 `Fabric 2 (+13 included)`로 보입니다.
- 로드되지 않은 모드를 보여 줍니다. 로딩 화면에서는 진행 막대 바로 위의 호박색 줄로, 타이틀 화면에서는 OK를 누를 때까지 남는 안내창으로 알립니다.
- NeoForge 26.2·26.3 옆에서 Sodium이 청크 메시를 만들다 클라이언트를 멈추게 하던 문제를 고쳤습니다.

### Added

- When mods are not loaded, a notice over the title screen the first time it shows after loading: "Some mods were not loaded" (Korean `일부 모드가 로드되지 않았습니다`), a paragraph naming by ID the mods Plexus Mod Loader can't run yet (`PLEXUS-COMPAT-224`), one naming the mods in the mods folder left out for another reason, and "The reason for each mod is in logs/latest.log.". It stays until the player presses OK (or Esc), then the title screen returns, once per launch. All four game layers (26.1, 26.2, 26.3 and the experimental 1.21.11). New class `NotLoadedModsNotice` (`plexus-version-adapter-api`, `INTERNAL`) builds the texts; new translation keys `plexus.notice.not_loaded.title`, `.host_incompatible`, `.left_out` and `.details` (`en_us`, `ko_kr`); `LoadedModCounts` now also carries the IDs of the `224` mods (`hostIncompatibleModIds`, `withHostIncompatibleMods(List)`). The log gets `Notice of mods not loaded shown over the title screen: ...` and `Notice of mods not loaded closed by the player`. Seen in a window next to NeoForge 26.2 and 26.3 (title screenshot with the notice).
- A mod in the mods folder that is not loaded is now shown, not only logged. This covers a missing or wrong dependency, a block, an unreadable or unknown file, and the host's own requirement check (`PLEXUS-COMPAT-209`, `PLEXUS-COMPAT-217`, as with a NeoForge mod whose required mod is missing). The early window and the game's loading screen draw an amber line just above the progress bar (between the logo and the bar; a second warning line under the bar overlapped the status text and the name on the bottom row) such as `1 not loaded: sophisticatedbackpacks - see logs/latest.log` (as many names as fit, then "and N more"), the title screen adds `Not loaded: N (see logs/latest.log)` (Korean `로드되지 않은 모드: N개 (logs/latest.log 참고)`, translation key `plexus.title.mod_count.left_out`), and the log gets one line, `[Plexus Mod Loader] N mod(s) in the mods folder are NOT loaded: <ids>. Each one's reason is listed above`. Not counted: mods left out as `PLEXUS-COMPAT-224` (they have their own line), mods meant only for the other side (`108`), a mod whose other copy runs (`122`), a mod the host's own build stands in for (`139`), a mod whose ID is loaded anyway (such as a multi-loader jar whose NeoForge side FML refused but that runs by its Fabric metadata), and nested jars. New `GameHost.leftOutMods()` (default empty); the Forge and NeoForge hosts return the IDs their requirement check left out. New class `LoadingScreenModLines` shared by the early window and the three game layers' loading screens; the early window's pixel font gained `, _ + ( )`. Checked headless: `neoForgeGameTest` (26.2) expects the new log line for `neoforge_unmet` and `neoForgeFabricGameTest` (26.2) expects it absent, both passed on 2026-11-01. Seen in a game window next to NeoForge 26.2 and 26.3 (window task `neoForgeModCountClient`: early-window snapshot, loading screen and title screen lines) and next to MinecraftForge 26.2 (`forgeClient`).
- Next to MinecraftForge 26.2-65.1.5 and 26.3-66.1.0, Fabric API's `fabric-biome-api-v1` (`18.0.6+plexus.forge.26.2`, `20.1.1+plexus.forge.26.3`, replacing the original even when it loads) and `fabric-content-registries-v0` (`11.3.2+plexus.forge.26.2`, `15.0.6+plexus.forge.26.3`) run as Plexus Mod Loader's own builds on Forge's hooks (ADR-0031), from Fabric API's own sources. The biome build calls Forge's `refreshFeaturesPerStep()` in place of writing `featuresPerStep` (a `ClearableLazy` under Forge) and rebuilds Forge's `ModifiableBiomeInfo` from the biome after Fabric API's changes, so the climate a Fabric mod sets survives Forge's codecs and biome update. The content registries build drowns entities in a Fabric mod's own fluid through Forge's `LivingBreatheEvent`, gives Fabric fluids a water, lava or empty fluid type instead of Forge's "Mod fluids must override getFluidType." error, and, on 26.2, runs `TillableBlockRegistry` through Forge's `BlockToolModificationEvent`. New modules `plexus-fabric-api-forge-v26_2` and `plexus-fabric-api-forge-v26_3`. Real-mod set next to MinecraftForge (`corpusFabricForge`): 91 foreign mods load and 75 are left out on 26.2 and 26.3 (86 / 80 before); `corpusQuiltForge` 122 / 123 on 26.2 (120 / 129 before) and 100 / 79 on 26.3 (98 / 83 before). Not checked: a Forge game window with these builds, the content registries' client mixins next to Forge, and Fabric fluids' swimming and boats in game.
- Next to NeoForge on the client, a Mixin bridge follows `SpriteSourceList.list(ResourceManager)`'s body to `list(ResourceManager, Set)` (`PLEXUS-COMPAT-226`), which lets Continuity load. Real-mod set, headless client check `corpusFabricNeoForgeClientMixins`: 61 foreign mods load, 45 are left out on 26.3 (60 / 46 before) and 61 / 44 on 26.2 (60 / 45 before), 0 failed target classes.
- Next to NeoForge on 26.3, a bridge runs a Fabric `@WrapOperation` of an instance call that NeoForge replaced with a static call (receiver first, then NeoForge's own arguments, then the vanilla ones), as with `Gui.extractRenderState` and `ClientHooks.extractScreen`, which FancyMenu's Fabric build wraps. FancyMenu's `MixinFabricTitleScreen` is still left out: vanilla draws one version line there, NeoForge draws its branding lines.
- Build: `installForgeClient` installs MinecraftForge's client with Forge's own installer for the host modules to compile against. `forgeFabricApiGameTest` now exists on 26.3 too. New test mods `fabric-biome-modification` (a Fabric biome modification: cactus patches in the nether wastes, a warmer plains climate, read from the generation settings, the generator's features per step and what the biome codec sends to clients) and `fabric-custom-fluid` (a Fabric mod's own fluid in which a pig loses air) join `fabricApiGameTest` and `forgeFabricApiGameTest` on 26.2 and 26.3.
- Build: `neoForgeModCountClient` (26.2, 26.3) opens a NeoForge client window with Fabric mods such as Sodium and Iris, and checks the early window, the loading screen and title screen lines, the not-loaded notice (which it closes as a player would, saving `screenshots/title.png`), and that the world is entered and plays 200 ticks.

### Changed

- The mod counts on the loading screens and the title screen now separate installed mods (jars in the mods folder) from bundled ones (jars nested inside them, such as the Fabric API modules and libraries inside Sodium or Iris). The loading screens read `Mods: Fabric 2 (+13 included)  ·  NeoForge 2` and the title screen `Fabric mods: 2 (+13 included)` (Korean `Fabric 모드: 2개 (+13개 포함)`, new key `plexus.title.mod_count.bundled`). Before, one count included the nested jars, so two installed Fabric mods showed as "Fabric 15". The log line `Loaded mods per loader: ...` is unchanged and still counts nested jars. Plexus Mod Loader's host-module builds of nested Fabric API modules (ADR-0031) count as bundled too, so Sodium and Iris next to NeoForge read `Fabric 2 (+13 included)` (a window run first showed `Fabric 5 (+10 included)`).
- The amber not-loaded lines on the early window and the game's loading screen now sit just above the progress bar, between the logo and the bar. The counts line stays under the bar.

### Fixed

- Next to NeoForge 26.2.0.93 and 26.3.0.98 on the client: Sodium's Fabric build stopped the client while building chunk meshes (`NullPointerException` in Sodium's `EncodingFormat.normalFace`, "Encountered exception while building chunk meshes"). NeoForge makes the vanilla `BakedQuad` constructor call a constructor it added with two more parameters (`BakedNormals`, `BakedColors`), and its model baking calls the longer one directly, so Sodium's `@Inject` at the end of the vanilla constructor (`BakedQuadMixin`, which computes each quad's facing) missed those quads. An `@Inject` at `RETURN` or `TAIL` of a constructor that the host turned into a call of a longer constructor taking its parameters first, in order, now moves to the longer constructor, with a bridge that passes the handler the parameters it was written for (`HostPatchAdjustments.delegatedConstructor`, `PLEXUS-COMPAT-226`). Found 2026-11-01 in a window run; after the fix Sodium with Iris next to NeoForge 26.3 and Sodium next to NeoForge 26.2 entered the world and played 200 ticks (window task `neoForgeModCountClient`, 26.2 and 26.3). Unit tests in `HostPatchAdjustmentsTest`: a constructor's end moves, its head stays.
- Next to MinecraftForge: Forge's fluid lookup throws "Mod fluids must override getFluidType." for a fluid it does not know, which a Fabric mod's own fluid is, and Forge's entity fluid tracking asks it for every fluid an entity touches. Judged from Forge's bytecode, a Fabric mod's fluid would have stopped the server; Fabric fluids now get a fluid type from the content registries build, and `fabric-custom-fluid` covers it. NeoForge has the same lookup and still throws for such a fluid (not fixed).
- On a NeoForge title screen in a language other than English, NeoForge's translated branding line (`fml.menu.branding`) kept its "(N mods)" count next to Plexus Mod Loader's own mod counts. The line now keeps the name only (`NeoForge <version>`). Checked by a unit test, not in a game window.

## 1.8.0 — 2026-11-01

### Highlights

- Next to NeoForge 26.2 and 26.3, Fabric mods now get Fabric API's client side too: rendering, the HUD, block and item models, screens, sounds and fluid rendering run on Plexus Mod Loader's own builds of those modules, so far fewer Fabric mods are left out on a NeoForge client.
- Next to MinecraftForge, Lithium and Fabric API's data generation module load again, and the mods that need them.
- Fabric API's data generation (`-Dfabric-api.datagen`) works on Plexus Mod Loader: tags, loot tables, translations and recipes are written as under Fabric Loader.

### 주요 변경

- NeoForge 26.2·26.3 옆에서 Fabric 모드가 Fabric API의 클라이언트 기능도 씁니다. 렌더링, HUD, 블록·아이템 모델, 화면, 소리, 유체 렌더링을 Plexus 모드 로더가 직접 구현한 모듈이 맡아, NeoForge 클라이언트에서 빠지는 Fabric 모드가 크게 줄었습니다.
- MinecraftForge 옆에서 Lithium과 Fabric API의 데이터 생성 모듈, 그리고 그것이 필요한 모드가 다시 로드됩니다.
- Fabric API의 데이터 생성(`-Dfabric-api.datagen`)이 Plexus 모드 로더에서 Fabric Loader처럼 태그, 전리품 테이블, 번역, 레시피를 씁니다.

### Added

- Next to NeoForge 26.2.0.93 and 26.3.0.98 on the client, Fabric API's `fabric-rendering-v1`, `fabric-renderer-api-v1`, `fabric-renderer-indigo` and `fabric-model-loading-api-v1` run as Plexus Mod Loader's own builds on NeoForge's hooks (ADR-0031), from Forgified Fabric API's code (with Fabric API 26.3's changes merged in for 26.3). HUD elements go through NeoForge's GUI layers, picture-in-picture renderers and model plugins through its events, and Indigo keeps NeoForge's face culling, light emission, dynamic tints and vertex colours. Indigo is replaced even though the original would load, on code evidence; nothing was checked by eye in a game window.
- Next to NeoForge 26.2.0.93 and 26.3.0.98 on the client, Fabric API's `fabric-screen-api-v1`, `fabric-sound-api-v1` and `fabric-rendering-fluids-v1` run as Plexus Mod Loader's own builds: screen events come from NeoForge's `ScreenEvent`, custom audio streams from NeoForge's `SoundInstance.getStream`, and the fluid overlay check from NeoForge's `BlockState.shouldDisplayFluidOverlay`. A new client test (`neoForgeFabricClientProbe`) checks a tooltip line, screen events, an extended menu screen with its opening data, the water render handler and a streamed sound against the same run without NeoForge.
- No Fabric API module is left out on a NeoForge client any more. Of the real-mod set, 60 foreign mods load on the NeoForge client on 26.2 and 26.3 (50 in 1.7.1; headless client check `corpusFabricNeoForgeClientMixins`); only Continuity (both) and FancyMenu's Fabric build (26.3) stay out.
- Build: `fabricDatagenRun` runs real Fabric API data generation at a dedicated server start and reads the written files back (26.2, 26.3); `fabricClientProbe` and `neoForgeFabricClientProbe` open a window and check Fabric API's client hooks.

### Fixed

- Next to NeoForge on the client: `fabric-data-attachment-api-v1` loads. NeoForge's `ClientPacketListener.handleRespawn` calls its `startWaitingForNewLevel` overload with two more parameters, which bounded one of the module's injections; a slice boundary call that the host's patch gave more trailing parameters now moves to the patched call (`PLEXUS-COMPAT-226`).
- Next to MinecraftForge 26.3: `fabric-data-generation-api-v1` loads. Fabric's tag removals use Forge's own removal list of `TagBuilder`, and the loot sub-providers' vanilla-namespace filters run where Forge iterates its known blocks and entity types.
- Next to MinecraftForge 26.2 and 26.3: Lithium loads. Its mixin of vanilla's anonymous `CompoundTag$1` follows the class to `CompoundTag$2` (Forge adds its own anonymous class first), and its block change hook runs in Forge's `Level.markAndNotifyBlock`, where Forge moved the code. `corpusFabricForge`: 86 foreign mods load, 80 are left out on 26.2 and 26.3 (85 / 81 and 84 / 82 before).
- Next to MinecraftForge: Balm's crop moisture mixin reads Forge's `BlockState.isFertile` answer. Balm itself still needs `fabric-biome-api-v1`, which Forge's patch keeps out.
## 1.7.1 — 2026-11-01

### Highlights

- With MinecraftForge, the game no longer stops on its first start with mods that read their settings while the loading screen is drawn, such as Shoulder Surfing Reloaded.

### 주요 변경

- MinecraftForge에서 Shoulder Surfing Reloaded처럼 로딩 화면을 그리는 동안 설정을 읽는 모드가 있으면 처음 시작할 때 게임이 멈추던 문제를 고쳤습니다.

### Fixed

- With MinecraftForge on the client: the game no longer stops on a new installation with Shoulder Surfing Reloaded (`IllegalStateException: Cannot get config value before config is loaded`). Forge loads its mods' client and common configs on a worker thread once the first resource reload starts, while the game goes on to draw its first loading frame, and that mod reads a client config value in every frame. The first frame now waits until Forge has loaded the configs (`CONFIG_LOAD`, at most 20 seconds, or until Forge's loading fails); Plexus Mod Loader's early window stays open meanwhile. It waited 160 to 620 ms in the runs that checked it.

## 1.7.0 — 2026-11-01

### Highlights

- New Plexus Mod Loader logo on the website, the installer, the Minecraft Launcher profile and the loading screens, where its chevrons turn around the core.
- Next to NeoForge 26.2 and 26.3, no Fabric API module is left out on the server any more: Plexus Mod Loader now carries its own builds of the content registries, data generation and menu modules, and on 26.3 of the resource conditions and entity events modules too.
- Next to MinecraftForge, Fabric mobs and players no longer stop the server, Fabric extended menus open, and Fabric tag removals are kept.

### 주요 변경

- 새 Plexus 모드 로더 로고를 웹사이트, 설치 프로그램, Minecraft 런처 프로필, 로딩 화면에 씁니다. 로딩 화면에서는 셰브런이 코어 둘레를 돕니다.
- NeoForge 26.2·26.3 옆의 서버에서 빠지는 Fabric API 모듈이 더 없습니다. Plexus 모드 로더가 content registries, data generation, menu 모듈을, 26.3에서는 resource conditions와 entity events 모듈도 직접 구현해 제공합니다.
- MinecraftForge 옆에서 Fabric 몹·플레이어 때문에 서버가 멈추던 문제, Fabric 확장 메뉴가 열리지 않던 문제, Fabric 태그 제거가 사라지던 문제를 고쳤습니다.

### Added

- Next to NeoForge 26.2.0.93 and 26.3.0.98, Fabric API's `fabric-content-registries-v0` runs as Plexus Mod Loader's own build on NeoForge's hooks (ADR-0031), from Forgified Fabric API's code: compostables, fuel values, axe stripping and hoe tilling (26.2), oxidation stages and waxable blocks (both) now reach the game there. NeoForge 26.3 reads oxidation stages and waxed blocks from its data maps only, so the 26.3 build hands Fabric mods' registrations to those lookups. Like Forgified Fabric API, swimming, drowning, fluid jumping and boats in Fabric-registered fluids follow NeoForge's fluid types.
- Next to NeoForge 26.2.0.93, Fabric API's `fabric-data-generation-api-v1` runs as Plexus Mod Loader's own build on NeoForge's hooks (ADR-0031), from Forgified Fabric API's code: Fabric mods that need it (such as Fusion) load there, and Fabric tag providers write replacement, forced tags and removals. Removing several entries or a tag no longer fails with "Implemented via mixin" as it does in Forgified Fabric API.
- Next to NeoForge 26.3.0.98, Fabric API's `fabric-resource-conditions-api-v1` and `fabric-data-generation-api-v1` run as Plexus Mod Loader's own builds on NeoForge's hooks (ADR-0031). Fabric conditions on JSON data that mods read through `SimpleJsonResourceReloadListener` and on recipes now apply there, and Fabric mods that need either module load. Before, both modules were left out next to NeoForge 26.3 (`PLEXUS-COMPAT-224`).
- Next to NeoForge 26.2.0.93 and 26.3.0.98, Fabric API's `fabric-menu-api-v1` runs as Plexus Mod Loader's own build on NeoForge's hooks (ADR-0031), from Forgified Fabric API's code: extended menus open through NeoForge's menu data, and Fabric mods that need the module are no longer left out for it. The client then needs NeoForge too, since the opening data travels in NeoForge's open-screen payload instead of Fabric API's.
- Next to NeoForge 26.3.0.98, Fabric API's `fabric-entity-events-v1` runs as Plexus Mod Loader's own build on NeoForge's hooks (ADR-0031): Fabric API 26.3's build with its sleep direction and nearby-monster checks moved into the lambda where NeoForge 26.3 runs `startSleepInBed`'s checks. No Fabric API module is left out next to NeoForge 26.2 or 26.3 on the server any more.

### Changed

- New Plexus Mod Loader logo: three chevrons around a cut hexagonal core. The logo without a background (`logo.svg`) is on the website, in the README and in the loading screens, where its chevrons slowly turn around the still core (once in 7.2 seconds), on a ring clear of it, in place of the spinning gold cube (the game's loading screen, Plexus Mod Loader's early window, and Forge's and NeoForge's early screens); the logo on a dark tile (`site/static/img/favicon.svg`) is the browser icon, the website's other icons and the Minecraft Launcher profile icon; the window icons (Plexus Mod Loader's early window, NeoForge's early screen, the installer) are the logo without a background. Every icon draws the logo as large as fits, with a small margin, so it is not smaller than other apps' icons, and the windows carry the icon at every size Windows asks for (16 to 256 pixels). The website's link card shows the new logo and name. `tools/logo/LogoArt.java` draws every raster from the same shapes; it replaces `tools/loading-screen/generate_plexus_assets.py`.

### Fixed

- With MinecraftForge: Fabric mobs and players no longer stop the server when they tick (`AbstractMethodError` on `IForgeLivingEntity.self()`). Fabric API's entity events add a private `self()` to `LivingEntity` with the signature of Forge's default method, which hid that default from Forge's own calls; the private method now takes a name of its own (`PLEXUS-COMPAT-212`).
- With MinecraftForge: Fabric mods' extended menus open; before, opening one stopped the server with "Codec for ... is not registered!". Forge's registries skip the `MappedRegistry.register` that Fabric API's `RegistryEntryAddedCallback` listens on, so Plexus Mod Loader now fires that event for every entry Fabric mods add during their initialization.
- With MinecraftForge and NeoForge: Fabric tag removals (`fabric:remove` in data packs, and removals Fabric data generators write) are applied and written again. Forge and NeoForge add `TagFile.remove()` for their own list; it now returns both lists.
- Next to NeoForge 26.3.0.98 on the client, Fabric API's `fabric-lifecycle-events-v1` loads again (and `fabric-content-registries-v0` with it): its tags-loaded event runs where NeoForge 26.3 rebuilds the creative search trees.
- Next to NeoForge, when several mods nest copies of a Fabric API module that Plexus Mod Loader runs as its own build (ADR-0031), every copy was replaced on its own and all of them were then left out as duplicates (`PLEXUS-COMPAT-117`), together with the mods that need them. One build now stands for every copy: in the Quilt mod set next to NeoForge 26.2, 120 foreign mods load instead of 109.

## 1.6.0 — 2026-10-31

### Highlights

- Minecraft 26.3 is now the default version. 26.2 and the other versions stay supported.
- More Fabric mods run next to NeoForge: Plexus Mod Loader now carries its own builds of Fabric API's registry sync and object builder modules for NeoForge 26.2, and of the block, item, registry sync and object builder modules for NeoForge 26.3. Fabric mods that add dynamic registries, mob attributes or new block entity blocks get the same results as with Fabric Loader.
- Fabric mods that add mobs no longer fail to start next to NeoForge on a dedicated server.

### 주요 변경

- 기본 Minecraft 버전이 26.3이 되었습니다. 26.2와 다른 버전도 계속 지원합니다.
- NeoForge 옆에서 실행되는 Fabric 모드가 늘었습니다. Plexus 모드 로더가 NeoForge 26.2용 Fabric API registry sync·object builder 모듈과, NeoForge 26.3용 block·item·registry sync·object builder 모듈을 직접 구현해 함께 배포합니다. 동적 레지스트리, 몹 속성, 블록 엔티티 블록을 더하는 Fabric 모드가 Fabric Loader에서와 같은 결과를 냅니다.
- 몹을 더하는 Fabric 모드가 NeoForge 전용 서버에서 시작하지 못하던 문제를 고쳤습니다.

### Changed

- The default Minecraft version is now 26.3 (`gradle/minecraft-versions.properties`): mod projects that do not set `plexusMinecraft`, `runClient`/`runServer` and the verification tasks run on 26.3. 26.2 stays supported; pick it with `plexusMinecraft=26.2` (or `-PplexusMinecraft=26.2`).

### Added

- Next to NeoForge 26.3.0.98, Fabric API 0.165.0+26.3's `fabric-block-api-v1`, `fabric-item-api-v1`, `fabric-registry-sync-v0` and `fabric-object-builder-api-v1` run as Plexus Mod Loader's own builds on NeoForge 26.3's hooks (ADR-0031), including 26.3's reloadable dynamic registries, tooltip order with component getters and block transformers.
- Next to NeoForge 26.2.0.93, Fabric API's `fabric-registry-sync-v0` and `fabric-object-builder-api-v1` run as Plexus Mod Loader's own builds on NeoForge's hooks (ADR-0031): Fabric mods can register dynamic registries, default entity attributes, block entity valid blocks and entity data serializers there, with the same results as under Fabric Loader.

### Fixed

- Next to NeoForge on a dedicated or game test server, Fabric mods initialise after NeoForge's registration, as on a client: a Fabric mod that builds mob attributes in `onInitialize` (`Mob.createMobAttributes()`) no longer fails on NeoForge's unbound attributes, and a registry created with Fabric's registry builder after NeoForge's registry event is no longer refused.
- Next to NeoForge, Fabric API's default attribute modifications (`FabricDefaultAttributeRegistry.MODIFY`) were silently lost: the original object builder module loads there but applies them too early, into a map NeoForge's attributes hide. A host module may now replace an original module that loads but behaves differently next to the host (ADR-0031, `always`).
- Next to MinecraftForge, a Fabric mod that registers a dynamic registry (Fabric API's `DynamicRegistries`) no longer stops the server with `Missing registry: forge:biome_modifier`: Forge's own data pack registries stay in the list Fabric API hands the world loader.
- Next to NeoForge, a Fabric mixin `@Inject` that takes the target method's parameters is no longer moved to a method with other parameters (Fabric API's `fabric-menu-api-v1` on `ServerPlayer.openMenu`); the mod is left out with `PLEXUS-COMPAT-224` instead of crashing the game.

## 1.5.0 — 2026-10-31

### Highlights

- Every remaining Poly name is now Plexus: the installer is `PlexusModLoader-<version>.jar`, the launcher profile key is `plexusmodloader-<Minecraft version>`, the server jar is `plexusmodloader-server.jar`, logs read `[Plexus Mod Loader]`, and the title screen counts "Plexus mods".
- Reinstalling over 1.4.x moves your existing launcher profile (memory and other settings kept) to the new name instead of adding a second one.
- Mods and worlds from 1.4.x keep working: old metadata, package names, the `PolySystem` type, the `poly` dependency ID, `-Dpoly.*` settings and saved code structures are still understood.
- Mod developers: the SDK, plugin and template use Plexus names throughout (`plexusResources`, `-PplexusMinecraft`, `newPlexusMod`); the former names still work in existing projects.

### 주요 변경

- 남아 있던 Poly 이름을 모두 Plexus로 바꿨습니다. 설치 파일은 `PlexusModLoader-<버전>.jar`, 런처 프로필 키는 `plexusmodloader-<Minecraft 버전>`, 서버 jar는 `plexusmodloader-server.jar`이고, 로그는 `[Plexus Mod Loader]`, 타이틀 화면은 "Plexus 모드"로 표시합니다.
- 1.4.x 위에 다시 설치하면 기존 런처 프로필을 새 이름으로 옮깁니다(메모리 등 설정 유지). 프로필이 두 개로 늘지 않습니다.
- 1.4.x용 모드와 월드는 그대로 동작합니다. 이전 메타데이터·패키지 이름, `PolySystem` 타입, `poly` 의존 ID, `-Dpoly.*` 설정, 저장된 코드 구조물을 계속 읽습니다.
- 모드 개발자: SDK·플러그인·템플릿이 모두 Plexus 이름을 씁니다(`plexusResources`, `-PplexusMinecraft`, `newPlexusMod`). 기존 프로젝트의 이전 이름도 계속 동작합니다.

### Renamed

- Installer `PolyModLoader-<version>.jar` → `PlexusModLoader-<version>.jar` (release asset, `installerDistributions`).
- Launcher version `polymodloader-<plexus>-<minecraft>` → `plexusmodloader-<plexus>-<minecraft>`, profile key `polymodloader-<minecraft>` → `plexusmodloader-<minecraft>`; install moves a 1.4.x profile, uninstall removes both.
- Dedicated server jar `polymodloader-server.jar` → `plexusmodloader-server.jar`, default server folder `Plexus Mod Loader Server`.
- SLF4J logger and log prefix `Poly Mod Loader` → `Plexus Mod Loader`; built-in transform rule, event and system IDs `poly:*` → `plexus:*` (system `poly:game_brand` is still accepted).
- System properties `poly.*` → `plexus.*` (a `poly.*` property is copied to its `plexus.*` name at launch); report and cache folder `.poly/` → `.plexus/`; world backup files `config/plexus/` and `<world>/plexus/` (1.4.x files are read when the new ones do not exist yet).
- Public API `PolySystem` → `PlexusSystem`; classes compiled against `PolySystem` (either package) are remapped at class load.
- Gradle plugin: `polyResources` → `plexusResources`, tasks `generatePlexusResources`, `checkPlexusResources`, `validatePlexusModJson`, `newPlexusMod`, `initPlexusMod`, properties `plexusMinecraft`, `plexusTests`, `plexusLocalSdk` (the former extension and property names still work).
- Title screen line and early loading window: "Plexus mods"; resource namespace `assets/plexus`.

### Kept for compatibility

- Mod metadata `poly.mod.json`, packages `dev.polymodloader.*`, plugin ID `dev.polymodloader.mod`, SDK group `dev.polymodloader` (existing versions), dependency ID `poly`, and the structure piece ID `poly:code_structure_piece` saved in worlds.

## 1.4.2 — 2026-10-30

### Highlights

- Full package migration to dev.plexusmodloader.* across all modules with automatic class-loading remapping (LegacyPackageRemapper) for existing mods compiled against dev.polymodloader.
- Renamed all 26 root Gradle modules to plexus-* and internal classes to Plexus* (PlexusLoadingOverlay, PlexusRuntime, PlexusLauncherMain, etc.).
- Renamed all error code prefixes from POLY- to PLEXUS- across mod metadata, dependency resolution, transformation engine, and bridges.
- Native mod projects now use plexus.mod.json as the primary metadata descriptor.

### 주요 변경

- 모든 모듈의 Java 패키지를 dev.plexusmodloader.*로 마이그레이션하였으며, 기존 dev.polymodloader로 컴파일된 모드를 클래스 로딩 시 자동으로 리매핑하는 LegacyPackageRemapper를 도입했습니다.
- 26개 루트 Gradle 모듈을 plexus-*로, 내부 클래스를 Plexus*(PlexusLoadingOverlay, PlexusRuntime, PlexusLauncherMain 등)로 리네이밍했습니다.
- 모드 메타데이터, 의존성 해결, 변환 엔진 및 브릿지 전반의 내부/공개 에러 코드 접두사를 POLY-에서 PLEXUS-로 변경했습니다.
- 모드 프로젝트 메타데이터 파일로 plexus.mod.json을 기본 지원합니다.

### Architecture & Refactoring

- Root Gradle modules renamed from poly-* to plexus-* (26 modules).
- Java package namespace shifted from dev.polymodloader.* to dev.plexusmodloader.*.
- Added LegacyPackageRemapper in plexus-runtime-impl to remap legacy dev/polymodloader/ references in mod bytecode transparently.
- All internal classes (PolyLoadingOverlay, PolyRuntime, PolyLauncherMain, PolyMixinService, etc.) renamed to Plexus*.
- Error codes updated across all diagnostics (PLEXUS-METADATA-*, PLEXUS-DEPENDENCY-*, PLEXUS-COMPAT-*, PLEXUS-TRANSFORM-*, PLEXUS-SYSTEM-*, etc.).
- Full verification passed on Minecraft 26.2 (check, serverBootSmokeTest, worldCreateSaveTest) and 26.3 (compatibilityCorpus).

## 1.4.1 — 2026-10-30

### Highlights

- Rebranded in-game branding, early loading window titles, and game window titles to Plexus Mod Loader.
- Native mod specification now looks for `plexus.mod.json` first, while retaining 100% backward compatibility for existing mods with `poly.mod.json`.
- Updated game brand system ID to `plexus:game_brand`, with seamless alias fallback for `poly:game_brand` and default brand string `plexus`.
- Runtime mod ID now recognizes `plexus` in mod dependency declarations while continuing to support `poly`.

### 주요 변경

- 인게임 브랜딩, 초기 로딩 창 및 게임 윈도우 타이틀을 Plexus Mod Loader로 변경했습니다.
- 네이티브 모드 메타데이터 명세로 `plexus.mod.json`을 기본 지원하며, 기존 `poly.mod.json`을 사용하는 모드와의 100% 하위 호환성을 유지합니다.
- 게임 브랜드 시스템 ID를 `plexus:game_brand`로 갱신하고 `poly:game_brand` 별칭 및 기본 브랜드 문자열 `plexus`를 완벽 지원합니다.
- 모드 의존성 선언(`depends`)에서 런타임 모드 ID로 `plexus`를 공식 지원하며 기존 `poly` 선언도 그대로 동작합니다.

### Rebranding & Compatibility

- Updated game window titles across supported versions (26.1, 26.2, 26.3) to display `Minecraft[*] Plexus <version>`.
- Updated early loading window and loading overlay branding to display Plexus Mod Loader, with mod loader line showing `Plexus` mod counts.
- Updated title screen mod count translation keys to display "Plexus mods" (English) and "Plexus 모드" (Korean).
- `GameBrandSystem.ID` is now `plexus:game_brand` with `GameBrandSystem.LEGACY_ID` (`poly:game_brand`) mapped transparently in system replacement resolution.
- `ModFileScanner` now checks `plexus.mod.json` first and falls back to `poly.mod.json` for native mods.
- `ModDependencyResolver` supports both `plexus` and `poly` as reserved runtime mod identifiers.

## 1.4.0 — 2026-10-30

### Highlights

- Every loader now shares one early loading window on the client that looks like the game's loading screen before its first frame. It is not yet supported on macOS and can be turned off with `-Dpoly.earlyWindow=off`.
- Fabric mods next to NeoForge 26.2: more Fabric API modules load (resource conditions, crash report info, and block and item modules built on NeoForge's hooks), so more Fabric mods run; 47 loaded (was 40) in the popular Fabric mods set.
- Fixed NeoForge stopping at start when Forgified Fabric API was installed, preventing conflicts from its nested loader plugin.
- With Forge: Fabric API fluid and item hooks are only claimed where they really run, and a few mods (like fabric-biome-api-v1 next to Forge) are now left out instead of failing later.

### 주요 변경

- 클라이언트에서 모든 로더가 게임의 첫 프레임 이전 로딩 화면과 똑같이 생긴 하나의 초기 로딩 창을 함께 띄웁니다. macOS는 아직 지원하지 않으며 `-Dpoly.earlyWindow=off`로 끌 수 있습니다.
- NeoForge 26.2와 함께 쓰는 Fabric 모드: 리소스 조건, 충돌 보고서 정보, NeoForge 훅 기반 블록 및 아이템 모듈이 로드되어 더 많은 Fabric 모드가 실행됩니다. 인기 Fabric 모드 묶음에서 47개가 로드(이전 40개)됩니다.
- Forgified Fabric API가 설치되었을 때 중첩된 로더 플러그인으로 인해 NeoForge가 시작 시 멈추던 문제가 해결됩니다.
- Forge 환경: Fabric API 유체 및 아이템 훅은 실제로 실행되는 곳에서만 적용되며, Forge 옆의 fabric-biome-api-v1 등 일부 모드는 나중에 실패하는 대신 미리 제외됩니다.

### Loading screen

- Every loader now shares one early loading window on the client that opens as Poly Mod Loader starts and looks exactly like the game's loading screen before its first frame: the Mojang red background (or black with the monochrome logo option), the Mojang Studios logo, and the progress bar, plus Poly Mod Loader's spinning gold cube and name at the bottom right, mods per loader under the bar, and launch steps at the bottom left. MinecraftForge and NeoForge no longer open FML's early window, and the window closes 0.3 seconds after the game's window draws its first loading screen frame, 20 seconds after the game names its window, or at the latest 3 minutes after launch. The window is not yet supported on macOS and can be turned off with `-Dpoly.earlyWindow=off`, verified by `clientWorldReloadTest` on 26.2 and 26.3, `neoForgeClient` and `forgeClient` on 26.2, and headless checks (`check`, `worldCreateSaveTest`, `compatibilityMatrix`, `forgeGameTest`, `neoForgeWorldTest`).
- 클라이언트에서 모든 로더가 Poly 모드 로더 시작 시점부터 게임의 첫 프레임 이전 로딩 화면과 완전히 똑같이 생긴 하나의 초기 로딩 창을 띄웁니다: Mojang 빨간색 배경(단색 로고 옵션 시 검은색), Mojang Studios 로고, 진행 막대, 오른쪽 아래의 회전하는 금색 Poly 큐브와 이름, 막대 아래의 로더별 모드 수, 왼쪽 아래의 부팅 진행 상태를 보여 줍니다. MinecraftForge와 NeoForge는 더 이상 FML 자체 초기 창을 열지 않으며, 창은 게임 창이 첫 로딩 화면 프레임을 그리고 0.3초 뒤, 게임이 창 이름을 지정하고 20초 뒤, 또는 시작 후 최대 3분 뒤에 닫힙니다. macOS는 아직 지원하지 않으며 `-Dpoly.earlyWindow=off`로 끌 수 있고, 26.2와 26.3의 `clientWorldReloadTest`, 26.2의 `neoForgeClient`와 `forgeClient`, 헤드리스 검증 작업(`check`, `worldCreateSaveTest`, `compatibilityMatrix`, `forgeGameTest`, `neoForgeWorldTest`)으로 확인했습니다.

### Fixes

- Shipped the second host module under ADR-0031 (`fabric-item-api-v1` `14.5.0+poly.neoforge.26.2` in `poly-fabric-api-neoforge-v26_2`), replacing the original on `PLEXUS-COMPAT-224` under NeoForge 26.2.0.93. Replaced `FabricItemImpl` with `ItemTooltipHandlerMixin`, added `ClientItemEventHooks`, declared `getOrDefault` in `DataComponentMapBuilderMixin`, and prioritized `EnchantmentEvents.ALLOW_ENCHANTING` in `IItemExtensionMixin`. Modules now compile against NeoForge's patched client jar via `installNeoForgeClient` and `ClassTweakedJarTask`. `HostPatchAdjustments` now recognizes mod interfaces extending host interfaces as overriding defaults (`PLEXUS-COMPAT-226`). `corpusFabricNeoForge` 26.2 improved to 47 loaded / 69 excluded (was 46 / 70, 3 `224` modules left), `corpusFabricOnNeoForge` to 81 / 77 (was 78 / 80), and `corpusFabricNeoForgeClientMixins` verified 756 target classes (109 configs, 0 failed).
- ADR-0031에 따라 두 번째 호스트 모듈인 NeoForge 26.2.0.93용 `fabric-item-api-v1`(`14.5.0+poly.neoforge.26.2`, 모듈 `poly-fabric-api-neoforge-v26_2`)을 탑재하여 `PLEXUS-COMPAT-224` 발생 시 대체하도록 했습니다. `FabricItemImpl`을 제거하고 `ItemTooltipHandlerMixin`, `ClientItemEventHooks`, `DataComponentMapBuilderMixin`, `IItemExtensionMixin` 수정을 적용했습니다. `installNeoForgeClient`와 `ClassTweakedJarTask`를 통해 패치된 클라이언트 jar를 대상으로 컴파일하며, `HostPatchAdjustments`는 호스트 인터페이스를 확장하는 모드 인터페이스의 기본 메서드를 재정의로 허용합니다(`PLEXUS-COMPAT-226`). `corpusFabricNeoForge` 26.2는 47개 로드·69개 제외(이전 46 / 70, `224` 모듈 3개)로 개선되었고, `corpusFabricOnNeoForge`는 81 / 77(이전 78 / 80), `corpusFabricNeoForgeClientMixins`는 109개 설정의 756개 대상 클래스 모두 실패 0개로 통과했습니다.
- Shipped the first host module under ADR-0031 (`fabric-block-api-v1` `3.1.0+poly.neoforge.26.2` in `poly-fabric-api-neoforge-v26_2`), allowing `HostModules` to replace the module on `PLEXUS-COMPAT-224` under NeoForge 26.2.0.93; `corpusFabricNeoForge` 26.2 improved to 46 loaded / 70 excluded (was 45 / 71) with 4 `224` exclusions remaining. Updated `ModLinkVerifier` to inspect host-patched jars before vanilla jars, identifying that `fabric-biome-api-v1` accesses `ChunkGenerator.featuresPerStep` as a `Supplier` against Forge's `ClearableLazy` field and excluding it with `PLEXUS-COMPAT-112`; `corpusFabricForge` is now 85 / 81 on 26.2 (was 86 / 80) and 84 / 82 on 26.3 (was 85 / 81), and `corpusQuiltForge` 26.3 is 97 / 84 (was 98 / 83).
- ADR-0031에 따라 첫 호스트 모듈(`fabric-block-api-v1` `3.1.0+poly.neoforge.26.2`, 모듈 `poly-fabric-api-neoforge-v26_2`)을 탑재하여 NeoForge 26.2.0.93에서 원본 모듈이 `PLEXUS-COMPAT-224`로 제외될 때 `HostModules`가 대체하도록 했습니다. `corpusFabricNeoForge` 26.2는 46개 로드, 70개 제외(이전 45 / 71)로 개선되었으며 `224` 제외는 4개가 남았습니다. 패치된 jar를 먼저 검사하도록 링크 검사(`ModLinkVerifier`)를 변경해 Forge에서 `ClearableLazy`로 변경된 `ChunkGenerator.featuresPerStep`을 `Supplier`로 쓰는 `fabric-biome-api-v1`을 `PLEXUS-COMPAT-112`로 제외했습니다. `corpusFabricForge`는 26.2에서 85 / 81(이전 86 / 80), 26.3에서 84 / 82(이전 85 / 81), `corpusQuiltForge` 26.3은 97 / 84(이전 98 / 83)가 되었습니다.
- Fixed NeoForge stopping with `PLEXUS-COMPAT-208` (`NoSuchMethodError: FabricLoaderImpl.setup()`) when Forgified Fabric API was installed due to its nested `forgified-fabric-loader` FML plugin. Poly Mod Loader now patches `FMLLoader.loadPlugins` (`NeoForgeSharedMixinPatch`, FML 11 and 12) to exclude foreign Fabric Loader plugins (`PolyFml.withoutForeignFabricLoader`) when Fabric's Mixin is shared. The game, 48 NeoForge mods, and the Fabric test mod now load and pass GameTest. Two results still differ from the original Fabric API, so route A is not yet listed as supported in `COMPATIBILITY.md`.
- Forgified Fabric API 설치 시 중첩된 `forgified-fabric-loader` FML 플러그인이 자체 로더를 구동하여 `PLEXUS-COMPAT-208`(`NoSuchMethodError: FabricLoaderImpl.setup()`)로 NeoForge가 중단되던 문제를 수정했습니다. Fabric Mixin 공유 시 `FMLLoader.loadPlugins`를 패치(`NeoForgeSharedMixinPatch`, FML 11·12)하여 외부 Fabric Loader 플러그인을 제외(`PolyFml.withoutForeignFabricLoader`)하도록 처리했습니다. 게임, 48개 NeoForge 모드, Fabric 테스트 모드가 정상 로드되어 GameTest를 통과합니다. 다만 원본 Fabric API 대비 두 결과가 달라 경로 A는 아직 `COMPATIBILITY.md`에 지원으로 기재하지 않습니다.
- With NeoForge 26.2: Fabric API's `fabric-resource-conditions-api-v1` loads. An `@Inject` in `RegistryLoadTask$PendingRegistration.loadFromResource` moves before NeoForge's conditional codec call (`NeoForgeInjectionPoints`), checking Fabric conditions first. A new bridge (`HostConditionalSkip`) in `SimpleJsonResourceReloadListener` (also its `scanDirectoryWithModifier`, which `RecipeManager` uses) converts Fabric's skip marker to `DataResult.success(Optional.empty())`, matching NeoForge's skip and dropping the head handler; other shapes remain `PLEXUS-COMPAT-224`. New task `neoForgeFabricApiGameTest` passes. `corpusFabricNeoForge` loads 45 foreign mods (was 44 / 72; 5 modules left out with `224`), `corpusFabricNeoForgeClientMixins` loads 747 target classes (108 configs, 0 failed). 26.3 is unchanged (43 / 73, 7 modules left out).
- NeoForge 26.2와 함께: Fabric API의 `fabric-resource-conditions-api-v1`이 로드됩니다. `RegistryLoadTask$PendingRegistration.loadFromResource`의 `@Inject`가 NeoForge 조건부 코덱 호출 앞으로 이동하여(`NeoForgeInjectionPoints`) Fabric 조건을 먼저 검사합니다. `SimpleJsonResourceReloadListener`(`RecipeManager`가 쓰는 `scanDirectoryWithModifier` 포함)에서는 새 다리(`HostConditionalSkip`)가 Fabric의 스킵 마커를 `DataResult.success(Optional.empty())`로 변환하고 헤드 처리기를 생략하며, 다른 형태는 `PLEXUS-COMPAT-224`로 처리합니다. 신규 작업 `neoForgeFabricApiGameTest`가 통과했습니다. `corpusFabricNeoForge`는 외래 모드 45개를 로드하고(전에는 44 / 72, `224` 5개 모듈), `corpusFabricNeoForgeClientMixins`는 108개 설정의 대상 클래스 747개를 실패 0개로 로드했습니다. 26.3은 변동 없이 유지됩니다(43 / 73, 7개 모듈 제외).
- With NeoForge (26.2 and 26.3): Fabric API's `fabric-crash-report-info-v1` loads. NeoForge moved `ServerWatchdog.createWatchdogCrashReport` into `createWatchdogCrashReport(String, long, String)` calling `ThreadInfoUtil.getEntireStacktrace(threadInfo)`. A `@WrapOperation` bridge (`HostThreadDump`) runs Fabric's `printEntireThreadDump` handler; only a static `(Object)Object` handler calling `ThreadPrinting.fullThreadInfoToString` is bridged (`PLEXUS-COMPAT-224` otherwise). `corpusFabricNeoForge` loads 44 foreign mods on 26.2 (was 43 / 73, 6 left out with `224`) and 43 / 73 on 26.3 (was 42 / 74, 7 left out) without `PLEXUS-COMPAT-225`. `corpusFabricNeoForgeClientMixins` loads 744 target classes (107 configs, 0 failed); the watchdog was not triggered in game.
- NeoForge와 함께(26.2·26.3): Fabric API의 `fabric-crash-report-info-v1`이 로드됩니다. NeoForge가 `ServerWatchdog.createWatchdogCrashReport` 본문을 `createWatchdogCrashReport(String, long, String)`로 옮겨 `ThreadInfoUtil.getEntireStacktrace(threadInfo)`를 호출하므로, 새 `@WrapOperation` 다리(`HostThreadDump`)가 Fabric의 `printEntireThreadDump` 처리기를 실행합니다. `ThreadPrinting.fullThreadInfoToString`만 호출하는 정적 `(Object)Object` 처리기만 연결되며 다른 것은 `PLEXUS-COMPAT-224`입니다. `corpusFabricNeoForge`: 26.2에서 외래 모드 44개가 로드되고(전에는 43 / 73, `224` 6개), 26.3에서 43 / 73개(전에는 42 / 74, `224` 7개)이며 `PLEXUS-COMPAT-225`는 없습니다. `corpusFabricNeoForgeClientMixins`는 107개 설정의 대상 클래스 744개를 실패 0개로 로드했습니다. 감시견 자체는 게임에서 트리거되지 않았습니다.
- Before launch, `HostPatchAdjustments` now compares bytecode when checking conflicting interface default methods added by Fabric mixins and host patches (`PLEXUS-COMPAT-226`): they must make the same calls in the same order, treating class-cast receivers and `self()` as identical. MinecraftForge and Fabric API `getCraftingRemainder` pass this comparison. The check also inspects defaults under vanilla interfaces, reporting Fabric API's `ItemStackMixin` next to NeoForge (26.2 and 26.3) as `PLEXUS-COMPAT-224` because NeoForge calls `Item.getCraftingRemainder(ItemInstance)` instead of `ItemStack`. Mod counts do not change: 26.2 `corpusFabricNeoForge` passes (43 foreign mods loaded, 73 not loaded).
- 게임 시작 전 `HostPatchAdjustments`가 Fabric mixin과 호스트 패치의 기본 메서드 충돌을 검사할 때 바이트코드를 비교합니다(`PLEXUS-COMPAT-226`). 호출 순서가 같고 수신자(`this` 캐스트 또는 `self()`)가 같아야 동등으로 허용하며, MinecraftForge와 Fabric API의 `getCraftingRemainder`는 이를 통과합니다. 또한 바닐라 인터페이스 하위의 기본 메서드도 검사하여, `Item.getCraftingRemainder(ItemInstance)`를 호출하는 NeoForge(26.2·26.3) 옆의 Fabric API `ItemStackMixin`을 `PLEXUS-COMPAT-224`로 보고합니다. 로드 모드 수는 변하지 않아 26.2 `corpusFabricNeoForge`가 통과합니다(외래 모드 43개 로드, 73개 제외).
- With Forge (26.2 and 26.3): Fabric API's fluid and item mixins are only reported as adapted (`PLEXUS-COMPAT-226`) where they actually run. Bridges for boat support and swimming run Forge's call before executing Fabric's handlers, crafting remainder handlers are dropped only when bytecode confirms they just call `ItemStack.getCraftingRemainder()`, and enchanting checks prioritize Fabric's denial. Drowning and fluid jumping cannot be bridged and are reported as `PLEXUS-COMPAT-224`, leaving out `fabric-content-registries-v0` and, on 26.2, Puzzles Lib (`PLEXUS-COMPAT-111`). `corpusFabricForge`: 86 foreign mods loaded on 26.2 (was 88), 85 on 26.3 (was 86); `corpusQuiltForge` on 26.3: 98 (was 99).
- Forge와 함께(26.2·26.3): Fabric API의 유체 및 아이템 mixin은 실제로 실행되는 곳에서만 적응(`PLEXUS-COMPAT-226`)으로 보고됩니다. 보트 지원과 수영 다리는 Forge의 호출을 먼저 한 뒤 Fabric 처리기를 실행하고, 제작 잔여물 처리기는 바이트코드로 `ItemStack.getCraftingRemainder()`만 호출함을 확인할 때만 생략하며, 마법 부여 검사는 Fabric의 거부를 우선합니다. 다리를 둘 수 없는 익사와 유체 점프는 `PLEXUS-COMPAT-224`로 보고되어 `fabric-content-registries-v0`과 26.2의 Puzzles Lib(`PLEXUS-COMPAT-111`)이 빠집니다. `corpusFabricForge`: 외래 모드가 26.2에서 86개(전에는 88개), 26.3에서 85개(전에는 86개) 로드되고, 26.3 `corpusQuiltForge`는 98개(전에는 99개) 로드됩니다.
- Minecraft 26.3, with Forge: Fabric API's entity events and item modules load again, and with them the Fabric mods that need them. Fabric API's bed occupation hook follows Forge's `BlockState.setBedOccupied`, which 26.3 calls where vanilla now calls `Level.setBlockAndUpdate`; its fishing rod check (`allowModdedRods`) runs on Forge's `canPerformAction(FISHING_ROD_CAST)` with Forge's answer. `corpusFabricForge` on 26.3: 86 foreign mods loaded (was 80); `corpusQuiltForge`: 99 (was 95).
- Minecraft 26.3, Forge와 함께: Fabric API의 entity events·item 모듈과 그것이 필요한 Fabric 모드가 다시 로드됩니다. 침대 사용 훅은 26.3 바닐라가 `Level.setBlockAndUpdate`를 부르는 자리의 Forge `BlockState.setBedOccupied`를 따르고, 낚싯대 확인(`allowModdedRods`)은 Forge의 `canPerformAction(FISHING_ROD_CAST)` 결과를 받아 실행됩니다. 26.3 `corpusFabricForge`는 외부 모드 86개(전에는 80개), `corpusQuiltForge`는 99개(전에는 95개)를 로드합니다.
- With NeoForge (26.2 and 26.3): Fabric API's interaction events (`fabric-events-interaction-v0`) load, and with them the Fabric and Quilt mods that need them, such as Better Shulker Boxes on 26.2. A `@WrapOperation` of a call NeoForge replaced at the same place on the same object now runs on NeoForge's call with NeoForge's arguments and result, also when NeoForge reorders or adds arguments: the pick-block call `getCloneItemStack` (NeoForge adds the player), the fishing rod check (`canPerformAction(ItemAbility)`), and the container `setChanged` calls NeoForge moves into its own `setItem`. On 26.3, `corpusFabricNeoForge`: 41 foreign mods loaded (was 40); `corpusQuiltNeoForge`: 85 (was 83); `corpusFabricOnNeoForge`: 73 (was 68). Nine Fabric API modules are still left out next to NeoForge (`PLEXUS-COMPAT-224`).
- NeoForge와 함께(26.2·26.3): Fabric API의 상호작용 이벤트(`fabric-events-interaction-v0`)와 그것이 필요한 Fabric·Quilt 모드(26.2의 Better Shulker Boxes 등)가 로드됩니다. NeoForge가 같은 자리, 같은 객체에서 다른 호출로 바꾼 호출의 `@WrapOperation`은 이제 NeoForge의 호출에서 NeoForge의 인수와 결과로 실행되며, NeoForge가 인수 순서를 바꾸거나 인수를 더해도 됩니다: 블록 집기 호출 `getCloneItemStack`(NeoForge가 플레이어를 더함), 낚싯대 확인(`canPerformAction(ItemAbility)`), NeoForge가 자기 `setItem` 안으로 옮긴 컨테이너 `setChanged` 호출. 26.3에서 `corpusFabricNeoForge`는 외부 모드 41개(전에는 40개), `corpusQuiltNeoForge`는 85개(전에는 83개), `corpusFabricOnNeoForge`는 73개(전에는 68개)를 로드합니다. NeoForge 옆에서는 Fabric API 모듈 9개가 아직 빠집니다(`PLEXUS-COMPAT-224`).
- With NeoForge: Fabric API's transfer API loads on 26.2 and 26.3, and its entity events on 26.2. A hopper moves items through a block's Fabric storage where NeoForge finds neither a container nor its own item handler; Fabric's effect removal events (`ALLOW_EARLY_REMOVE`, `BEFORE_REMOVE`) run on NeoForge's removal in `removeAllEffects`; the sleeping direction and bed occupation events follow NeoForge 26.2's `getBedDirection` and `setBedOccupied`. NeoForge 26.3 moves the sleep checks into a lambda that does not take the bed block Fabric API's handlers take, so entity events are still left out there. 26.2: `corpusFabricNeoForge` 43 foreign mods loaded (was 41), `corpusFabricOnNeoForge` 75 (was 73), `corpusQuiltNeoForge` 107 (was 104, Gateway of Doom among them). 26.3: 42, 74, 86 and `corpusFabricNeoForgeJoin` 43 (was 41, 73, 85, 42). Seven Fabric API modules are still left out next to NeoForge 26.2, eight next to 26.3.
- NeoForge와 함께: Fabric API의 transfer 모듈이 26.2·26.3에서, entity events 모듈이 26.2에서 로드됩니다. 호퍼는 NeoForge가 용기도 자기 아이템 핸들러도 찾지 못한 블록에서 그 블록의 Fabric 저장소로 아이템을 옮기고, Fabric의 효과 제거 이벤트(`ALLOW_EARLY_REMOVE`, `BEFORE_REMOVE`)는 `removeAllEffects`에서 NeoForge의 제거 위에서 실행되며, 잠자는 방향·침대 사용 이벤트는 NeoForge 26.2의 `getBedDirection`·`setBedOccupied`를 따릅니다. NeoForge 26.3은 수면 검사를 Fabric API 처리기가 받는 침대 블록을 받지 않는 람다로 옮겨서, 26.3에서는 entity events가 아직 빠집니다. 26.2: `corpusFabricNeoForge` 외부 모드 43개(전에는 41개), `corpusFabricOnNeoForge` 75개(전에는 73개), `corpusQuiltNeoForge` 107개(전에는 104개, Gateway of Doom 포함). 26.3: 42·74·86개, `corpusFabricNeoForgeJoin` 43개(전에는 41·73·85·42개). NeoForge 26.2 옆에서 Fabric API 모듈 7개, 26.3 옆에서 8개가 아직 빠집니다.
- A `@WrapOperation` of a call the host replaced runs on the host's call only when its handler makes that call once, with its own arguments; the bridge makes the host's call before the handler runs, so a handler that skips or changes the call is left out (`PLEXUS-COMPAT-224`) as before. An injection whose handler takes the target method's parameters moves into another method only when that method's parameters start with them; otherwise the mod is left out instead of stopping the game as it starts.
- 호스트가 다른 호출로 바꾼 호출의 `@WrapOperation`은 처리기가 그 호출을 자기 인수로 한 번 할 때만 호스트의 호출에서 실행됩니다. 다리가 처리기보다 먼저 호스트의 호출을 하므로, 호출을 건너뛰거나 바꾸는 처리기는 전처럼 빠집니다(`PLEXUS-COMPAT-224`). 대상 메서드의 매개변수를 받는 처리기의 주입은, 옮길 메서드의 매개변수가 그것으로 시작할 때만 그 메서드로 옮깁니다. 아니면 게임 시작 중에 멈추지 않고 그 모드를 뺍니다.

## 1.3.0 — 2026-10-28

### Highlights

- The loading screens are Poly Mod Loader's with every loader and keep Minecraft's look: Forge's and NeoForge's early window shows Poly Mod Loader's spinning gold cube in place of the anvil and the fox, and the game's loading screen keeps the Mojang logo and progress bar with Poly Mod Loader's cube, name and each loader's mod count.
- The game window is titled `Minecraft* Poly <Minecraft version>` with every loader, from the first frame.
- Minecraft 26.1 and 26.1.2: Fabric mods next to Forge mods no longer stop the game as it starts (with Fabric API); 76 and 83 mods of the other loaders load in the popular-mod sets.

### 주요 변경

- 어느 로더로 실행해도 로딩 화면이 Poly 모드 로더의 것이 되고, Minecraft의 모습은 그대로입니다. Forge·NeoForge 초기 창은 모루·여우 자리에 회전하는 Poly 금색 큐브를 보여 주고, 게임의 로딩 화면은 Mojang 로고와 진행 막대를 그대로 두고 Poly 큐브와 이름, 로더별 모드 수를 덧그립니다.
- 게임 창 제목이 어느 로더에서든 첫 화면부터 `Minecraft* Poly <Minecraft 버전>`입니다.
- Minecraft 26.1·26.1.2: Forge 모드와 함께 쓰는 Fabric 모드가 더는 게임을 멈추지 않습니다. 인기 모드 묶음에서 다른 로더의 모드가 각각 76개, 83개 로드됩니다.

### Loading screen

- The loading screens are Poly Mod Loader's with every loader, and keep the game's look. MinecraftForge's and NeoForge's early loading window shows Poly Mod Loader's spinning gold cube in place of Forge's anvil and logo and NeoForge's running fox (and NeoForge's window icon and label), and the game's own loading screen that follows keeps the Mojang logo, background and progress bar, with the same cube and name at the bottom right and the mods each loader runs under the bar. Before, Forge and NeoForge showed their own early window, and the game's screen turned into a dark Poly Mod Loader screen. The three system properties that were meant to turn the early window off (`neoforge.earlyprogresswindow`, `fml.earlyprogresswindow`, `forge.forceDisplay`) were never read by FML and are gone.
- The game window's title is `Minecraft* Poly <Minecraft version>` with every loader (`Minecraft* Forge 26.2` and `Minecraft NeoForge* 26.3` before), from the early window on.
- 로딩 화면이 어느 로더에서든 Poly 모드 로더의 것이 되고, 게임의 모습은 그대로 둡니다. MinecraftForge·NeoForge의 초기 로딩 창은 Forge의 모루·로고와 NeoForge의 달리는 여우(NeoForge는 창 아이콘과 글자도) 자리에 회전하는 Poly 금색 큐브를 보여 주고, 이어지는 게임의 로딩 화면은 Mojang 로고·배경·진행 막대를 그대로 두고 오른쪽 아래에 같은 큐브와 이름을, 막대 아래에 로더별 모드 수를 덧그립니다. 전에는 Forge·NeoForge가 자기 초기 창을 띄웠고, 게임 화면은 어두운 Poly 화면으로 바뀌었습니다. 초기 창을 끄려던 시스템 속성 세 개(`neoforge.earlyprogresswindow`, `fml.earlyprogresswindow`, `forge.forceDisplay`)는 FML이 읽지 않는 것이라 지웠습니다.
- 게임 창 제목이 로더와 상관없이 초기 창부터 `Minecraft* Poly <Minecraft 버전>`입니다(전에는 `Minecraft* Forge 26.2`, `Minecraft NeoForge* 26.3`).

### Fixes

- Minecraft 26.1 and 26.1.2, with Forge: Fabric API no longer stops the game with `PLEXUS-COMPAT-225` (`MinecraftServerMixin.onUnloadWorldAtShutdown`). Forge renamed the local `level` to `levelx` only where the server closes its worlds, and the check before launch looked for the name in the whole method; it now looks in scope at the injection point, and the `@Local` captures the renamed local (`PLEXUS-COMPAT-212`). `corpusFabricForge`: 76 foreign mods load on 26.1, 83 on 26.1.2.
- With Forge, an injection at `Mob.setTarget`'s `asValidTarget` call moves to the target of Forge's `LivingChangeTargetEvent`, which Forge assigns there instead (Puzzles Lib's change-target event on 26.3). Puzzles Lib 26.3 is still left out next to Forge, for Fabric API modules it needs.
- Minecraft 26.1 and 26.1.2, Forge와 함께: Fabric API가 더는 `PLEXUS-COMPAT-225`로 게임을 멈추지 않습니다(`MinecraftServerMixin.onUnloadWorldAtShutdown`). Forge는 서버가 월드를 닫는 자리에서만 지역 변수 `level`을 `levelx`로 바꿨는데, 시작 전 검사는 메서드 전체에서 이름을 찾았습니다. 이제 주입 지점에서 보이는 범위에서 찾고, `@Local`이 바뀐 이름을 따라갑니다(`PLEXUS-COMPAT-212`). `corpusFabricForge`: 26.1에서 외부 모드 76개, 26.1.2에서 83개가 로드됩니다.
- Forge와 함께일 때 `Mob.setTarget`의 `asValidTarget` 호출에 대한 주입은 Forge가 그 자리에서 대입하는 `LivingChangeTargetEvent`의 대상으로 옮겨집니다(26.3의 Puzzles Lib 대상 변경 이벤트). 26.3의 Puzzles Lib은 필요한 Fabric API 모듈 때문에 Forge 옆에서 아직 빠집니다.

## 1.2.5 — 2026-10-28

### Highlights

- Minecraft 26.3: Fabric and Quilt mods run next to NeoForge and Forge mods again. In 1.2.4 these games stopped at startup or while loading.
- Minecraft 26.3 with Forge: Fabric API's registry sync and the mods that need it load; Fabric mods that add blocks no longer stop the game, and data packs with Fabric API load without a crash.
- With Forge, Puzzles Lib's Fabric build (and the mods that need it) loads again on 26.2.
- Mods that Poly Mod Loader cannot run next to Forge or NeoForge are left out before the game starts, with the reason, instead of crashing it.

### 주요 변경

- Minecraft 26.3: Fabric·Quilt 모드를 NeoForge·Forge 모드와 한 게임에서 다시 쓸 수 있습니다. 1.2.4에서는 이런 게임이 시작하거나 불러오는 중에 멈췄습니다.
- Minecraft 26.3, Forge와 함께: Fabric API의 레지스트리 동기화와 그것이 필요한 모드가 로드됩니다. 블록을 더하는 Fabric 모드가 게임을 멈추지 않고, Fabric API가 있을 때 데이터 팩도 크래시 없이 읽습니다.
- Forge와 함께일 때 26.2에서 Puzzles Lib의 Fabric 판(과 그것이 필요한 모드)이 다시 로드됩니다.
- Forge·NeoForge 옆에서 실행할 수 없는 모드는 게임을 멈추는 대신 게임 시작 전에 이유와 함께 빠집니다.

### Fixes

- With Forge, Puzzles Lib's Fabric build loads again (and with it the Fabric mods that need it): its injection into `ServerPlayer.drop` follows Forge's `ForgeHooks.onPlayerTossEvent`, and its `@Local` capture is matched by the vanilla local's name where Forge added a second local of the same type.
- With Forge, Fabric injections into `PersistentEntitySectionManager.addEntity` move into Forge's `addEntityWithoutEvent`, which holds the vanilla body.
- With NeoForge, Fabric API's registry sync `@Inject` at `Bootstrap.wrapStreams()` moves to `GameData.vanillaSnapshot()`, which NeoForge calls there instead. `fabric-registry-sync-v0` is still left out for other parts.
- Minecraft 26.3: Fabric and Quilt mods next to NeoForge mods start again. NeoForge 26.3's FML 12 adds a second Mixin class processor (`neoforge:mixin_frame_context`), which Poly Mod Loader's shared Mixin left empty, so every such game stopped with `PLEXUS-COMPAT-208` before 1.2.5. The shared Mixin now fills it, and the shape checks accept FML 11 and FML 12 only.
- Minecraft 26.3, with Forge: a Forge mod that ships a newer MixinExtras (Carry On 2.12.0) no longer stops the game. With a shared Mixin, FML's copy of MixinExtras is left out of the game layer, as NeoForge's host already did.
- Next to Forge, the check before launch now leaves out a Fabric or Quilt mod with `PLEXUS-COMPAT-224` when Forge's patch made a call it redirects static or instance (All Stacks Infinite's `consumeFuel`), or changed the type of a field it `@Shadow`s (Dwarfs and Giants' `RangedBowAttackGoal.mob`). Before, Mixin stopped the game with `PLEXUS-COMPAT-225`.
- Minecraft 26.3, with Forge: loading data packs with Fabric API no longer stops with a `ClassCastException`. Forge 66 wraps the registry element decoder in `ConditionCodec`, so the call Fabric API's loot table hook wraps returns an `Optional`; the hook now runs through a bridge that hands it the table and gives Forge back its `Optional`, so Forge's condition check and `onJsonDataParsed` still run (`PLEXUS-COMPAT-226`). Other wraps of such a call are left out before launch (`PLEXUS-COMPAT-224`).
- Next to NeoForge, a Fabric mod's own copy of the host loader's classes (Forge Config API Port's Fabric build carries 36 of FML's and NeoForge's config classes) is checked against the host's classes, which are the ones that run. A mod that uses a member the host's class lacks is left out before the game starts with the new `PLEXUS-COMPAT-141`. Before, the 26.3 server stopped with `NoSuchFieldError: ModConfig$Type.SERVER`.
- Minecraft 26.3, with Forge: Fabric and Quilt mods that register blocks or creative tabs in their initializer no longer stop the game with "Registry minecraft:block is already frozen". Without Fabric API's registry sync (left out under Forge 66), vanilla freezes the built-in registries before mods initialize; Poly Mod Loader now opens them (and Forge's wrappers' own `frozen` flag) around that initialization and freezes them again afterwards. It reads Forge's write checks from the class files first; a Forge release that checks something else stops the launch with the new `PLEXUS-COMPAT-227` before those mods run. `corpusQuiltForge` on 26.3 passes: 91 foreign mods loaded, 90 left out.
- Minecraft 26.3, with Forge: Fabric API's registry sync (`fabric-registry-sync-v0`) loads again, and with it `fabric-object-builder-api-v1`. Forge 66's data generators read `RegistryDataLoader.getWorldAndDimensionRegistries()` where vanilla reads `WORLD_REGISTRIES`, which registry sync redirects; the redirect now moves to Forge's call through a bridge that returns Fabric's list followed by Forge's own entries (`PLEXUS-COMPAT-226`). `corpusFabricForge` on 26.3: 80 foreign mods loaded (was 76); `corpusQuiltForge`: 95 (was 91).
- Minecraft 26.3: Fabric·Quilt 모드와 NeoForge 모드를 함께 쓰는 게임이 다시 시작됩니다. NeoForge 26.3의 FML 12가 Mixin 클래스 처리기를 하나 더 두는데(`neoforge:mixin_frame_context`), Poly 모드 로더의 공유 Mixin이 이를 비워 두어 이런 게임은 모두 `PLEXUS-COMPAT-208`로 멈췄습니다. 이제 공유 Mixin이 그 자리를 채우고, 형태 검사는 FML 11과 FML 12만 받아들입니다.
- Minecraft 26.3, Forge와 함께: 더 새 MixinExtras를 품은 Forge 모드(Carry On 2.12.0)가 있어도 게임이 멈추지 않습니다. Mixin을 공유할 때는 FML의 MixinExtras 사본을 게임 계층에서 뺍니다(NeoForge 쪽은 이미 그렇게 했습니다).
- Forge와 함께일 때, Forge 패치가 리다이렉트 대상 호출을 static↔인스턴스로 바꿨거나(All Stacks Infinite의 `consumeFuel`) `@Shadow` 필드의 형을 바꾼 경우(Dwarfs and Giants의 `RangedBowAttackGoal.mob`) 시작 전 검사가 그 Fabric·Quilt 모드를 `PLEXUS-COMPAT-224`로 뺍니다. 전에는 Mixin이 `PLEXUS-COMPAT-225`로 게임을 멈췄습니다.
- Minecraft 26.3, Forge와 함께: Fabric API가 있을 때 데이터 팩을 읽다가 `ClassCastException`으로 멈추지 않습니다. Forge 66은 레지스트리 요소 디코더를 `ConditionCodec`으로 감싸서, Fabric API의 전리품 테이블 훅이 감싸는 호출이 `Optional`을 돌려줍니다. 이제 그 훅은 브리지를 거쳐 테이블을 받고 Forge에는 다시 `Optional`을 돌려주므로, Forge의 조건 검사와 `onJsonDataParsed`도 그대로 실행됩니다(`PLEXUS-COMPAT-226`). 그런 호출을 다르게 감싸는 경우는 시작 전에 뺍니다(`PLEXUS-COMPAT-224`).
- NeoForge와 함께일 때, Fabric 모드가 품은 호스트 로더 클래스의 사본(Forge Config API Port의 Fabric 판은 FML·NeoForge 설정 클래스 36개를 품음)을 실제로 실행되는 호스트의 클래스와 대조합니다. 호스트 클래스에 없는 멤버를 쓰는 모드는 새 오류 코드 `PLEXUS-COMPAT-141`로 게임 시작 전에 뺍니다. 전에는 26.3 서버가 `NoSuchFieldError: ModConfig$Type.SERVER`로 멈췄습니다.
- Minecraft 26.3, Forge와 함께: 초기화에서 블록이나 크리에이티브 탭을 등록하는 Fabric·Quilt 모드가 "Registry minecraft:block is already frozen"으로 게임을 멈추지 않습니다. Fabric API의 레지스트리 동기화가 빠지면(Forge 66에서) 바닐라가 모드 초기화 전에 내장 레지스트리를 얼립니다. 이제 Poly 모드 로더가 그 초기화 동안 레지스트리(와 Forge 래퍼 자신의 `frozen` 표시)를 열고 끝나면 다시 얼립니다. 먼저 클래스 파일에서 Forge의 쓰기 검사를 읽고, 다른 것을 검사하는 Forge 릴리스면 그 모드들이 실행되기 전에 새 오류 코드 `PLEXUS-COMPAT-227`로 시작을 멈춥니다. 26.3 `corpusQuiltForge`가 통과합니다(외부 모드 91개 로드, 90개 제외).
- Minecraft 26.3, Forge와 함께: Fabric API의 레지스트리 동기화(`fabric-registry-sync-v0`)가 다시 로드되고, 그것이 필요한 `fabric-object-builder-api-v1`도 로드됩니다. Forge 66의 데이터 생성기는 바닐라가 `WORLD_REGISTRIES`를 읽는 자리에서 `RegistryDataLoader.getWorldAndDimensionRegistries()`를 부르는데, 레지스트리 동기화가 바로 그 읽기를 바꿉니다. 이제 그 `@Redirect`는 브리지를 거쳐 Forge의 호출로 옮겨지고, Fabric의 목록 뒤에 Forge 자신의 항목을 붙여 돌려줍니다(`PLEXUS-COMPAT-226`). 26.3 `corpusFabricForge`는 외부 모드 80개(전에는 76개), `corpusQuiltForge`는 95개(전에는 91개)를 로드합니다.
- Forge의 `ForgeHooks.onPlayerTossEvent`를 따라 Puzzles Lib의 `ServerPlayer.drop` 주입을 옮기고, Forge가 같은 형의 지역 변수를 하나 더 만든 곳에서 `@Local`을 바닐라 변수 이름으로 찾습니다. 그래서 Forge와 함께 Puzzles Lib의 Fabric 판(과 그것이 필요한 Fabric 모드)이 다시 로드됩니다.
- Forge와 함께일 때 `PersistentEntitySectionManager.addEntity`에 대한 Fabric 주입은 바닐라 본문을 가진 Forge의 `addEntityWithoutEvent`로 옮겨집니다.
- NeoForge와 함께일 때 Fabric API 레지스트리 동기화의 `Bootstrap.wrapStreams()` 주입(`@Inject`)은 NeoForge가 그 자리에서 부르는 `GameData.vanillaSnapshot()`으로 옮겨집니다. `fabric-registry-sync-v0`는 다른 부분 때문에 여전히 빠집니다.

## 1.2.4 — 2026-10-27

### Highlights

- Fixes three bugs from 1.2.2: NeoForge mods such as JEI, Kotlin for Forge, Lithium and MoreCulling load again; a Fabric dedicated server with Fabric API starts again; and Fabric API's entity attributes work next to Forge and NeoForge.
- Fabric and NeoForge mods together: JEI's MezzConfig no longer stops the server.
- Minecraft 26.3: Fabric mods that use the renamed rendering classes (AppleSkin, Cloth Config, GeckoLib, YACL, ...) are no longer left out on servers.
- The installer is now one `.jar` for every system (Java 17 or newer); the Windows `.exe` is gone.

### 주요 변경

- 1.2.2에서 생긴 버그 세 가지를 고쳤습니다. JEI, Kotlin for Forge, Lithium, MoreCulling 같은 NeoForge 모드가 다시 로드되고, Fabric API를 넣은 Fabric 전용 서버가 다시 시작되며, Forge·NeoForge와 함께일 때 Fabric API의 엔티티 속성 기능이 동작합니다.
- Fabric 모드와 NeoForge 모드를 함께 쓸 때 JEI의 MezzConfig 때문에 서버가 멈추지 않습니다.
- Minecraft 26.3: 이름이 바뀐 렌더링 클래스를 쓰는 Fabric 모드(AppleSkin, Cloth Config, GeckoLib, YACL 등)가 서버에서 더 이상 빠지지 않습니다.
- 설치 프로그램은 이제 모든 시스템에서 `.jar` 하나입니다(Java 17 이상). Windows `.exe`는 없어졌습니다.

### Fixes

- NeoForge mods with a `[modproperties.<id>]` table in `neoforge.mods.toml` load again. Since 1.2.2 they were left out with `PLEXUS-COMPAT-217` ("Invalid key: Unexpected ':'"), whether or not Fabric mods were installed: on 26.2 JEI, Kotlin for Forge, Lambda Dynamic Lights, Lithium and MoreCulling, and the mods that need them.
- A Fabric dedicated server with Fabric API starts again. Since 1.2.2 Poly Mod Loader added a `getBuilder()` to `AttributeSupplier$Builder` also without Forge or NeoForge, and Mixin then refused Fabric API's accessor in `Bootstrap.validate`. Now only Forge's and NeoForge's patched class gets it.
- With Forge or NeoForge, Fabric API's `getBuilder()` on `AttributeSupplier$Builder` no longer throws `LinkageError` (loader constraint violation on Guava's `ImmutableMap$Builder`); the game class loader has its own copy of the bridge.
- With NeoForge, a mod shipped as a game library whose JarJar holds the mod (MezzConfig's `-standalone.jar`, needed by JEI) counts as one NeoForge runs, so its Fabric build is left out (`PLEXUS-COMPAT-139`) instead of running next to it. Before, the server stopped: "More than one MezzConfig physical-side provider is present".
- NeoForge injection points: the four client entries 1.2.3 added named calls vanilla does not make, so they moved nothing. `ServerPlayer.openMenu` now has the two calls NeoForge really moved (`closeContainer()` and `send(Packet)`), and the other three are removed. `NeoForgeInjectionPointsTest` checks every entry against NeoForge's patched client and the vanilla client.
- Minecraft 26.3: `com.mojang.renderpearl` (Blaze3D's new name) counts as a client package in the link check. Before, nine Fabric mods of the 26.3 corpus (AppleSkin, Cloth Config, GeckoLib, YACL, ...) and the mods that need them were left out on the server with `PLEXUS-COMPAT-112`.
- `neoforge.mods.toml`에 `[modproperties.<id>]` 표가 있는 NeoForge 모드가 다시 로드됩니다. 1.2.2부터 Fabric 모드가 있든 없든 `PLEXUS-COMPAT-217`("Invalid key: Unexpected ':'")로 빠졌습니다. 26.2에서는 JEI, Kotlin for Forge, Lambda Dynamic Lights, Lithium, MoreCulling과 이것들이 필요한 모드입니다.
- Fabric API를 넣은 Fabric 전용 서버가 다시 시작됩니다. 1.2.2부터 Forge·NeoForge가 없어도 `AttributeSupplier$Builder`에 `getBuilder()`를 넣어, Mixin이 `Bootstrap.validate`에서 Fabric API의 accessor를 거부했습니다. 이제 Forge·NeoForge가 패치한 클래스에만 넣습니다.
- Forge·NeoForge와 함께일 때 Fabric API의 `AttributeSupplier$Builder.getBuilder()`가 더 이상 `LinkageError`(Guava `ImmutableMap$Builder`의 로더 제약 위반)를 던지지 않습니다. 게임 클래스로더가 브리지를 따로 한 벌 정의합니다.
- NeoForge에서, 실제 모드를 JarJar로 품은 game library jar(JEI가 필요로 하는 MezzConfig의 `-standalone.jar`)도 NeoForge가 실행하는 모드로 셉니다. 그래서 같은 모드의 Fabric 판은 함께 실행되지 않고 빠집니다(`PLEXUS-COMPAT-139`). 전에는 서버가 "More than one MezzConfig physical-side provider is present"로 멈췄습니다.
- NeoForge 주입 지점: 1.2.3에서 넣은 클라이언트 항목 4개는 바닐라에 없는 호출을 가리켜 아무것도 옮기지 않았습니다. `ServerPlayer.openMenu`는 NeoForge가 실제로 옮긴 호출 두 개(`closeContainer()`, `send(Packet)`)로 고쳤고, 나머지 셋은 지웠습니다. `NeoForgeInjectionPointsTest`가 모든 항목을 NeoForge의 패치된 클라이언트와 바닐라 클라이언트에 대조합니다.
- Minecraft 26.3: 링크 검사가 `com.mojang.renderpearl`(Blaze3D의 새 이름)을 클라이언트 패키지로 봅니다. 전에는 26.3 모드 묶음의 Fabric 모드 9개(AppleSkin, Cloth Config, GeckoLib, YACL 등)와 이것들이 필요한 모드가 서버에서 `PLEXUS-COMPAT-112`로 빠졌습니다.

### Installer

- The installer is `PolyModLoader-<version>.jar` only, on every platform (Java 17 or newer). The Windows `.exe` and its Rust launcher are gone, and releases attach the jar and `SHA256SUMS.txt`. Releases up to 1.2.3 keep their `.exe`.
- 설치 프로그램은 모든 시스템에서 `PolyModLoader-<버전>.jar` 하나입니다(Java 17 이상). Windows `.exe`와 그 Rust 실행기를 없앴고, 릴리스에는 jar와 `SHA256SUMS.txt`만 올립니다. 1.2.3까지의 릴리스에 있는 `.exe`는 그대로 둡니다.

## 1.2.3 — 2026-10-26

### Highlights

- Loading screen text rendering glitch fix: resolved font rendering and character set corruption on the custom Poly loading overlay across Minecraft 26.1, 26.2, and 26.3 using standard Component literal formatting with ChatFormatting color codes.
- Direct GitHub Issues routing for bug reports: error screens, crash handlers, and report documentation links now navigate directly to official GitHub Issues for immediate tracking and transparent issue resolution.
- NeoForge Fabric API compatibility adaptations: added NeoForgeInjectionPoints to route injection point replacements for client screens, container menus, and data attachment hooks under NeoForge.

### 주요 변경

- 로딩 화면 텍스트 깨짐 현상 수정: Minecraft 26.1, 26.2, 26.3 커스텀 Poly 로딩 오버레이에서 발생하던 폰트 렌더링 및 문자 깨짐 오류를 표준 Component literal 및 ChatFormatting 색상 코드로 수정하여 깨짐 없이 선명하게 렌더링되도록 개선했습니다.
- 오류 발생 시 GitHub Issues 바로 연결: 오류 발생 화면 및 버그 리포트 링크를 공식 GitHub Issues 페이지로 직접 연결하여 신속하고 투명하게 문제를 접수/추적할 수 있도록 개선했습니다.
- NeoForge 환경 Fabric API 호환 적응점 확대: NeoForge 환경에서 클라이언트 화면, 컨테이너 메뉴, 데이터 어태치먼트 훅을 위한 주입점 대체 규칙(`NeoForgeInjectionPoints`)을 추가하여 호환성을 한층 더 강화했습니다.

### Client and loader adaptations

- Standardized text rendering in `PolyLoadingOverlay`: replaced manual glyph manipulation with Minecraft's built-in `Component.literal` and `ChatFormatting` pipeline across `poly-game-v26_1`, `poly-game-v26_2`, and `poly-game-v26_3`, eliminating character encoding artifacts and unmapped glyph square icons across diverse GPU backends and window sizes.
- Streamlined crash report and error handling: routed error and feedback CTAs directly to `https://github.com/rigelx2b/Poly-Mod-Loader/issues/new`, providing user-friendly diagnostic issue reporting.
- Added `NeoForgeInjectionPoints`: adapted client screen mixins, menu hooks, and data attachments for NeoForge host patches.

## 1.2.2 — 2026-10-26

### Highlights

- Dedicated custom Poly loading screen (`PolyLoadingOverlay`): runs a sleek dark `#0E131F` loading overlay across Minecraft 26.1, 26.2 and 26.3, replacing vanilla and third-party loader loading screens.
- Live loader mod count badge overlay: displays real-time active mod counts per loader (`Fabric`, `Forge`, `NeoForge`, `Quilt`, and `Poly`) directly on the Poly loading screen.
- Suppressed host loader early windows and branding mod counts: hides Forge and NeoForge early progress windows, and strips third-party "(X mods loaded)" counts from title screen branding.
- Extensive Fabric API adaptations on Forge and NeoForge: adapted `fabric-item-api-v1`, `fabric-registry-sync-v0`, `fabric-content-registries-v0` (via FluidWrap), `fabric-data-generation-api-v1`, `fabric-entity-events-v1` (via BedWrap), `fabric-object-builder-api-v1` (via AttributeBuilderBridge), and Priority 3 modules so multi-loader modpacks run without crash or incompatibility.
- Modernized documentation and brand identity: unified branding as "Poly", clarified in-game bytecode engine identity vs external launchers, and enhanced security and verification transparency.

### 주요 변경

- Poly 전용 독자 로딩 화면(`PolyLoadingOverlay`): Minecraft 26.1, 26.2, 26.3 전 버전에 걸쳐 기존 및 타 로더의 로딩 화면을 대체하는 세련된 `#0E131F` 다크 테마 커스텀 로딩 화면을 적용했습니다.
- 실시간 로더별 모드 수 오버레이: 로딩 화면 상단에 로더별(`Fabric`, `Forge`, `NeoForge`, `Quilt`, `Poly`) 및 통합 모드 수를 실시간으로 보여주는 커스텀 뱃지 UI를 탑재했습니다.
- 타 로더 조기 로딩 창 및 모드 수 표기 차단: Forge 및 NeoForge의 고유 조기 진행 윈도우(`earlyprogresswindow`)를 끄고, 타이틀 화면 브랜딩 문자열에서 타 로더 모드 수 표기(`(X mods loaded)` 등)를 완전히 제거했습니다.
- Forge 및 NeoForge 환경에서의 Fabric API 호환성 대폭 강화: `fabric-item-api-v1`, `fabric-registry-sync-v0`, `fabric-content-registries-v0`(FluidWrap), `fabric-data-generation-api-v1`, `fabric-entity-events-v1`(BedWrap), `fabric-object-builder-api-v1`(AttributeBuilderBridge) 및 Priority 3 모듈을 호스트 패치에 맞추어 자동 적응하도록 브릿지를 구축하여 충돌 없이 함께 실행됩니다.
- 브랜드 정체성 및 사이트 신뢰성 강화: 공식 명칭을 "Poly"로 단일화하고, 런처가 아닌 마인크래프트 내부 바이트코드 변환 엔진 정체성을 명시하였으며, 보안 검증(SHA-256, 코드 서명) 체계를 보강했습니다.

### Fabric and Quilt mods next to a host loader

- Adapted `fabric-content-registries-v0`: added `FluidWrap` (`@WrapOperation` bridge) adaptations in `HostPatchAdjustments` and injection point replacements in `ForgeInjectionPoints` for Forge's custom fluid patches across `AbstractBoat` (`checkInWater` & `isUnderwater` -> `canBoatInFluid`), `Entity` (`updateSwimming` -> `isInWaterOrSwimmable` and `canStartSwimming`; `isVisuallyCrawling` -> `isInWaterOrSwimmable`), and `LivingEntity` (`travelInFluid` -> `travelInFluid(Vec3, FluidState)`, `baseTick` -> `ForgeHooks.onLivingBreathe`, and `aiStep` -> `jumpInFluid`), filtering out dangling MixinExtras `@Expression` / `@Definitions` annotations. The number of Fabric API modules blocked by `PLEXUS-COMPAT-224` under MinecraftForge drops to 2 (`fabric-item-api-v1`, `fabric-registry-sync-v0`).
- Adapted `fabric-data-generation-api-v1`: added compound method & point retargeting for `Placement.IN_METHOD` in `HostPatchAdjustments` and injection point replacements in `ForgeInjectionPoints` for Forge's tag saving lambda changes on `TagsProvider.lambda$run$5` (`DataProvider.saveStable` -> `lambda$run$6`, and `TagFile.<init>(List, boolean)` -> `lambda$run$6:TagFile.<init>(List, boolean, List)`), allowing Fabric API's tag-building injectors to cleanly adapt across MinecraftForge. The number of Fabric API modules blocked by `PLEXUS-COMPAT-224` under MinecraftForge drops to 3 (`fabric-content-registries-v0`, `fabric-item-api-v1`, `fabric-registry-sync-v0`).
- Adapted `fabric-entity-events-v1`: added `@WrapOperation bridge` adaptations in `HostPatchAdjustments` and injection point replacements in `ForgeInjectionPoints` for Forge's bed patches on `LivingEntity` (`getBedOrientation` -> `BlockState.getBedDirection`, `lambda$stopSleeping$0` -> `BlockState.setBedOccupied`), routing Fabric API's `EntitySleepEvents.MODIFY_SLEEPING_DIRECTION` and `EntitySleepEvents.SET_BED_OCCUPATION_STATE` cleanly across MinecraftForge. The number of Fabric API modules blocked by `PLEXUS-COMPAT-224` under MinecraftForge drops to 4 (`fabric-content-registries-v0`, `fabric-data-generation-api-v1`, `fabric-item-api-v1`, `fabric-registry-sync-v0`).
- Adapted `fabric-object-builder-api-v1`: added `AttributeBuilderBridge` to bridge `AttributeSupplierBuilderAccessor.getBuilder()` (`ImmutableMap.Builder`) with Forge/NeoForge's `Map` field on `AttributeSupplier$Builder`, adapted the `@Accessor` via `PLEXUS-COMPAT-212` in `HostAddedMembers`, and injected the bridge method and interface via `FabricClassTransformer`. The number of Fabric API modules blocked by `PLEXUS-COMPAT-224` under MinecraftForge drops to 5.
- Priority 3 Fabric API native patch adaptations: supported equivalent collection getters in `HostAddedMembers` (allowing `TagFile.remove()` on Forge and NeoForge to be served by the host's record component accessor, resolving `fabric-tag-api-v1` with `PLEXUS-COMPAT-212`), added `sameReturnType` retargeting for `@ModifyExpressionValue` in `HostPatchAdjustments`, and added NeoForge 3-arg `BlockParticleOption` constructor retarget rules for `Entity.spawnSprintParticle` and `LivingEntity.checkFallDamage` (`fabric-particles-v1`). The number of Fabric API modules blocked by `PLEXUS-COMPAT-224` under MinecraftForge drops to 6.
- Before the dependency check, `HostPatchCheck` asks each bridge which mods cannot run as written on the host's patched classes (`ModLoaderBridge.hostIncompatibilities`, read from the host's jars, no class defined); those get a blocking `PLEXUS-COMPAT-224` with every mixin and reason, and the mods that need them are left out with `114`. Every copy of a mod (installed and nested, in different versions) is checked.
- Kept, because the mixin still works as written: injections moved to where the host put the same point, bridges for added or reordered parameters, calls with trailing arguments, calls moved into a helper (new information code `PLEXUS-COMPAT-226`), members the patch added with the same code and renamed locals (`212`), receiver guards (`222`).
- Removed: forcing every injector of those mods to `require = 0` and local capture to `CAPTURE_FAILSOFT`, leaving mixins out of their configuration, taking injector annotations off, renaming mixin methods (`213`) and accessors that throw when called (`214`). `138`, `213` and `214` are retired.
- The comparison now also sees slice boundaries the patch removed, injection points the patch moved out of a slice, `NEW` of a constructor the patch no longer calls, and, for a selector without a descriptor, only the first method of that name, as Mixin picks it (NeoForge's `BaseContainerBlockEntity.setItem(int, ItemStack)` now calls a new overload that holds the vanilla body).
- A failure the check before the launch did not foresee is no longer skipped: the second check before Mixin starts stops the launch, and a Mixin error in the game keeps Mixin's action, as under Fabric Loader. Both are reported as Poly Mod Loader's (`PLEXUS-COMPAT-225`), with the mod to remove.
- 26.2, game test server (headless, 2026-10-25; 26.1 and 26.1.2 not run again): `corpusFabricForge` loads 42 foreign mods and leaves out 124 (before: 91 and 75), 14 of them with `224` (10 Fabric API modules, Architectury, Balm, Lithium, Puzzles Lib); `corpusFabricNeoForge` loads 28 Fabric mods (before: 54), 16 Fabric API modules with `224`; `corpusFabricOnNeoForge` 37 (before: 96). Next to NeoForge, Fabric API's resource loader is left out, so most Quilt mods' data packs are no longer enabled (`corpusQuiltNeoForge`), and Fabric API's registry sync no longer registers its `fabric:` channels (`corpusFabricNeoForgeJoin`). `forgeFabricApiGameTest` no longer shows Fabric's block break events next to Forge, because the modules behind them are left out. Every run creates, tests and saves its world with no Mixin error.

## 1.2.1 — 2026-10-25

### Highlights

- The installer window has a language menu in its top right corner: switch between English and 한국어 (Korean) at any time; what you have entered stays. The window still opens in your system's language.

### 주요 변경

- 설치 프로그램 창 오른쪽 위에 언어 메뉴가 생겼습니다. English와 한국어를 언제든 바꿀 수 있고, 입력한 값은 그대로 남습니다. 창은 여전히 시스템 언어로 열립니다.

### Installer

- `InstallerWindow.Language`: the window starts in `Language.system()`; choosing another language rebuilds the window in place and carries over the target, Minecraft version, folders, memory sizes, check boxes, the Advanced section and the log. The menu is disabled while an install runs.

### Building from source

- The public source repository holds the loader's source and build: `examples/`, `test-mods/`, `docs/` and the CI workflows are not in it. Without `examples/` and `test-mods/` the build includes neither; the loader, the installer and the unit tests build, and the game test tasks that need those mods stop with a message.
- Minecraft asset downloads no longer fail when several projects fill the shared cache at once on a fresh machine (Windows refused the second move of the same file); I/O errors and HTTP 429/5xx answers are retried.

## 1.2.0 — 2026-10-25

### Highlights

- Minecraft 26.3 is supported. Poly Mods run on it without being rebuilt, including their default key bindings (26.3 reads the keyboard through SDL; Poly Mod Loader converts its key codes, ADR-0029). Fabric, Quilt, Forge (26.3-66.1.0) and NeoForge (26.3.0.98) mods run with the compatibility test mods on 26.3; the real-mod corpus for 26.3 is not run yet.
- A mod can carry data and assets for several Minecraft versions in one jar: Poly Mod Loader now reads the overlays of a mod's `pack.mcmeta`, as the game does for its own packs. 26.3 changed several data formats (`worldgen/feature`, `material_rule`) and compiles shaders with `#include` and explicit locations, so mods that ship such files need a 26.3 overlay.
- Poly Mod Loader is now open source under the Mozilla Public License 2.0, and its source is public at https://github.com/rigelx2b/Poly-Mod-Loader. You may use, modify and redistribute it for any purpose, including commercial ones; files of Poly Mod Loader that you change and distribute stay under the MPL 2.0. Mods, modpacks and launchers choose their own license.
- Code in `templates/` and `examples/` is under MIT No Attribution, so it can be copied into mods freely. The names "Poly" and "Poly Mod Loader" and the logo are not covered by the license; `TRADEMARKS.md` says how to use them.
- Releases up to 1.1.0 keep the PolyLoader Non-Commercial License 1.0 they were distributed under.

### 주요 변경

- Minecraft 26.3을 지원합니다. Poly 모드는 다시 빌드하지 않고 26.3에서 실행되며, 기본 키 바인딩도 그대로입니다(26.3은 키보드를 SDL로 읽고, Poly 모드 로더가 키 코드를 바꿉니다, ADR-0029). Fabric·Quilt·Forge(26.3-66.1.0)·NeoForge(26.3.0.98) 모드가 26.3에서 호환성 테스트 모드와 함께 실행됩니다. 26.3 실제 모드 묶음 검증은 아직 하지 않았습니다.
- 모드 하나에 여러 Minecraft 버전용 데이터와 리소스를 담을 수 있습니다. 게임이 자기 팩에 하듯 모드의 `pack.mcmeta` 오버레이를 읽습니다. 26.3은 데이터 형식 몇 가지(`worldgen/feature`, `material_rule`)를 바꾸고 셰이더를 `#include`와 명시적 위치로 컴파일하므로, 그런 파일을 든 모드는 26.3 오버레이가 필요합니다.
- Poly 모드 로더가 Mozilla Public License 2.0을 따르는 오픈소스가 되었고, 소스를 https://github.com/rigelx2b/Poly-Mod-Loader 에 공개합니다. 상업적 목적을 포함해 어떤 목적으로든 사용, 수정, 재배포할 수 있습니다. 고쳐서 배포하는 Poly 모드 로더 파일은 MPL 2.0으로 남습니다. 모드, 모드팩, 런처는 자기 라이선스를 정합니다.
- `templates/`와 `examples/`의 코드는 MIT No Attribution이라 모드에 자유롭게 가져다 쓸 수 있습니다. "Poly", "Poly 모드 로더"라는 이름과 로고는 라이선스에 포함되지 않으며, 쓰는 방법은 `TRADEMARKS.md`에 있습니다.
- 1.1.0까지의 릴리스는 배포 당시의 PolyLoader Non-Commercial License 1.0을 따릅니다.

### Minecraft 26.3

- New modules `poly-version-adapter-v26_3` and `poly-game-v26_3`: natural mob spawns as the biome attribute `NATURAL_MOB_SPAWNS`, the merged `ChunkGenerator.buildTerrain`, features that carry their configuration, compiled density functions, the `renderpearl` rendering API (mod shader uniforms bound in `FrontendRenderPass.setPipeline`), and the spectated-entity post effect slot.
- Key codes (ADR-0029): `KeyCodes` and default keys stay GLFW values on every version; on 26.3 the game layer converts them to SDL scancodes, and a key 26.3 does not have starts unbound with `PLEXUS-CLIENT-008`.
- Mod packs use the overlays their `pack.mcmeta` picks for the running pack format (all versions); an unreadable `pack.mcmeta` is `PLEXUS-RESOURCE-010` and the pack is used without overlays.
- Forge 26.3-66.1.0 and NeoForge 26.3.0.98 run Forge and NeoForge mods on 26.3. NeoForge for 26.3 (FML 12) no longer runs graphics bootstrap plugins on a server, as on NeoForge's own server.
- A stopped server logs `[Poly Mod Loader] Server stopped after saving and closing its worlds` (26.3 no longer logs that all dimensions are saved).
- Checked on 26.3: `check`, `serverBootSmokeTest`, `worldCreateSaveTest`, `nativeApiGameTests` (62), `compatibilityMatrix` (17 scenarios), `neoForgeWorldTest`, `forgeWorldTest`, `serverInstallTest` (installed server with Forge, Quilt and NeoForge mods), and with a window `clientWorldReloadTest` (mod shaders, uniforms, key bindings) and `launcherProfileTest`. 26.1 and 26.2 pass the same headless checks. Not run on 26.3 yet: the real-mod corpus (`compatibilityCorpus`).
- Test worlds made by the 26.3 game test server are flat in every dimension, which the game opens only after a backup prompt; the client checks give the copied world the game's own nether and end generators. `serverInstallTest` installs the Minecraft version the build runs, which its test mods are built for.

### License (ADR-0028)

- `LICENSE` is the Mozilla Public License 2.0 text; `templates/LICENSE` and `examples/LICENSE` are MIT No Attribution; `TRADEMARKS.md` is new; `THIRD_PARTY_NOTICES.md`, which every jar carries in `META-INF`, names the license and where the source is (MPL 2.0 section 3.2).

## 1.1.0 — 2026-10-25

### Highlights

- NeoForge mods now run in the same game as Fabric and Quilt mods on Minecraft 26.1, 26.1.2 and 26.2: a client with about 60 Fabric and 50 NeoForge mods joins a world, plays, saves and quits; the game test server and the dedicated server run them too.
- Fabric mods that NeoForge with Sinytra Connector could not start in our test (Architectury, Balm, Lithium, Puzzles Lib, Forge Config API Port) run next to NeoForge on Poly Mod Loader.
- What cannot run together is left out before the game starts, with the reason. Only Forge mods and NeoForge mods together are still not possible (`PLEXUS-COMPAT-221`).

### 주요 변경

- Minecraft 26.1, 26.1.2, 26.2에서 NeoForge 모드를 Fabric·Quilt 모드와 한 게임에서 실행합니다. Fabric 모드 약 60개와 NeoForge 모드 약 50개를 넣은 클라이언트가 월드에 들어가 플레이하고 저장한 뒤 종료하며, 게임 테스트 서버와 전용 서버에서도 실행됩니다.
- 우리 테스트에서 NeoForge + Sinytra Connector가 시작하지 못한 Fabric 모드(Architectury, Balm, Lithium, Puzzles Lib, Forge Config API Port)가 Poly 모드 로더에서는 NeoForge 옆에서 실행됩니다.
- 함께 실행할 수 없는 것은 게임 시작 전에 이유와 함께 빠집니다. Forge 모드와 NeoForge 모드를 한 게임에 넣는 것만 아직 안 됩니다(`PLEXUS-COMPAT-221`).

### NeoForge with Fabric and Quilt (ADR-0026 30-43)
- NeoForge mods now run in the same game as Fabric and Quilt mods (ADR-0026 30-33), as Forge mods already do: one Mixin serves every loader, NeoForge's FML does not start its own, and Fabric mods initialise with NeoForge's registries open. Checked on the game test server and the dedicated server with the real-mod corpus (`corpusFabricNeoForge`, `corpusFabricOnNeoForge`, `corpusFabricNeoForgeServer`, `corpusQuiltNeoForge`) and headless on the client (`corpusFabricNeoForgeClientMixins`), on 26.2, 26.1.2 and 26.1; see `docs/COMPATIBILITY.md`. `PLEXUS-COMPAT-216` now names this combination only when NeoForge's Mixin start is not the code Poly Mod Loader checked.
- Fabric mixins that a host loader's patch stops are handled more carefully next to NeoForge and Forge: injections that read state a stopped injection sets stop too, a mixin that would replace an argument the host computes does not run (both `PLEXUS-COMPAT-138`), Mixin puts field initialisers right after the delegate constructor call, and a widened field no longer stops NeoForge's field-to-getter coremod.
- A mod built for Fabric and for the host loader under IDs each loader spells its way runs once (ADR-0026 37). Cloth Config is `cloth-config` for Fabric and `cloth_config` for NeoForge; with both builds, the client stopped because both registered Cloth's example config (`PLEXUS-COMPAT-110`). The same mod is now recognised by the same ID, the ID as FML spells it, a provided ID, or at least half of its classes in one host jar. The host's build runs, the other build is left out with `PLEXUS-COMPAT-139`, and when the two builds are mostly the same code, the host's build meets the mods that need the left-out one (Better Shulker Boxes keeps running with NeoForge's Cloth Config; next to Forge, FusionFix now runs with Forge's Fusion).
- With NeoForge and Fabric API on the client, Fabric API's freeze of the built-in registries after mod initialization no longer stops the game with `Registry is already frozen` (ADR-0026 38): NeoForge has frozen them by then, so a second freeze leaves out the tag binding for registries already frozen (`poly:builtin_registries_refreeze`). A first freeze is unchanged.
- A Fabric mixin whose injection casts to an interface that another, left-out mixin would have added (or calls a left-out accessor mixin) no longer runs half-applied: the injection is taken out with `PLEXUS-COMPAT-138` before the game starts, instead of a `ClassCastException` in the game (Fabric API's `guiRendererReady` next to NeoForge, ADR-0026 39). A wrap of a constructor call that the host's patch gives other parameters is taken out too, so Mixin no longer drops the other mods' mixins on that class (Iris next to Fabric API). NeoForge's client Mixin audit now fails on code that uses such a missing type.
- NeoForge and Fabric API networking on one connection (ADR-0026 40): Fabric API's payload codec is wired into NeoForge's codec again (a Mixin wrap of a call the host passes more arguments to now runs through a bridge), NeoForge's own channel-registration payloads are written with NeoForge's codec where Fabric API owns the id on the wire, and NeoForge's channel checks leave Fabric payloads to Fabric API. Before, a client with both could not join a world (`Failed to encode packet ... minecraft:register`). A host-parameter bridge now keeps MixinExtras `@Local` and other parameter annotations (Fabric API's loot table event under NeoForge).
- Play-phase networking with NeoForge and Fabric API (ADR-0026 41): a player no longer drops about two seconds after joining with `Unknown addon`. NeoForge's play listener passes custom payloads to its parent class, where vanilla's ignores them, so a NeoForge mod's payload reached Fabric API's configuration-phase handler; a Fabric mixin injection into such a method now keeps to the listeners it sees in vanilla (`PLEXUS-COMPAT-222`). NeoForge's bundle filter no longer drops Fabric payloads sent in a bundle (a bundle of only Fabric payloads closed the connection). The headless join check `corpusFabricNeoForgeJoin` now goes into the play phase and exchanges both loaders' payloads, on 26.2, 26.1.2 and 26.1.
- With NeoForge and Fabric API on the client, rendering in a world no longer stops with `Conflicting default methods` (ADR-0026 42): where NeoForge's patch and a Fabric mod (Fabric API's `FabricBlockStateModel`, EntityCulling) give one game interface two defaults of the same method, the interface keeps NeoForge's, as with Forge (`PLEXUS-COMPAT-223`). The NeoForge Mixin audit now also finds such classes without starting the game.
- A NeoForge mod's Mixin configuration no longer drops whole when one of its targets loaded before Mixin selected it (ADR-0026 43): with Iris and Fabric mods on 26.2, all of Lithium's `lithium.mixins.json` was skipped while Lithium's other mixins ran, and the integrated server stopped with a `ClassCastException` (`BlockEntityGetter`). Only the mixins into such a class are skipped now (`PLEXUS-COMPAT-220`), and the Mixin audit also checks the mod classes the game's transformed code calls.
- New codes: `PLEXUS-COMPAT-220` (a NeoForge mod's mixin whose target loaded before its configuration was selected does not apply, as under NeoForge's own Mixin), `PLEXUS-COMPAT-221` (with Forge mods in the game, NeoForge mods are not loaded; ADR-0026 34 explains why Forge and NeoForge cannot share one game yet), `PLEXUS-COMPAT-222` (information: a Fabric mixin injection keeps to the receivers it has in vanilla where the host's patch makes a subclass's override call it), `PLEXUS-COMPAT-223` (a game interface that the host's patch and a Fabric mod give two defaults of one method keeps the host's; limited when their code differs).

### 바뀐 점

- NeoForge 모드가 Forge 모드처럼 Fabric·Quilt 모드와 한 게임에서 실행됩니다(ADR-0026 30~33). 하나의 Mixin이 모든 로더를 맡고, NeoForge의 FML은 자기 Mixin을 시작하지 않으며, Fabric 모드는 NeoForge의 레지스트리가 열린 채로 초기화됩니다. 실제 모드 묶음으로 게임 테스트 서버와 전용 서버에서(`corpusFabricNeoForge`, `corpusFabricOnNeoForge`, `corpusFabricNeoForgeServer`, `corpusQuiltNeoForge`), 클라이언트는 창 없이(`corpusFabricNeoForgeClientMixins`) 26.2, 26.1.2, 26.1에서 확인했습니다(`docs/COMPATIBILITY.md`). `PLEXUS-COMPAT-216`은 이 조합에서는 NeoForge의 Mixin 시작이 확인한 코드와 다를 때만 나옵니다.
- 호스트 로더의 패치로 멈추는 Fabric mixin을 NeoForge·Forge 옆에서 더 조심스럽게 다룹니다: 멈춘 주입이 설정하는 상태를 읽는 주입도 멈추고, 호스트가 직접 계산한 인자를 바꾸는 mixin은 실행하지 않으며(둘 다 `PLEXUS-COMPAT-138`), Mixin은 필드 초기화를 위임 생성자 호출 바로 뒤에 두고, 넓힌 필드 때문에 NeoForge의 필드-getter coremod가 멈추지 않습니다.
- Fabric용과 호스트 로더용으로 ID를 다르게 쓴 같은 모드는 한 번만 실행됩니다(ADR-0026 37). Cloth Config는 Fabric에서 `cloth-config`, NeoForge에서 `cloth_config`입니다. 두 빌드가 다 실행되면 둘 다 Cloth의 예제 설정을 등록해 클라이언트가 멈췄습니다(`PLEXUS-COMPAT-110`). 이제 다음 중 하나로 같은 모드를 알아봅니다: 같은 ID, FML 표기로 바꾼 ID, 제공 ID, 또는 클래스의 절반 이상이 한 호스트 jar에 있음. 호스트 빌드가 실행되고 다른 빌드는 `PLEXUS-COMPAT-139`로 빠집니다. 두 빌드가 대부분 같은 코드이면, 빠진 빌드가 필요한 모드는 호스트 빌드가 대신 충족합니다(Better Shulker Boxes는 NeoForge의 Cloth Config로 계속 실행되고, Forge 옆에서는 FusionFix가 이제 Forge의 Fusion으로 실행됨).
- 클라이언트에서 NeoForge·Fabric API와 함께일 때, Fabric API가 모드 초기화 뒤 내장 레지스트리를 얼리면서 `Registry is already frozen`으로 멈추던 문제를 고쳤습니다(ADR-0026 38). NeoForge가 그때 이미 얼렸으므로, 두 번째 얼리기에서는 이미 언 레지스트리의 태그 묶기를 건너뜁니다(`poly:builtin_registries_refreeze`). 첫 번째 얼리기는 바뀌지 않습니다.
- 다른 mixin(빠진 것)이 더했을 인터페이스로 바꾸거나 빠진 접근자 mixin을 부르는 Fabric mixin 주입은, 이제 반쯤 적용된 채 실행되지 않습니다. 게임 안의 `ClassCastException` 대신 시작 전에 `PLEXUS-COMPAT-138`로 빠집니다(NeoForge 옆 Fabric API의 `guiRendererReady`, ADR-0026 39). 호스트 패치가 다른 매개변수를 넘기는 생성자 호출을 감싸는 주입도 빠지므로, Mixin이 그 클래스의 다른 모드 mixin을 버리지 않습니다(Fabric API 옆 Iris). NeoForge 클라이언트 Mixin 검사는 이런 빠진 형을 쓰는 코드를 실패로 셉니다.
- NeoForge와 Fabric API의 네트워킹이 한 연결에서 동작합니다(ADR-0026 40). Fabric API의 페이로드 코덱이 다시 NeoForge의 코덱에 붙고(호스트가 인자를 더 넘기는 호출을 감싸는 Mixin은 다리로 실행), Fabric API가 선을 맡은 식별자로 NeoForge가 보내는 자기 등록 페이로드는 NeoForge의 코덱으로 쓰며, NeoForge의 채널 검사는 Fabric 페이로드를 Fabric API에 맡깁니다. 전에는 둘을 함께 쓴 클라이언트가 월드에 들어가지 못했습니다(`Failed to encode packet ... minecraft:register`). 호스트 매개변수 다리가 MixinExtras `@Local` 같은 매개변수 주석을 이제 지킵니다(NeoForge 옆 Fabric API의 전리품 표 이벤트).
- NeoForge·Fabric API와 함께인 놀이 단계 네트워킹(ADR-0026 41): 접속하고 약 2초 뒤 `Unknown addon`으로 끊기던 문제를 고쳤습니다. NeoForge의 놀이 리스너는 사용자 지정 페이로드를 상위 클래스로 넘기는데 바닐라는 무시하므로, NeoForge 모드의 페이로드가 Fabric API의 설정 단계 핸들러에 닿았습니다. 이제 그런 메서드로의 Fabric mixin 주입은 바닐라에서 보는 리스너에서만 실행됩니다(`PLEXUS-COMPAT-222`). NeoForge의 묶음 걸러내기가 묶음으로 보낸 Fabric 페이로드를 더는 빼지 않습니다(Fabric 페이로드만 든 묶음은 연결을 끊었음). 창 없는 접속 검사 `corpusFabricNeoForgeJoin`이 이제 놀이 단계에 들어가 두 로더의 페이로드를 주고받습니다(26.2·26.1.2·26.1).
- 클라이언트에서 NeoForge·Fabric API와 함께일 때 월드에서 그리다가 `Conflicting default methods`로 멈추던 문제를 고쳤습니다(ADR-0026 42). NeoForge의 패치와 Fabric 모드(Fabric API의 `FabricBlockStateModel`, EntityCulling)가 한 게임 인터페이스에 같은 메서드의 default를 둘 주면, Forge 때처럼 NeoForge 것을 씁니다(`PLEXUS-COMPAT-223`). NeoForge Mixin 감사가 이런 클래스도 게임을 실행하지 않고 찾습니다.
- NeoForge 모드의 Mixin 설정이, Mixin이 그 설정을 고르기 전에 대상 하나가 로드되었다고 통째로 빠지지 않습니다(ADR-0026 43). 26.2에서 Iris·Fabric 모드와 함께일 때 Lithium의 `lithium.mixins.json` 전체가 빠지고 Lithium의 다른 mixin만 실행되어, 통합 서버가 `ClassCastException`(`BlockEntityGetter`)으로 멈췄습니다. 이제 그런 클래스로의 mixin만 빠지고(`PLEXUS-COMPAT-220`), Mixin 감사가 게임의 변환된 코드가 부르는 모드 클래스도 확인합니다.
- 새 코드: `PLEXUS-COMPAT-220`(설정이 선택되기 전에 대상 클래스가 로드된 NeoForge 모드의 mixin은 NeoForge 자신의 Mixin에서처럼 적용되지 않음), `PLEXUS-COMPAT-221`(Forge 모드가 함께 있으면 NeoForge 모드를 로드하지 않음; Forge와 NeoForge가 아직 한 게임을 나눌 수 없는 이유는 ADR-0026 34번), `PLEXUS-COMPAT-222`(정보: 호스트의 패치가 하위 클래스의 재정의에서 부르게 만든 메서드로의 Fabric mixin 주입은 바닐라에서와 같은 수신 객체에서만 실행), `PLEXUS-COMPAT-223`(호스트의 패치와 Fabric 모드가 같은 메서드의 default를 둘 준 게임 인터페이스는 호스트 것을 씀; 코드가 다르면 limited).

## 1.0.0 — 2026-10-24

### Highlights

- Poly Mod Loader 1.0.0, the first stable release: Fabric, Forge, NeoForge and Quilt mods are all fully supported on Minecraft 26.1, 26.1.2 and 26.2, each checked with popular real mods on the client, the game test server, the dedicated server and installed profiles.
- NeoForge mods now run by default with NeoForge's own loader, no option needed; the files NeoForge needs are downloaded on the first start.
- Fabric, Forge and Quilt mods can be mixed in one game. NeoForge mods do not run in the same game as Fabric or Quilt mods yet: they are left out with the reason (`PLEXUS-COMPAT-216`).
- For mod developers: a Poly Mod that declares `"poly": ">=0.1.0-alpha <0.2.0"` does not load on 1.0.0, because that range ends below 1.0.0. Declare `">=1.0.0 <2.0.0"`, as the mod template, the examples and the SDK documentation now do.

### 주요 변경

- 첫 정식 버전 Poly 모드 로더 1.0.0: Minecraft 26.1, 26.1.2, 26.2에서 Fabric, Forge, NeoForge, Quilt 모드를 모두 완전히 지원합니다. 로더마다 실제 인기 모드로 클라이언트, 게임 테스트 서버, 전용 서버, 설치한 프로필에서 확인했습니다.
- 이제 NeoForge 모드는 옵션 없이 기본으로 NeoForge 자신의 로더로 실행됩니다. NeoForge에 필요한 파일은 처음 시작할 때 받습니다.
- Fabric, Forge, Quilt 모드는 한 게임에 섞어 쓸 수 있습니다. NeoForge 모드는 아직 Fabric·Quilt 모드와 한 게임에서 실행되지 않으며, 이때는 이유와 함께 빠집니다(`PLEXUS-COMPAT-216`).
- 모드 개발자 안내: `"poly": ">=0.1.0-alpha <0.2.0"`을 선언한 Poly 모드는 1.0.0에서 로드되지 않습니다. 이 범위가 1.0.0 아래에서 끝나기 때문입니다. 모드 템플릿, 예제, SDK 문서처럼 `">=1.0.0 <2.0.0"`으로 바꿔 주세요.


### NeoForge (ADR-0026, adopted)

- NeoForge mods are fully supported on Minecraft 26.1, 26.1.2 and 26.2 (`docs/COMPATIBILITY.md` "NeoForge 완전 지원 점검"): the real-mod corpus's NeoForge mods play a saved world on the client, save it and quit (`corpusNeoForgeClient`: 54 mods on 26.2, 55 on 26.1.2, 36 on 26.1), run on the game test server and the dedicated server, and the installed launcher profile and server run them. Not supported yet: NeoForge mods in the same game as Fabric or Quilt mods (`PLEXUS-COMPAT-216`).
- NeoForge mods run by default with NeoForge's own loader (FML 11) on Minecraft 26.1 (NeoForge 26.1.0.19-beta), 26.1.1 (26.1.1.15-beta), 26.1.2 (26.1.2.122) and 26.2 (26.2.0.93). NeoForge has only beta builds for 26.1 and 26.1.1; Poly Mod Loader uses the last one. `-Dpoly.neoforge=off` keeps the old behaviour (NeoForge mods diagnosed and left out).
- The real-mod corpus's NeoForge mods run on the game test server (`corpusNeoForge`) and start the dedicated server up to the EULA check (`corpusNeoForgeServer`) on 26.1, 26.1.2 and 26.2, with the same game layer as NeoForge's own installation. Mods that stop a NeoForge server under NeoForge's own launcher too (Sodium and the mods that use its classes, ImmediatelyFast's 26.2 build, Zoomify; on 26.1 three builds for later NeoForge releases) are left out of the server runs; each was checked against NeoForge's own server.
- An installed server runs NeoForge mods from `mods/` on the game test server and the dedicated server (`serverInstallTest`); the launch jar's Java agent opens `java.lang.invoke` to NeoForge's loader.
- A NeoForge server now has the libraries NeoForge's own server class path has (LWJGL's core and tinyfd on 26.1.x, tinyfd on 26.2), so ImmediatelyFast's 26.1 build starts on a server as under NeoForge.
- NeoForge's `ModList.getModFileById` and `isLoaded` answer for Poly Mods too (ADR-0025); new code `PLEXUS-COMPAT-218` when NeoForge's `ModList` is not the checked code.
- The log line is now `Loaded mods per loader: N Poly, N Fabric, N Quilt, N Forge, N NeoForge`, and the title screen has a "NeoForge mods" line (English and Korean), drawn above NeoForge's own branding. The lines are added to the list NeoForge's branding is drawn from (`BrandingControl.getBrandings`), so mods that draw the title screen's branding themselves, such as FancyMenu, show them too. `PLEXUS-COMPAT-219` is retired before any release used it.
- Sodium's NeoForge jar (an FML library with an early service, the mod nested in it) now loads as under NeoForge: FML loads it as an early service and the nested mod from its JarJar, also for mods outside the mods folder. Before, FML saw it as a library only, and Iris, Sodium Extra and Reese's Sodium Options found Sodium missing on the client. Regression scenario `neoForgeEarlyService`.
- A NeoForge launch could hang while mods were constructed in parallel: the game class loader asked FML's plugin class loader under its own class loading lock, while that loader asked the game class loader under its lock. The game class loader now asks its parent and fallbacks without holding its lock.
- The NeoForge requirements check (`PLEXUS-COMPAT-217`) takes nested jars from JarJar's `META-INF/jarjar/metadata.json`, as FML does, so Lambda Dynamic Lights' nested API (in `META-INF/jars/`) counts as installed.
- When no Fabric or Quilt mod runs (NeoForge or Forge mods only, or only Poly Mods), game and mod code no longer see Fabric Loader's and Quilt Loader's API, which Poly Mod Loader carries for its bridges; under NeoForge and Forge they are not there either. Yumi, in Lambda Dynamic Lights, took the NeoForge client for a Fabric one, could not find Lambda Dynamic Lights' default configuration, and the client stopped while starting (ADR-0026, decision 27). New test mod `neoforge-environment-probe`, which `corpusNeoForge` uses to make the same lookup headless.
- Build: the 26.1 NeoForge client runs leave out Lambda Dynamic Lights 4.11.2+26.1.2, whose client code needs a NeoForge class that NeoForge 26.1.0.19-beta does not have (real NeoForge stops there too); it still runs on the 26.1 server.
- NeoForge mods still do not run together with Fabric or Quilt mods (`PLEXUS-COMPAT-216`); ADR-0026 gives the reasons.
- New tasks: `neoForgeWorldTest` (every supported version), `corpusNeoForgeServer`, `startupBenchmarkNeoForge`, `tickBenchmarkNeoForge`, and the window tasks `neoForgeClient`, `corpusNeoForgeClient`, `launcherProfileNeoForgeTest`. New test mod `neoforge-client-session`. `corpusNeoForgeRun` is replaced by `corpusNeoForge`.

## 0.2.0-beta.3 — 2026-10-24

### Highlights

- Quilt mods are fully supported on Minecraft 26.1, 26.1.2 and 26.2: checked with every Quilt-only build on Modrinth for each version on the client, the game test server and the dedicated server, also together with Forge mods, and compared with real Quilt Loader; an installed server and launcher profile run a Quilt mod too. Mods that need Quilt Standard Libraries (QSL), which has no release for 26.x, are left out with the reason.
- A Fabric or Quilt mod whose Mixin the Mixin library itself refuses is now left out before the game starts with the reason (`PLEXUS-COMPAT-140`), instead of keeping the client from joining a world.
- Minecraft 1.21.11 is an **experimental** version for development: its modules build and its dedicated server boots through Poly Mod Loader on a game jar remapped to Mojang names (ADR-0019 PoC). It is **not supported**: the installer, the SDK and the website do not offer it.

### 주요 변경

- Minecraft 26.1, 26.1.2, 26.2에서 Quilt 모드를 완전히 지원합니다. 버전마다 Modrinth의 Quilt 전용 빌드 전체로 클라이언트, 게임 테스트 서버, 전용 서버에서 확인했고, Forge 모드와 함께 넣은 경우와 실제 Quilt Loader의 결과도 비교했습니다. 설치한 서버와 런처 프로필에서도 Quilt 모드를 실행했습니다. 26.x 판이 없는 Quilt 표준 라이브러리(QSL)가 필요한 모드는 이유와 함께 빠집니다.
- Mixin 라이브러리 자신이 거부하는 Mixin을 가진 Fabric·Quilt 모드는 이제 게임 시작 전에 이유와 함께 빠집니다(`PLEXUS-COMPAT-140`). 전에는 클라이언트가 월드에 들어가지 못했습니다.
- Minecraft 1.21.11은 개발용 **실험** 버전입니다. 모듈이 빌드되고, Mojang 이름으로 다시 매핑한 게임 jar로 전용 서버가 Poly 모드 로더를 거쳐 시작됩니다(ADR-0019 PoC). **지원 버전이 아닙니다.** 설치 프로그램·SDK·웹사이트에 나오지 않습니다.

### Quilt (full support checks, ADR-0027)

- A Fabric jar built for Quilt that requires `quilt_loader` now loads, as under Quilt Loader (Better Shulker Boxes, F34, InvSearch Storage Indexer, MTA NYC Subway Signs). `breaks` and `conflicts` on `quilt_loader` in `fabric.mod.json` are ignored, and `FabricLoader.isModLoaded("quilt_loader")` stays `false`.
- `PLEXUS-COMPAT-124` no longer names nested mods that are left out only because they are for the other side (`108`, `305`), such as Fabric API's client modules inside Simple Voice Chat on a dedicated server. Fabric Loader and Quilt Loader leave them out there too.
- With mods of another loader installed, a class path jar that holds no classes and only a `Class-Path` (Gradle's way to start a JVM with a long class path on Windows) now stands for its entries. Before, the game class loader followed it to the vanilla game jar, so with MinecraftForge FML found the vanilla game instead of Forge's patched one.
- New `PLEXUS-COMPAT-140`: a Fabric or Quilt mod whose mixin has an injection point `target` that Mixin itself refuses is left out before the game starts when its Mixin configuration is required (a warning otherwise). Before, the target class failed to load in the game; Even Better Moon and Sun kept the client from ever joining a world.
- Build: `mixinAuditQuiltClient` and `mixinAuditQuiltServer` apply every mixin of the Quilt corpus to its targets without starting the game (test mod `fabric-mixin-audit`); NeoFullbright 1.0+mc26.2, whose mixin Mixin refuses on the client under every loader, is left out of the client runs.
- Build: client checks (`corpusQuiltClient` and the other `ClientWorldReloadTask` runs) start Java with an argument file, so a long mod list no longer exceeds Windows' command line limit.
- Build: `modCorpusQuilt` (every Quilt-only build on Modrinth for the version), `corpusQuilt`, `corpusQuiltServer`, `corpusQuiltForge`, `corpusAssessmentQuilt`, `corpusQuiltClient` (window), `quiltLoaderReference` (real Quilt Loader on the vanilla server), `startupBenchmarkQuilt`, `tickBenchmarkQuilt`; `serverInstallTest` and `launcherProfileTest` run a Quilt mod too.




### Older Minecraft versions (ADR-0019)

- `remapMinecraft -Pminecraft=<version> [-Pside=server]` remaps an obfuscated client or server jar with Mojang's mappings (ASM, hierarchy-aware, lambdas included), computes stack map frames again, and self-checks it: no default-package class left, no duplicate member, every reference to a game class resolves, every class links on Java 25. All eleven versions from 1.14.4 to 1.21.11 pass. Mappings and remapped jars stay in the Gradle cache.
- For a version with official mappings the build compiles and runs against the remapped jar (`RemappedGameJar`).
- `gradle/minecraft-versions.properties` has an `experimental` list (`newMinecraftVersion -Pexperimental=true`): modules that build and run with `-PpolyMinecraft`, left out of the installer, the SDK and the website.
- `poly-version-adapter-v1_21_11` and `poly-game-v1_21_11`, copied from 26.1 with 57 compile fixes and retargeted rules (`Gui.render`, `GlRenderPass.setPipeline`, `GameRenderer.getFov`, `Player.interactOn` without a click location, and others; see `docs/plans/MINECRAFT_1_21.md`). `BuiltInRulesTest` passes against the remapped jar.
- Commands and results: `serverBootSmokeTest -PpolyMinecraft=1.21.11` passes on Java 25 with no added JVM option. `worldCreateSaveTest -PpolyMinecraft=1.21.11` fails: the example mod `native_showcase` ships a 26.x dimension type that 1.21.11 cannot read; without that one attribute the world, the game test and the save passed. The client was not started. Fabric mods are not blocked yet on 1.21.11.

## 0.2.0-beta.2 — 2026-10-24

### Highlights

- Quilt mods (experimental, Minecraft 26.2): Poly Mod Loader now reads `quilt.mod.json` with Quilt Loader's rules and runs Quilt mods with the Quilt Loader API, their Mixins and access wideners, next to Fabric mods and Poly Mods. Checked with Simple Voice Chat's Quilt build. Mods that need Quilt Standard Libraries (QSL) are left out with the reason, because QSL has no release for Minecraft 26.x.
- NeoForge preview (still experimental and off by default): a NeoForge mod that NeoForge would refuse is now left out with the reason instead of stopping the launch, and more real mods run, such as mods that need Kotlin for Forge or YACL, and Lithium.
- The title screen and the log count Quilt mods on their own line.

### 주요 변경

- Quilt 모드(실험, Minecraft 26.2): 이제 `quilt.mod.json`을 Quilt Loader 규칙대로 읽고, Quilt 모드를 Quilt Loader API, Mixin, access widener와 함께 Fabric 모드·Poly 모드 옆에서 실행합니다. Simple Voice Chat의 Quilt 빌드로 확인했습니다. Quilt 표준 라이브러리(QSL)가 필요한 모드는 이유와 함께 빠집니다. QSL은 Minecraft 26.x 판이 없기 때문입니다.
- NeoForge 미리보기(여전히 실험이고 기본값은 꺼짐): NeoForge가 거부할 NeoForge 모드는 실행 전체를 멈추는 대신 이유와 함께 빠집니다. Kotlin for Forge나 YACL이 필요한 모드, Lithium 같은 실제 모드가 더 실행됩니다.
- 타이틀 화면과 로그에 Quilt 모드 수가 따로 표시됩니다.

### Quilt (ADR-0027)

- `quilt.mod.json` is read as Quilt Loader 0.31 reads it (`QuiltModJsonReader`): a bare version such as `1.0.0` means `^1.0.0`, `optional` dependencies are checked only when that mod is installed, `any`/`all` groups and `unless`, `provides` with versions, `breaks`. Nested mods in `quilt_loader.jars` load like Fabric nested jars; a nested mod with `load_type` `if_required` that no loaded mod requires is left out (`PLEXUS-COMPAT-307`), as under Quilt Loader.
- The Quilt Loader API (`org.quiltmc.loader.api`, from Quilt Loader 0.31.0-beta.4) is packed into the Fabric bridge jar, with Poly's own `QuiltLoaderImpl`, `GameProvider` and `DefaultLanguageAdapter`. `QuiltLoader` sees every loaded mod of every loader as a `ModContainer`. Quilt Loader internals that are not packed are blocked by the link check (`PLEXUS-COMPAT-111`).
- Entrypoints `pre_launch` (before every `preLaunch`), `main`, `client` and `server` run; Fabric and Quilt mods share one entrypoint store. QSL's `init`, `client_init` and `server_init` are not run (`303`), as under Quilt Loader without QSL.
- Quilt mods' Mixin configurations join the one Mixin (compatibility level 0.10.0), every `access_widener` entry applies, and `@ClientOnly`, `@DedicatedServerOnly` and `@Requires` strip Quilt mods' classes as Quilt Loader does.
- A jar with both `fabric.mod.json` and `quilt.mod.json` runs as a Fabric mod (`310`), so jars that already ran keep running.
- New codes `PLEXUS-COMPAT-300`–`310`: invalid `quilt.mod.json` (300), loader plugins (301), language adapters (302), QSL entrypoints (303), other entrypoints (304), environment (305), the modifiable file system overlay (306), unused nested mods (307), QSL or Quilted Fabric API dependencies (308, with `114`), fields with no effect (309), jars with both metadata files (310).
- Forge's mod list shows a Quilt mod's name from `quilt.mod.json`. The log line is now `Loaded mods per loader: N Poly, N Fabric, N Quilt, N Forge`, and the title screen has a "Quilt mods" line (English and Korean).
- Quilt Loader's licence (Apache-2.0) is in `THIRD_PARTY_NOTICES.md`.

### NeoForge (experimental, `-Dpoly.neoforge=on`)

- A NeoForge mod that FML 11 would refuse is left out before FML starts, with the mods that need it (`PLEXUS-COMPAT-217`): the `javafml` loader version, a missing or left-out required mod, a version outside a declared range, an installed incompatible mod.
- Jars with `neoforge.mods.toml` besides `fabric.mod.json` (Collective, Iris, Zoomify) go to NeoForge when NeoForge runs, as NeoForge reads only its own metadata.
- The game class loader falls back to FML's plugin libraries last, as FML's class loader does (Kotlin for Forge's standard library, YACL's nested libraries), and classes that FML's class processors generate (Mixin's for Lithium) are defined.
- Other loaders' mod lists include the mods FML runs.

## 0.2.0-beta.1 — 2026-10-24

### Highlights

- Beta: MinecraftForge mods are fully supported on Minecraft 26.1, 26.1.2 and 26.2, checked with real popular Forge mods on the client, the game test server, the dedicated server and installed profiles.
- NeoForge preview (experimental, off by default): with `-Dpoly.neoforge=on`, Poly Mod Loader runs NeoForge's own loader (NeoForge 26.2.0.93) and loads NeoForge mods with it. Without it, NeoForge mods are left out as before.

### 주요 변경

- 베타: Minecraft 26.1, 26.1.2, 26.2에서 MinecraftForge 모드를 완전히 지원합니다. 실제 인기 Forge 모드로 클라이언트, 게임 테스트 서버, 전용 서버, 설치한 프로필에서 확인했습니다.
- NeoForge 미리보기(실험, 기본값은 꺼짐): `-Dpoly.neoforge=on`을 주면 Poly 모드 로더가 NeoForge 자신의 로더(NeoForge 26.2.0.93)를 실행해 NeoForge 모드를 로드합니다. 켜지 않으면 지금처럼 NeoForge 모드는 빠집니다.

### Mod SDK repository

- The mod plugin's SDK repository (`PolyModPlugin.SDK_REPOSITORY_URL`), the mod template and the Crystal Garden example use `https://www.polymc.net/maven/`.

### NeoForge on Poly Mod Loader, experimental (ADR-0026, N0-N3)

- The game jar with NeoForge's patches is built on the player's PC from the installer's `NFPATCHBUNDLE001` bundle (`NeoForgePatchBundle`); for NeoForge 26.2.0.93 and 26.1.2.122, client and server, every file is byte-identical to what NeoForge's installer makes.
- With `-Dpoly.neoforge=on` and NeoForge mods, `NeoForgeGameHost` downloads NeoForge's files (pinned installer SHA-1, `neoforge-releases.properties`), defines NeoForge's loader libraries as modules of the game class loader and runs FML's own `FMLLoader.create`. Two checked calls of `FMLLoader` are replaced (`NeoForgeLoaderPatch`): the game class loader defines FML's game layer, and FML loads the NeoForge mods Poly Mod Loader found instead of scanning the mods folder. FML's class processors (access transformers, enum extension, Mixin) run in the bridge stage.
- Poly Mod Loader's Java agent now also opens `java.lang.invoke` to NeoForge's modules, as NeoForge's own launcher profile does with `--add-opens` (`JdkModuleAccess`).
- On a dedicated server, NeoForge, a NeoForge test mod and a Poly Mod start up to the EULA check. Not yet: NeoForge with Fabric mods (NeoForge's mods are left out then), the client, 26.1, NeoForge's own game test server (it does not start Mojang's test under NeoForge's own launcher either).
- New codes: `PLEXUS-COMPAT-215` (NeoForge's `FMLLoader` is not the checked code; the launch stops), `PLEXUS-COMPAT-216` (NeoForge cannot run in this launch; its mods are left out).

## 0.1.0-alpha.18 — 2026-10-23

### Highlights

- Forge, Fabric and Poly mods see each other: Forge mods find Fabric and Poly mods through FML's `ModList`, Fabric mods find Forge mods through `FabricLoader`, and Poly Mods find every loader's mods through the new `ModContext.mods()`. Physics Mod (Forge) with Sodium (Fabric) now draws block debris and ragdolls.
- With Fabric API and Forge together, crafting works again (it failed on every crafting remainder), Fabric data behind resource conditions no longer stops the data pack from loading, and Fabric's block breaking events fire.
- The title screen shows how many mods each loader loaded, in the bottom-left corner above the game version: "Poly mods: 2", "Fabric mods: 14", "Forge mods: 3", in the game's language (English and Korean so far). With Forge mods, the lines go above Forge's own branding lines.
- With Forge, more of Fabric API works: its networking and recipe APIs' server connection access, tag files that remove entries with `fabric:remove` (next to Forge's own `remove`), and the data generation advancement builder. Fabric API's default attribute changes (`FabricDefaultAttributeRegistry.MODIFY`) still do not work with Forge, and now say why instead of crashing with a `ClassCastException`.
- Forge and Fabric mods together now also run on Minecraft 26.1 in our tests, and the 26.1 Forge client and a server installed for 26.1.2 run too.

### 주요 변경

- Forge·Fabric·Poly 모드가 서로를 봅니다. Forge 모드는 FML `ModList`로 Fabric·Poly 모드를, Fabric 모드는 `FabricLoader`로 Forge 모드를, Poly 모드는 새 `ModContext.mods()`로 모든 로더의 모드를 확인합니다. 그래서 Physics Mod(Forge)와 Sodium(Fabric)을 함께 넣어도 블록 파편과 래그돌이 제대로 나옵니다.
- Fabric API와 Forge를 함께 넣으면 조합이 다시 됩니다(남는 아이템마다 실패했음). 리소스 조건 뒤의 Fabric 데이터가 더는 데이터 팩 로딩을 멈추지 않고, Fabric의 블록 부수기 이벤트가 실행됩니다.
- 타이틀 화면 왼쪽 아래, 게임 버전 위에 로더별로 로드한 모드 수가 나옵니다("Poly 모드: 2개", "Fabric 모드: 14개", "Forge 모드: 3개"). 게임 언어를 따르며 지금은 영어와 한국어가 있습니다. Forge 모드가 있으면 Forge의 브랜딩 줄 위에 나옵니다.
- Forge와 함께 쓸 때 Fabric API가 더 많이 동작합니다. 네트워킹·레시피 API의 서버 연결 접근, `fabric:remove`로 항목을 빼는 태그 파일(Forge의 `remove`와 함께), 데이터 생성의 발전 과제 빌더가 됩니다. Fabric API의 기본 속성 변경(`FabricDefaultAttributeRegistry.MODIFY`)은 Forge와 함께 여전히 동작하지 않지만, 이제 `ClassCastException`으로 멈추지 않고 이유를 알려 줍니다.
- 시험에서 Minecraft 26.1에서도 Forge와 Fabric 모드가 함께 실행되고, 26.1 Forge 클라이언트와 26.1.2용으로 설치한 서버도 실행됩니다.

### Forge and Fabric on 26.1, the 26.1 Forge client and installed server (2026-10-23, Forge full support B2, B6)

- Fixed: with Fabric mods, a Forge mod whose classes carry Fabric's `@Environment(CLIENT)` (a mod built from code shared with its Fabric build, such as No Chat Reports for Forge) stopped the server with "Cannot load class ... in environment type SERVER". Fabric's environment stripping now leaves the classes of the mods Forge runs alone, as Forge ignores those annotations. `corpusFabricForge` now passes on 26.1 too
- Known side effect of ADR-0025: Balm for Forge now sees the Fabric mod `fabric-permissions-api-v0` and tries its Fabric integration class, which its Forge build does not have; Balm logs the error and goes on
- `corpusForgeClient` passes on 26.1 (Forge 62.0.9): the saved world opens, 200 ticks, save and quit. Cherished Worlds 16.0.1+26.1.2 is left out of the corpus runs: Forge's own EventBus refuses its single-listener class, so real Forge fails the same way
- `serverInstallTest -PserverInstallMinecraft=<version>` installs and starts any supported version; on 26.1.2 Forge 64.1.5 runs on the game test server and the dedicated server. Its first phase no longer mistakes the mod counts line ("0 Forge") for Forge running

### Fabric mixins that meet members Forge's patch added or changed (2026-10-23, ADR-0021 G8)

- Four Fabric API mixins were dropped whole with Forge (`PLEXUS-COMPAT-138` "does not apply to the game"), because Forge's patch adds or changes a member the mixin also adds or uses. The target class then did not implement the mixin's interface, so Fabric code casting to it would have thrown `ClassCastException`. Mixin also skips every other mixin of a class once one fails, so fabric-recipe-api-v1's accessor on the same class went with it, without a message. Each case was checked with `javap` on Forge 26.2-65.1.5's patched classes and Fabric API 0.161.0
- New rules, decided before Mixin starts by comparing the vanilla and the patched class (`HostAddedMembers`, `HostRenamedLocals`, unit tests in `HostPatchAdjustmentsTest`):
  - An `@Accessor` or `@Invoker` whose method the patch added as a public method with exactly the accessor's code: Mixin does not generate it and the patched method serves it (`ServerCommonPacketListenerImpl.getConnection()` returns field `connection`, for fabric-networking-api-v1 and fabric-recipe-api-v1). The same method added with other code leaves the mixin out when its configuration requires `@Overwrite`; otherwise Mixin replaces the patched method, as before, and that is now reported (`PLEXUS-COMPAT-213`; architectury's `LiquidBlockAccessor.getFluid()` replaces Forge's `LiquidBlock.getFluid()`, which Forge's supplier-built liquid blocks need)
  - A method a mixin adds that the patch also added with the same instructions stays the patched class's (`Advancement$Builder.save(Consumer, Identifier)`, fabric-data-generation-api-v1). With other code, the mixin's method gets its own name (`poly$<mixin>$<name>`) and the calls in the same mod's mixins follow it (`TagFile.remove()`: Forge's list from `"remove"`, Fabric's from `"fabric:remove"`; fabric-tag-api-v1's `TagLoaderMixin` now reads Fabric's). Other code calling that name, also through Fabric's `FabricTagFile` interface, reaches Forge's method (`PLEXUS-COMPAT-213`)
  - An `@Accessor` of a field whose type the patch changed (`AttributeSupplier$Builder.builder`, `ImmutableMap.Builder` in vanilla, `Map` with Forge): no accessor of the old type can exist. The rest of the mixin applies, so the cast works, and calling the accessor throws `PLEXUS-COMPAT-214`, which names the field and both types. `FabricDefaultAttributeRegistry.MODIFY` uses it and does not work with Forge; `FabricDefaultAttributeRegistry.register` does not use it
  - A MixinExtras `@Local(name = ...)` whose local the patch renamed, in the same slot and with a type the parameter accepts, captures it under the patched name and type. Forge renames `SequencedSet values` to `LinkedHashSet builder` in `TagLoader.tryBuildTag`, where fabric-tag-api-v1 removes entries; Mixin finds a local by name only with the parameter's exact type, and under Forge every injector is optional, so that removal silently did not run. A local no single local replaces is reported (`PLEXUS-COMPAT-138`), unless the injection is already reported as not running
- New test mod `fabric-host-patch-probe` in `corpusFabricForge`: it casts a server packet listener to Fabric's networking accessor and calls it, loads a tag with Forge's `remove` and Fabric's `fabric:remove` (only `minecraft:stone` of stone, dirt and sand stays), calls the attribute builder accessor, and checks the advancement builder. The scenario's mod count is now 91
- `corpusFabricForge` (26.2): `PLEXUS-COMPAT-138` lines 33 → 30; whole-mixin failures 4 → 0. The 30 left are injections whose call or field Forge's patch moved or removed (29) and the attribute builder accessor above
- New codes: `PLEXUS-COMPAT-212` (a Fabric mixin adjusted to the patched class and working as written; logged at INFO), `PLEXUS-COMPAT-213` (a Fabric mixin method and a patched method share a name and descriptor with other code: renamed, or replaced by Mixin), `PLEXUS-COMPAT-214` (a Fabric accessor that cannot work on the patched game was called)

### Fabric API under Forge: block breaking events, resource conditions, crafting (2026-10-23, ADR-0021 G8)

- Crafting failed with Fabric API and Forge together: every call of `ItemStack.getCraftingRemainder()` (the crafting grid, furnace fuel, brewing) threw `IncompatibleClassChangeError: Conflicting default methods`, because Fabric API's `FabricItemStack` and Forge's `IForgeItemStack` both give `ItemStack` that default method (and `FabricItem`/`IForgeItem` give `Item` `getCraftingRemainder(ItemStack)`). Before Mixin starts, a Fabric mixin that adds such an interface now gets a method that calls the host's default; both defaults do the vanilla thing, and an item that overrides the method (Fabric or Forge) still wins. Reported with `PLEXUS-COMPAT-138`
- A data file behind a Fabric resource condition that is not met (`fabric:load_conditions`) stopped the whole data pack from loading under Forge ("Failed to load vanilla datapack", `ClassCastException`): Forge's patch reordered the parameters of `SimpleJsonResourceReloadListener.lambda$scanDirectory$0`, so Fabric API's `skipData` was taken out and its skip marker became a recipe. An `@Inject` whose target's parameters the patch reordered (each type once) now gets the same bridge as one whose target only gained parameters
- Fabric API's `PlayerBlockBreakEvents` BEFORE, AFTER and CANCELED now fire under Forge (survival and creative, with the block entity). Forge's patch moves `Block.playerWillDestroy` and `Block.destroy` from `ServerPlayerGameMode.destroyBlock` into its new `removeBlock(BlockPos, boolean)`. The Forge bridge now says how each moved point stands (`InjectionPointReplacement.Placement`): BEFORE runs at the first call after the same permission checks (`ServerPlayer.preventsBlockDrops()`), and AFTER runs after each `removeBlock` call that removed the block, through a generated MixinExtras `@WrapOperation` (`AFTER_TRUE_RESULT`). The Fabric bridge checks that the patched classes have that shape before it moves anything (26.2-65.1.5 and 26.1-62.0.9 checked)
- An injector bound to the call itself (`@Redirect`, `@WrapOperation` and the like) now moves to a host's replacement only when that call has the same owner and descriptor
- New check scenarios `fabricApiGameTest` and `forgeFabricApiGameTest` (part of `compatibilityCorpus`, 26.2): the test mod `fabric-api-events` uses real Fabric API from the corpus, with the same 15 expected lines without and with Forge
- `corpusFabricForge`: injections that do not run under Forge (`PLEXUS-COMPAT-138`) went from 28 to 25; still out are Fabric API's fluid hooks, sleep events, `UseItemOnBlock` wrap in `ItemStack.useOn`, the enchanting table check, and some Lithium, Architectury and Balm points (see `docs/COMPATIBILITY.md`)

### Mod counts per loader on the title screen (2026-10-23)

- Counting rule: every mod a loader actually loads counts once by mod ID, whether the player installed it or an installed mod bundled it (nested jars); blocked mods and mods left out do not count, nor do Poly Mod Loader itself, `minecraft`, `java`, `fabricloader` and `forge`. Forge mods are the mods FML loads when Forge runs the game. A loader with no mods has no line. The log says `Loaded mods per loader: N Poly, N Fabric, N Forge` at startup
- Without Forge, the new optional rule `poly:client_title_mod_counts` redirects the title screen's one call that draws the version text (`RedirectCall`); the hook draws that line and the counts above it, with the same font, position and fade. Checked with `javap` on 26.1, 26.1.1, 26.1.2 and 26.2
- With Forge, whose patch draws its branding instead of the version text, the Forge bridge's rule `poly:client_title_mod_counts_forge` redirects Forge's `BrandingControl.forEachLine` call and adds the lines above Forge's (checked on the patched clients of all four pinned Forge releases). Host loaders can now declare Poly Mod Loader rules for their patched game (`GameHost.transformRules`, ADR-0021)
- The texts are translation keys (`poly.title.mod_count.poly`, `.fabric`, `.forge`) in Poly Mod Loader's own `assets/poly/lang/en_us.json` and `ko_kr.json`; a resource pack can replace them, and a language without a file shows English
- When Forge's patch replaced the target of one of Poly Mod Loader's optional rules (`poly:server_brand`, `poly:client_title_mod_counts`), the log now says so at INFO instead of a "Rejected transformation" warning
- `fabric-client-session` (a test mod) now leaves the world with "Save and Quit to Title" and stays on the title screen for 2 seconds before it stops the client, so `forgeClient` and the corpus client runs also draw the title screen
- New error code `PLEXUS-COMPAT-210`: Forge's `BrandingControl.forEachLine` cannot be reached from the title screen (a damaged Forge installation)

### Forge mods left out for their Mixin configurations: checked against real Forge (2026-10-23, B5)

- Real Forge 62.0.9 (Minecraft 26.1, Mixin 0.8.7) stops before Minecraft starts with each of the three 26.1 corpus mods that Poly Mod Loader leaves out for a Mixin configuration (`PLEXUS-COMPAT-209`): Balm 26.1.0.6 (its nested kuma-api names `kuma_api.api.mixins.json`, which no jar has) and Boatiview 0.0.9 and No Chat Reports 2.19.0 (`compatibilityLevel` `JAVA_25`, unknown to Mixin 0.8.7). Mixin throws `MixinInitialisationError`, an `Error` its own `catch (Exception)` does not stop. Leaving these mods out stays as it is
- The check now reads the configurations as Mixin does: only `MixinConfigs` names ending in `.json` (Mixin ignores the others, so a missing one no longer leaves a mod out, and one Mixin serving Forge and Fabric mods no longer tries to read it), the level trimmed and upper-case (`java_21` is known), and the levels in nested jars as well as the mod's own
- `corpusForge`: 26.1 20 of 38 Forge mod files meet their requirements, 26.2 30 of 38, as before

### Forge and Fabric mods see each other (2026-10-23, ADR-0025)

- Player report: with Physics Mod (Forge) and Sodium (Fabric) installed together, block debris and ragdolls were drawn wrongly or not at all. Physics Mod asks Forge's mod list whether Sodium is installed (`ModList.getModFileById("sodium") != null`); Forge's list did not know Fabric mods, so Physics Mod took its vanilla render path while Sodium had replaced it. The other way round, Fabric mods' `FabricLoader.isModLoaded` did not see Forge mods either
- Forge's `ModList.getModFileById` and `ModList.isLoaded` now also answer for the Fabric mods and Poly Mods in the same game (their own and `provides` IDs), with a mod file that has the mod's ID, name, version and jar. Forge's own answer comes first, so a Forge mod keeps its ID. `getModContainerById` stays empty for them: they are not in Forge's mod lifecycle
- Fabric mods now see the Forge mods in the same game (`isModLoaded`, `getModContainer`, type `minecraftforge`), without resource roots, since Forge already loads their resources
- Poly Mods can now see the mods of every loader too: the new `ModContext.mods()` (`LoadedMods`, PREVIEW) answers `isLoaded`, `find` (ID, version, name, loader `poly`/`fabric`/`minecraftforge`, provided IDs) and `all()`. Before, a Poly Mod could only declare dependencies on other loaders' mods, not ask whether an optional one is there. The site's Operations page shows how
- Checked with screenshots (`physicsProbeSodiumClient`, 26.2): with Sodium, Physics Mod now breaks the block into debris and the killed zombie falls as a ragdoll, as with Physics Mod alone
- The change to Forge's `ModList` is made only when its code is exactly what Poly Mod Loader checked (Forge 26.2-65.1.5 and 26.1-62.0.9); otherwise the launch goes on without it and says so (`PLEXUS-COMPAT-211`)
- A mod that switches on an optional integration because it now sees another loader's mod may meet new problems in that integration; report them with the log

## 0.1.0-alpha.17 — 2026-10-23

### Highlights

- Fixed a crash on the first frame when Sodium (Fabric) and a Forge mod such as Physics Mod are installed together.
- When Forge changes a game method that a Fabric mod hooks into, Poly Mod Loader now adapts the hook if Forge only added parameters, instead of losing other mods' changes to the same class.
- Forge mods now also run together on Minecraft 26.1 in our test (a world is created, tested and saved).

### 주요 변경

- Sodium(Fabric)과 Physics Mod 같은 Forge 모드를 함께 넣으면 첫 화면에서 튕기던 문제를 고쳤습니다.
- Fabric 모드가 연결하는 게임 메서드를 Forge가 바꿨을 때, Forge가 매개변수만 더한 경우에는 그 연결을 맞춰 줍니다. 더 이상 같은 클래스에 붙는 다른 모드의 변경까지 사라지지 않습니다.
- 시험에서 Minecraft 26.1에서도 Forge 모드 묶음이 함께 실행됩니다(월드 생성, 게임 테스트, 저장).

### Fabric mods whose injections Forge's patches changed (2026-10-23, ADR-0021 G8)

- Sodium with a Forge mod (Physics Mod) crashed on the first frame with a `ClassCastException` (`LevelExtractor` cannot be cast to Fabric API's `LevelRendererExtensions`). Forge patches `LevelExtractor.extractVisibleBlockEntities` to take one more parameter (`Frustum`); Sodium injects there with the vanilla parameters, Mixin rejected that handler ("Invalid descriptor"), and the failure took the other mods' mixins on the same class, Fabric API's among them, with it
- Before Mixin starts, an `@Inject` whose target method Forge's patch gave more parameters now runs through a bridge with the patched parameters that passes the handler the ones it was written for (`PLEXUS-COMPAT-138` says so). When the patch changed parameters instead, only that injection is taken out and reported; the other mixins of the class still apply
- `forgeSodiumClient` (opens a window): Sodium and Physics Mod from the corpus enter a saved world on the client, play 200 ticks, save and quit

## 0.1.0-alpha.16 — 2026-10-23

### Highlights

- Forge mods now work in the Poly Mod Loader you install. Put Forge mods in `mods/` and the launcher profile or a server from the installer runs them. In our test the client entered a world with Forge test mods next to a Fabric mod, and the installed server ran a Forge mod.
- The first start with Forge mods downloads Forge's files (about 50 MB) from Forge's servers; without Forge mods nothing changes.
- Profiles and servers installed with an older installer cannot run Forge mods: install again with this version.
- Forge support is still experimental.

### 주요 변경

- 이제 설치한 Poly 모드 로더에서 Forge 모드가 실행됩니다. `mods/`에 Forge 모드를 넣으면 설치 프로그램이 만든 런처 프로필과 서버가 실행합니다. 시험에서는 클라이언트가 Forge 테스트 모드와 Fabric 모드를 함께 넣고 월드에 들어갔고, 설치한 서버가 Forge 모드를 실행했습니다.
- Forge 모드를 넣고 처음 시작하면 Forge 파일(약 50MB)을 Forge 서버에서 받습니다. Forge 모드가 없으면 달라지는 것이 없습니다.
- 이전 설치 프로그램으로 설치한 프로필과 서버는 Forge 모드를 실행하지 못합니다. 이 버전으로 다시 설치하세요.
- Forge 지원은 아직 실험 단계입니다.

### Forge mods in the installed Poly Mod Loader (2026-10-23, ADR-0024, ADR-0021 G9)

- Forge mods now load in the Poly Mod Loader that the installer sets up: the Minecraft Launcher profile and the dedicated server from `install-server`. Before, they were left out with `PLEXUS-COMPAT-206` because Forge's file systems were not on the JVM class path
- Poly Mod Loader has a small Java agent (`SystemClassPathAgent`) that only keeps the JVM's `Instrumentation`. The launcher profile starts it with `-javaagent:${library_directory}/…`, and `polymodloader-server.jar` names it as `Launcher-Agent-Class`, so `java -jar polymodloader-server.jar` needs no extra flag
- Only when Forge mods are present, Forge's `securemodules`, `unsafe`, `JarJarFileSystems` and `roimfs` (downloaded from Forge's Maven with SHA-1 checks, as before) are added to the JVM class path. Without Forge mods nothing is downloaded and the class path is unchanged
- `PLEXUS-COMPAT-206` now says why: started without the agent (install the profile or server again with this installer), or Java listed its file systems before Forge's were added
- Profiles and servers installed by an older installer have no agent; install again to use Forge mods

## 0.1.0-alpha.15 — 2026-10-23

### Highlights

- PolyLoader is now **Poly Mod Loader**. The installer is `PolyModLoader-<version>.exe` / `.jar`, the launcher profile is **Poly Mod Loader <Minecraft version>**, and the releases live at github.com/rigelx2b/Poly-Mod-Loader.
- A profile from an older installer stays in the launcher next to the new one; remove it there if you no longer need it.
- Mods made with the old `dev.polyloader` SDK need to be rebuilt with the new SDK.
- Forge mods now run on the client and on Minecraft 26.1 in our test setup. The installed Poly Mod Loader does not run Forge mods yet; that is the next step.

### 주요 변경

- PolyLoader의 이름이 **Poly 모드 로더**(Poly Mod Loader)로 바뀌었습니다. 설치 파일은 `PolyModLoader-<버전>.exe`/`.jar`, 런처 프로필은 **Poly Mod Loader <Minecraft 버전>**이고, 릴리스는 github.com/rigelx2b/Poly-Mod-Loader에 있습니다.
- 이전 설치 프로그램이 만든 프로필은 새 프로필 옆에 그대로 남습니다. 필요 없으면 런처에서 지우세요.
- 이전 `dev.polyloader` SDK로 만든 모드는 새 SDK로 다시 빌드해야 합니다.
- 시험 환경에서 Forge 모드가 클라이언트와 Minecraft 26.1에서도 실행됩니다. 설치한 Poly 모드 로더에서 Forge 모드를 실행하는 것은 다음 단계입니다.

### Renamed: Poly, and Poly Mod Loader (2026-10-23, ADR-0023)

- The product is now **Poly** and the mod loader **Poly Mod Loader** (Korean: Poly 모드 로더). PolyLoader is the old name
- Identifiers that held `polyloader` now hold `polymodloader`: Java packages `dev.polymodloader.*`, the Maven group and the mod plugin ID `dev.polymodloader.mod`, the installer `PolyModLoader-<version>.jar`/`.exe`, the server jar `polymodloader-server.jar`, and the launcher version `polymodloader-<version>-<minecraft>` with the profile "Poly Mod Loader <minecraft>"
- The public GitHub repository is now `rigelx2b/Poly-Mod-Loader`
- Unchanged: the `poly` prefix (modules, `poly.mod.json`, `POLY-` error codes, mod ID `poly`, `.poly/`), the website address and the license name
- Mods built against the `dev.polyloader` SDK need to be rebuilt with the new SDK. A profile installed by an older installer stays next to the new one until removed

### Forge on the client and on Minecraft 26.1 (2026-10-23, ADR-0021 G7)

- MinecraftForge runs on the client too: the real Forge mods of the corpus, with a Fabric mod, enter a saved world, play and save (`corpusForgeClient`, 26.2)
- When the host loader patched the target of one of Poly Mod Loader's own rules (Forge pages creative tabs itself), that rule is off with a warning instead of stopping the launch
- With Forge running, a jar built for several loaders is run by Forge also when Fabric mods are installed (JourneyMap's Forge jar carries a Fabric stub that stops Fabric Loader on purpose). In `corpusFabricForge` the Fabric side is now 90 mods
- Forge mods' Mixin configurations from nested jars carry the mod ID of the jar that ships them, so Mixin's generated member names stay valid
- MinecraftForge for Minecraft 26.1, 26.1.1 and 26.1.2 (Forge 62.0.9, 63.0.2, 64.1.5). A Forge patch applies to the class it names as its original, as Forge's installer does (some 26.1 patches name the patched class differently)

## 0.1.0-alpha.14 — 2026-10-23

### Highlights

- Forge mods and Fabric mods now run together in one game. In our test on a Minecraft 26.2 server, 91 popular Fabric mods (Fabric API among them) ran next to the Forge mods: the world was created and saved.
- Where a Fabric mod changes a part of the game that Forge changed too, Poly Mod Loader moves the change to Forge's version when it can, and otherwise logs which part of the mod does not run under Forge, instead of crashing.
- When the same mod is installed for both Fabric and Forge, the Forge version runs.
- Forge on the client is still in progress.

### 주요 변경

- 이제 Forge 모드와 Fabric 모드를 한 게임에서 함께 실행합니다. Minecraft 26.2 서버 시험에서 Fabric API를 포함한 인기 Fabric 모드 91개가 Forge 모드와 함께 실행되었고, 월드 생성과 저장까지 되었습니다.
- Fabric 모드가 Forge도 바꾼 게임 부분을 바꾸면, Poly 모드 로더가 가능한 경우 Forge 쪽 위치로 옮기고, 그렇지 않으면 그 모드의 어느 부분이 Forge에서 실행되지 않는지 로그에 남깁니다. 게임이 멈추지 않습니다.
- 같은 모드를 Fabric용과 Forge용으로 둘 다 넣으면 Forge용이 실행됩니다.
- 클라이언트의 Forge는 아직 진행 중입니다.

### Forge and Fabric mods together (2026-10-23, ADR-0021 G8)

- MinecraftForge mods and Fabric mods now run in one game. `PLEXUS-COMPAT-207` (Forge mods left out next to Fabric mods) is retired
- One Mixin serves both: Fabric's Mixin and MixinExtras on Poly Mod Loader's class path also apply the Forge mods' `MixinConfigs`; Forge's own Mixin is left out of FML's boot layer, and Forge's MixinExtras library is given to FML without the MixinExtras copy it carries
- Fabric mods' mixins are checked against the classes Forge patched before Mixin starts: an injection point Forge moved follows it (`Bootstrap.wrapStreams` to `GameData.vanillaSnapshot`, where Fabric API's registry sync starts), an injection point Forge removed is reported and does not run, and a mixin whose shadowed or accessed member Forge removed is left out. Fabric injectors become optional and local captures soft, so one such mixin no longer stops the game or the other mods' mixins on the same class. New `PLEXUS-COMPAT-138` [limited]
- Forge's registries are open for registration while the Fabric mods' initializers run, as during Forge's `RegisterEvent`
- Forge's field-to-method transformer sees fields another loader's class tweaker widened as private, as in the game it patched (Fabric API's biome API widens `Biome.climateSettings`)
- A Fabric mod that is also installed as a Forge mod with the same ID (the same mod built for both loaders) is left out; the Forge build runs. New `PLEXUS-COMPAT-139`
- A class a bridge generates into a package a module holds is defined there; the game class loader reads the host's patched game, not the vanilla copy on the class path, for classes not yet defined
- Real-mod corpus on 26.2 (`corpusFabricForge`, game test server): 91 Fabric mods with the Forge mods; the world is created, a game test passes and the world is saved

## 0.1.0-alpha.13 — 2026-10-23

### Highlights

- Real Forge mods now run on a Minecraft 26.2 server through Poly Mod Loader: in our test set of 38 popular Forge mods, 30 load and the world is created and saved. The other 8 are client-only mods or need a different Minecraft version; Poly Mod Loader leaves them out and logs the reason.
- Fixed a Forge config save failure on Windows (`AccessDeniedException`) when a mod writes its config right after Forge creates it.
- Forge on the client, and Forge mods next to Fabric mods, are still in progress.

### 주요 변경

- 이제 Poly 모드 로더로 Minecraft 26.2 서버에서 실제 Forge 모드가 실행됩니다. 인기 Forge 모드 38개로 시험한 결과 30개가 로드되고 월드 생성과 저장까지 됩니다. 나머지 8개는 클라이언트 전용이거나 다른 Minecraft 버전용이라 Poly 모드 로더가 빼고 이유를 로그에 남깁니다.
- Windows에서 Forge가 설정 파일을 만든 직후 모드가 그 파일을 저장하면 실패하던 문제(`AccessDeniedException`)를 고쳤습니다.
- 클라이언트의 Forge, 그리고 Forge 모드와 Fabric 모드를 함께 실행하는 것은 아직 진행 중입니다.

### Forge: real mods (2026-10-23, ADR-0021 G6)

- A jar built for several loaders (`fabric.mod.json`, `neoforge.mods.toml` and `mods.toml` together, or a ModLauncher transformation service as in CustomSkinLoader) follows the loader the instance runs: MinecraftForge runs it when a mod only Forge runs is installed and no mod only Fabric runs; otherwise Fabric does, as before. Such jars used to count as Fabric mods and stopped every Forge mod (`PLEXUS-COMPAT-207`)
- New `PLEXUS-COMPAT-209`: a Forge mod FML would refuse is left out before FML starts, with the reason, and so are the mods that need it, so the other mods still run (FML stops the whole launch). Checked as FML does, with Forge's own Maven version ranges: the language loader's version, required mods, the version ranges of installed dependencies (`minecraft` and `forge` included, mods nested in jars counted), and, on a server, client-only mods (`@OnlyIn(Dist.CLIENT)` `@Mod` class, or `minecraft` needed on the client side only)
- Poly Mod Loader's game test launch of Forge sets Forge's `production` property: Forge behaves as on a player's server (it checks only Minecraft's classes for their side) and still runs game tests
- On a server, a jar without `mods.toml` whose `fabric.mod.json` says `"environment": "client"` is left out with `209` (CustomSkinLoader): FML cannot tell its side, and its ModLauncher service would add client code to Minecraft's classes
- The Forge mods Poly Mod Loader found that provide a ModLauncher transformation service, a mod locator or a dependency locator go to FML's service layer, as Forge does with such jars in `mods/` (Crash Assistant). Forge's own scan of `mods/` no longer decides: it also took jars Poly Mod Loader left out or gave to Fabric
- Mods that read ModLauncher's launch arguments through reflection (`Launcher.argumentHandler`) find them
- night-config 3.7.4, which Forge ships, left the file of every new empty config open; on Windows the next save that replaced the file failed (`AccessDeniedException`, Forge Config API Port saving Open Parties and Claims' server config at the world start). Poly Mod Loader closes it. night-config alone fails the same way, so a player's Forge on Windows meets this too
- New `PLEXUS-BOOTSTRAP-007`: when the game stops with an error, Poly Mod Loader logs it and exits with status 1, so threads mods started no longer keep the process running without a game
- Real-mod corpus on 26.2 (`corpusForge`, game test server): FML constructs 30 of the 38 Forge mods, the world is created, a game test passes and the world is saved; 8 are left out with `209` (client-only mods on a server, and a library built for Minecraft 26.3 with the mod that needs it)

## 0.1.0-alpha.12 — 2026-10-23

### Highlights

- Forge mods can now use access transformers and Mixin, as they do under Forge. Forge support is still in progress: Forge mods do not run next to Fabric mods yet.

### 주요 변경

- 이제 Forge 모드가 Forge에서처럼 access transformer와 Mixin을 쓸 수 있습니다. Forge 지원은 아직 진행 중이고, Forge 모드와 Fabric 모드를 함께 실행하는 것은 아직 안 됩니다.

### Forge: access transformers and Mixin (2026-10-23, ADR-0021 G5)

- MinecraftForge mods' access transformers (`META-INF/accesstransformer.cfg`) apply, through Forge's own `accesstransformer` launch plugin. Test mod `forge-at` reads a private field and calls a private method of the game from its constructor
- MinecraftForge mods' Mixin configurations (the manifest's `MixinConfigs`) apply, with Forge's own Mixin 0.8.7 and MixinExtras: Forge's Mixin is a module of FML's boot layer, ahead of the Fabric fork on Poly Mod Loader's class path. Test mod `forge-mixin` injects into a method Forge patches and one Poly Mod Loader transforms
- FML's boot layer: a library's `module-info` becomes an open module, as in Forge's own boot layer; a package exported only to a module the class path stands in for is exported to the class path
- ModLauncher services: while a launch plugin is processing a class, a class nothing has is not offered to the plugins to generate (Mixin looks for classes while it builds its transformer)
- Still: Forge mods do not run next to Fabric mods (`PLEXUS-COMPAT-207`), so the real-mod corpus's Forge folder, which has jars for several loaders, loads none yet

## 0.1.0-alpha.11 — 2026-10-22

### Highlights

- Fabric mods are now fully supported on Minecraft 26.1 and 26.2. With popular Fabric mods together (138 on 26.2, Sodium, Iris and Lithium among them) you can play a world, save it and quit, and they start a dedicated server. The only mods left out in our tests are ones Fabric Loader refuses too.
- CustomSkinLoader and veinminer now work, and collective now loads on servers.

### 주요 변경

- 이제 Minecraft 26.1과 26.2에서 Fabric 모드를 완전히 지원합니다. 인기 Fabric 모드(26.2는 Sodium, Iris, Lithium 등 138개)를 함께 넣고 월드를 플레이하고 저장한 뒤 나올 수 있고, 전용 서버도 시작됩니다. 테스트에서 빠진 모드는 Fabric Loader도 실행하지 않는 경우뿐이었습니다.
- CustomSkinLoader와 veinminer가 동작하고, collective가 서버에서도 로드됩니다.

### Fabric: Fabric Loader's launcher, and LaunchWrapper references (2026-10-22)

- Fabric Loader's internal `FabricLauncherBase.getLauncher()` and `FabricLauncher` are provided (signatures of Fabric Loader 0.19.5), answered by Poly Mod Loader's game class loader: `addToClassPath` adds a jar the mod unpacked, and class bytes, resources, the environment and the development flag are available. `getMappingConfiguration` and `getEntrypoint` are not (no Fabric mappings on unobfuscated Minecraft; Poly Mod Loader starts the game itself). CustomSkinLoader adds its common jar this way
- `FabricLoaderImpl.getGameProvider()` and a `GameProvider` with the methods that describe the game (ID, name, raw and normalized version, directory). veinminer reads the game version this way
- Link check: for these partial stand-ins of Fabric Loader's internal classes, members they lack block the mod (`PLEXUS-COMPAT-111`) instead of failing later with `NoSuchMethodError`
- New bridge SPI `GameClassPath`: the game class loader takes jars while the game starts
- Link check: references to LaunchWrapper (`net.minecraft.launchwrapper`, a library of the 1.6-1.12 launchers, never game classes) are noted as a missing library (`PLEXUS-COMPAT-113`) instead of blocking as missing game classes (`112`). Multi-version mods keep such code for old versions
- Real-mod corpus, client verdict: on 26.2 `customskinloader-bootstrap` now loads (128 foreign mods together, was 127; 43 directly installed Fabric mods, was 42); on 26.1 `customskinloader-bootstrap` and `veinminer` now load (122 together, was 116; 41 direct, was 39)
- New test mod `fabric-launcher-user` in `fabricLoaderApi`; `fabric-loader-user` now uses Fabric's own launcher `Knot`, which is still not provided

### Fabric: real clients, and another loader's code paths (2026-10-22)

- Link check: a class that uses NeoForge's or Forge's API, which nothing installed has, is that loader's code path in a multi-loader jar; it fails as it loads, under Fabric Loader too. Minecraft members it uses that this game lacks (methods NeoForge patches into Minecraft) are now noted (`PLEXUS-COMPAT-113`) instead of blocking the mod (`112`). The same member in any other class still blocks. `collective` now loads on the dedicated server (it was blocked by its NeoForge network handler)
- The game class loader looks up resources as it loads classes: what its own jars and modules hold comes from them, not from a copy of the game jar on the JVM class path; Poly Mod Loader's own resources and the shared libraries' still come from the class path. The Minecraft Launcher puts the vanilla game jar on the class path; with Forge, FML must find Forge's patched game jar instead
- Real-mod corpus on the client (`corpusFabricClient`, a game window, both versions): the player joins the saved world, plays 200 ticks, saves and quits to the title screen, and the client stops (new test mod `fabric-client-session`). On 26.2, 140 foreign mods load and initialise; on 26.1, 128. CustomSkinLoader adds its common jar to the class path, picks its rules for the running version from `version.json` and transforms the skin classes; veinminer loads on 26.1
- Real-mod corpus on servers: on 26.2, dedicated server 100 foreign mods (was 99) and game test server 98 (was 97); on 26.1, 93 (was 88) and 91 (was 86). The directly installed Fabric mods still blocked are client-only mods on a server (`108`), the corpus's copies of one mod for several loaders (`117`) and, on 26.1, mods that need Minecraft 26.1.2 or a newer Sodium (`114`); Fabric Loader blocks all of them
- With CustomSkinLoader installed, the client leaves a "Client shutdown from post-main" crash report after it stops: the mod keeps non-daemon pool threads for a minute and Minecraft's shutdown watchdog reports after 15 seconds. The world is saved before that; it is the same under Fabric Loader

## 0.1.0-alpha.10 — 2026-10-22

### Highlights

- The installer window is tidier: names and fields line up, and the window keeps its size when you switch between client and server or open "Advanced".
- Poly Mods can now wait until Fabric mods are initialised (`LifecycleEvents.MODS_INITIALIZED`).

### 주요 변경

- 설치 프로그램 창을 정리했습니다. 이름과 입력 칸이 줄 맞춰 있고, 클라이언트·서버를 바꾸거나 "고급 설정"을 열어도 창 크기가 그대로입니다.
- Poly 모드가 Fabric 모드의 초기화가 끝날 때를 기다릴 수 있습니다(`LifecycleEvents.MODS_INITIALIZED`).

### Installer window (2026-10-22)

- One grid for every row, so names and fields line up whether "Advanced" is open or not; the window keeps its width when rows appear. Client or server is a two-part switch as wide as the fields; a folder field and its "Browse…" button are one control; the memory hint sits under the memory field; "Advanced" and Install sit on either side of a line at the bottom

### Native API: after every mod is initialised (2026-10-22, ADR-0022)

- New event `LifecycleEvents.MODS_INITIALIZED` (`ModsInitializedListener`, PREVIEW): once, on the main thread, after Minecraft's bootstrap when every mod has run its initialisers, including Fabric mods, which initialise where Fabric Loader runs them. It comes at the same point when no Fabric mod is installed. A Poly Mod that uses a Fabric mod waits for it here; its entrypoints still run before the game starts
- `dependencyCrossLoader`: `native_addon` sees the Fabric library "not ready" in its entrypoint and ready in this event. The `native-showcase-mod` example uses it

## 0.1.0-alpha.9 — 2026-10-22

### Highlights

- The installer can now set up a dedicated server. Choose "Server" and a folder; it downloads Mojang's server and writes `run.bat`, `run.sh` and `polymodloader-server.jar`. You still accept Minecraft's EULA yourself.

### 주요 변경

- 설치 프로그램으로 전용 서버도 설치할 수 있습니다. "서버"와 폴더를 고르면 Mojang 서버를 받고 `run.bat`, `run.sh`, `polymodloader-server.jar`를 만듭니다. Minecraft EULA 동의는 직접 합니다.

### Server install (2026-10-22)

- `ServerInstaller` (window: "Server"; command line: `install-server [--dir] [--minecraft] [--max-memory] [--min-memory]`): finds the version in Mojang's version manifest, downloads the version JSON and the server bundler checked by SHA-1, extracts the bundled server jar and libraries to `versions/` and `libraries/` checked by the bundler's SHA-256 (the bundler's own layout), and copies the Poly Mod Loader jars to `libraries/`
- `polymodloader-server.jar` holds only a manifest: `Main-Class` is the new `PolyServerMain` (`PolyLauncherMain` with the launch target defaulting to `dedicated_server`), and `Class-Path` lists every jar, so `java -jar polymodloader-server.jar nogui` works on any host. `ClassPathGameJarLocator` now follows manifest `Class-Path` entries, as the JVM does, to find the game jar
- `run.bat` and `run.sh` carry the memory setting; `mods/` is created. The installer never writes `eula.txt`: the first start stops at Minecraft's EULA check. Installing again keeps worlds, settings, mods and `eula.txt`
- New check `:poly-installer:serverInstallTest`: installs a server with the installer jar (network) and starts it through Poly Mod Loader up to the EULA check. Forge mods on an installed server are still left out (`PLEXUS-COMPAT-206`), as on the client

## 0.1.0-alpha.8 — 2026-10-22

### Highlights

- A Forge mod now runs through Poly Mod Loader in our tests: Forge creates it, runs its setup event and registers its item, next to a Poly mod in the same game. An installed Poly Mod Loader does not load Forge mods yet.

### 주요 변경

- Forge 모드가 이제 Poly 모드 로더 위에서 실행됩니다(테스트 환경). Forge가 모드를 만들고 설정 이벤트를 실행하고 아이템을 등록하며, 같은 게임에서 Poly 모드도 함께 동작합니다. 설치한 Poly 모드 로더에서 Forge 모드가 로드되는 것은 아직입니다.

### Forge mods through FML (2026-10-22, ADR-0021 G4)

- FML sees exactly the Forge mods Poly Mod Loader found: their jars are resources of the game class loader, where FML's `ClasspathLocator` finds them. FML's own mods folder scan (`ModsFolderLocator`) is left out of the BOOT layer; it read every jar in `mods/` as a Forge mod and stopped at Fabric and Poly mods as "not a Forge mod"
- New test mod `forge-hello`, written as for Forge (`@Mod`, the mod event bus, `FMLCommonSetupEvent`, a `DeferredRegister` item) and compiled against the real 26.2 game classes and Forge's API. `forgeGameTest` now runs it with a Poly mod: FML constructs it in module `forge_hello`, its setup listener sees `forge_hello:hello_item` registered, and the Poly mod works in the same run
- Build: a module not named after a Minecraft version can compile against game classes with `polyCompileMinecraft=<version>` in its `gradle.properties` (`poly.minecraft-compile`)

## 0.1.0-alpha.7 — 2026-10-22

### Highlights

- The installer is simpler: the Minecraft version, the game's memory and Install. Everything else is under "Advanced".
- MinecraftForge itself now starts through Poly Mod Loader in our tests: Forge loads, creates a world and passes a game test. Forge mods do not load in an installed Poly Mod Loader yet.

### 주요 변경

- 설치 프로그램을 단순하게 바꿨습니다. Minecraft 버전, 게임 메모리, 설치 버튼만 보이고 나머지는 "고급 설정"에 있습니다.
- MinecraftForge 자체가 이제 Poly 모드 로더 위에서 시작됩니다(테스트 환경). Forge가 로드되고 월드를 만들고 게임 테스트를 통과합니다. 설치한 Poly 모드 로더에서 Forge 모드가 로드되는 것은 아직입니다.

### Installer (2026-10-22)

- The main view shows the Minecraft version, the memory (-Xmx) and Install; the launcher folder, the profile option, starting memory, closing when done, uninstall and the log are under "Advanced" (closed). Enter presses Install

### MinecraftForge on Poly Mod Loader's game class loader (2026-10-22, ADR-0021 G3b–G3d)

- `ForgeInstallation` prepares Forge's files on the player's PC: the installer (SHA-1 pinned per Minecraft version in `forge-releases.properties`), the libraries its `version.json` lists (each checked by SHA-1), and the game jar with Forge's binary patches, in `.poly/forge/<version>/`
- `ForgeBootModules` defines FML's BOOT layer in the game class loader. Libraries Poly Mod Loader's class path already has are shared; `cpw.mods.modlauncher` is ModLauncher's API plus Poly Mod Loader's own `Launcher`, `Environment` and launch (`forge-host.jar`, written from ModLauncher's public API, not copied)
- `PolyModLauncher` runs FML's services in ModLauncher's order and defines the SERVICE, PLUGIN and GAME layers in the game class loader. Launch plugins (access transformers, `RuntimeDistCleaner`, …) and transformation services become a class transformation stage. Forge's launch handler starts the game; `polymodloader_server_gametest` starts Mojang's game test server, which Forge only runs outside production
- Bridge API: `GameHost` and `ModLoaderBridge.gameHost` for a loader that starts the game itself, `GameModuleLayers` for module layers. The game class loader can define layers whose classes are not transformed, expose jars as resources only, and gives module packages their manifest's version attributes (FML reads its version from them)
- `PolyRuntime` asks for the host when Forge mods are found (or `-Dpoly.forge=always`): transformation is planned against the patched jar, FML finds and loads the Forge mods, and the game starts through Forge. New codes: `PLEXUS-COMPAT-206` (Forge's files could not be prepared, or Poly Mod Loader's class path lacks Forge's file systems), `207` (Forge mods together with Fabric mods, not run yet), `208` (FML failed while starting)
- Java finds file systems on the class path only, so Forge's `securemodules`, `unsafe`, `JarJarFileSystems` and `roimfs` must be on Poly Mod Loader's class path, as Forge's own shim puts them. The installed launcher profile does not have them yet, so an installed Poly Mod Loader still leaves Forge mods out (`206`)
- On Forge's patched jar one built-in rule, `poly:server_brand`, no longer matches and is rejected; the other 70 apply. `-Dpoly.transform.disable=<rule IDs|*>` leaves built-in rules out, for diagnosing such conflicts
- New scenarios on 26.2: `forgeGameTest` (Forge's mod loading, a world, a GameTest, saving) and `forgeServerBoot` (up to the EULA check)

## 0.1.0-alpha.6 — 2026-10-22

### Highlights

- Groundwork for Forge mods: Poly Mod Loader can now give mods the Java module setup Forge is built on. Forge mods do not run yet, and nothing changes for players.

### 주요 변경

- Forge 모드를 위한 기반 작업: Forge가 전제로 하는 Java 모듈 구성을 Poly 모드 로더가 만들 수 있게 됐습니다. Forge 모드는 아직 실행되지 않고, 플레이어에게 바뀌는 점은 없습니다.

### Forge groundwork: modules in the game class loader (2026-10-22)

- ADR-0021 revised after reading Forge's own source jars: `fmlcore`, `javafmllanguage` and Forge itself use the JPMS game layer (services found on the layer, mod classes opened with `findModule`, module opens), so replacing only `fmlloader`'s state classes is not enough. The proposal now: the game class loader also defines the JPMS game layer for Minecraft, Forge, FML and Forge mods, and Poly Mod Loader implements ModLauncher's service contracts. Running ModLauncher itself stays rejected (it would own the game classes). G3 is split into G3a–G3d in `docs/plans/FORGE_SUPPORT.md`, with where each Forge jar goes
- G3a: `GameClassLoader.defineModuleLayer` defines a module layer whose modules belong to the game class loader. Their classes go through Poly Mod Loader's transformer and the bridges' stages like any other and land in their named module; `Class.forName(module, name)`, `ServiceLoader.load(layer, …)` and module resources work (`GameClassLoaderModulesTest`). Not used at run time yet; runs without modules are unchanged

## 0.1.0-alpha.5 — 2026-10-22

### Highlights

- The installer can set the game's memory: maximum (-Xmx) and starting (-Xms). It suggests a maximum that fits your PC.
- When the install is done, a notification says whether it worked, and the installer closes by itself. Click the notification to open the mods folder.

### 주요 변경

- 설치 프로그램에서 게임 메모리를 정할 수 있습니다. 최대(-Xmx)와 시작(-Xms) 메모리이며, PC에 맞는 최대 메모리를 미리 골라 둡니다.
- 설치가 끝나면 설치 여부를 알림으로 알려 주고, 설치 프로그램은 저절로 닫힙니다. 알림을 누르면 mods 폴더가 열립니다.

### Installer: memory, notification, closing when done (2026-10-22)

- New memory settings in the installer window ("Maximum memory (-Xmx)", "Starting memory (-Xms)") and on the command line (`--max-memory`, `--min-memory`; also `--xmx`, `--xms`). Sizes such as `4G`, `4096M` or `4096` (MiB). They are written to the launcher profile's `javaArgs`, which the launcher uses instead of its default `-Xmx2G`. Other JVM arguments already in the profile are kept; "Launcher default" leaves `javaArgs` alone. The window suggests 4G on a PC with about 8 GB and 6G with 16 GB or more. A maximum below 1G or a starting size above the maximum is refused; a maximum above the PC's memory gives a warning (`JavaMemory`)
- When an install or uninstall ends, a system notification says how it went (`DesktopNotification`, a short-lived tray icon). Clicking the notification after an install opens `mods/`. The installer then closes after 10 seconds, unless "Close the installer when done" is unticked or there is a warning to read. Without a notification area the installer shows its dialog as before
- `launcherProfileTest` installs with `--max-memory 3G --min-memory 1G`, checks the profile's `javaArgs`, and starts the game with them as the launcher does

## 0.1.0-alpha.4 — 2026-10-22

### Highlights

- Fabric mods that use Mixin now run, the way Fabric Loader runs them.
- Of 52 popular Fabric mods for 26.2, 42 load on the client and 28 on a dedicated server; most of the rest are client-only. All 44 Fabric API modules load.
- 137 Fabric mods together, Sodium, Iris and Lithium among them, load on the client and join a world. 99 get through a real dedicated server start.
- Fabric mods were also tested with popular mods for Minecraft 26.1: 88 start a real dedicated server, and the client joins a world.
- Fabric mods that use `getGameInstance` or class tweaker enum extension now load too. Poly Mod Loader now provides every part of Fabric Loader's public API.
- NeoForge and Forge mods still do not run. Work on Forge has started (plan and first building block).
- The download page shows what changed in every build.

### 주요 변경

- Mixin을 쓰는 Fabric 모드가 이제 실행됩니다. Fabric Loader와 같은 방식입니다.
- 26.2용 인기 Fabric 모드 52개 중 클라이언트에서 42개, 전용 서버에서 28개가 로드됩니다. 나머지는 대부분 클라이언트 전용입니다. Fabric API 모듈 44개도 모두 로드됩니다.
- Sodium, Iris, Lithium을 포함한 Fabric 모드 137개를 함께 넣고 클라이언트에서 월드에 들어갈 수 있습니다. 실제 전용 서버는 99개로 시작됩니다.
- Minecraft 26.1용 인기 모드로도 시험했습니다. 88개로 실제 전용 서버가 시작되고, 클라이언트는 월드에 들어갑니다.
- `getGameInstance`나 class tweaker의 enum 확장을 쓰는 Fabric 모드도 이제 로드됩니다. 이제 Fabric Loader 공개 API를 빠짐없이 제공합니다.
- NeoForge·Forge 모드는 아직 실행되지 않습니다. Forge 지원 작업을 시작했습니다(계획과 첫 구성 요소).
- 다운로드 페이지에서 빌드마다 바뀐 점을 볼 수 있습니다.

### Fabric mods on the client (2026-10-22)

- Fixed: the thread context class loader became the game class loader only after Fabric's `preLaunch`. Mod code that runs earlier and finds services with `ServiceLoader.load(Class)` failed; with Sodium and ImmediatelyFast, ImmediatelyFast's Mixin config plugin stopped the launch ("No implementation found for PlatformService"). It is now set right after the game class loader is created, before Mixin starts, as Fabric's Knot does
- New scenario `:poly-bootstrap:corpusFabricClient` (opens a window, not part of `compatibilityCorpus`): every Fabric mod of the 26.2 corpus plus `fabric-mixin` in the client, up to joining a saved world. 137 foreign mods load and initialise, and Iris, Sodium and the `fabric-mixin` client mixin run
- `fabric-mixin` accepts a missing `Mth.SIN` table: Lithium's `math.sine_lut` mixin removes it, under Fabric Loader too
- `FabricLoader.getGameInstance()` returns the game object, as in Fabric Loader: the client's `Minecraft` object, or the server whose `runServer()` started (new rule `poly:server_running`; integrated servers are not returned). The version adapters provide it (`GameVersionAdapter.gameInstance`), and bridges get it through `BridgeLaunchContext.gameInstance`. The Fabric bridge no longer blocks any public API member; `PLEXUS-COMPAT-111` remains for Fabric Loader internal classes, and the `fabric-loader-user` test mod now uses one (`FabricLauncherBase`)
- Real-mod corpus for Minecraft 26.1 (`compat/mod-corpus-26.1.json`, 127 jars from Modrinth). Jars are now kept per version in `build/poly/mod-corpus/<version>/`. Only the reviewed 26.2 corpus has exact expected counts; other versions check a clean start, world save and server start. On 26.1: 88 foreign mods through the real dedicated server start, 86 on the game test server, and the client joins a world
- Class tweaker `extend-enum` lines are applied as in Fabric Loader: the enum gets a `public static final` stub constant after its existing ones, marked `org.spongepowered.asm.mixin.StubEnumConstant`, which Mixin's enum support lets the mod's mixin initialise (`EnumExtender`, adapted from FabricMC class-tweaker 0.3.0, Apache-2.0). `PLEXUS-COMPAT-127` is retired. The `fabric-mixin` test mod adds `Difficulty.POLY_MIXIN_TEST`
- `launcherProfileTest` also installs the `fabric-mixin` test mod, so the installed launcher profile is checked to carry Mixin
- Forge groundwork (ADR-0021 G2, not used at run time yet): `ForgePatchSet` in `poly-bridge-forge` applies the binary patches of Forge's installer (`data/<side>.lzma`: LZMA zip of `.binpatch` files, GDIFF deltas, format read from `binarypatcher` 1.3.4) to the vanilla jar. For Forge 26.2-65.1.5's server patches the result is byte-identical to Forge's installer output for all 1394 classes (`ForgePatchSetTest` with `-PforgeInstaller`, `-PforgeVanillaServer`, `-PforgePatchedServer`). New library XZ for Java 1.9 (public domain)
- Plans: the rest of Fabric support in `docs/plans/FABRIC_FULL_SUPPORT.md`; Forge support in `docs/plans/FORGE_SUPPORT.md` with the proposed ADR-0021 (run Forge's own code on a Forge-patched game jar built on the player's PC; nothing implemented yet)

### Fabric mods run as under Fabric Loader: Mixin, interface injection, environment stripping (2026-10-22)

- Fabric mods that use Mixin now load and run (ADR-0020). Poly Mod Loader starts Mixin 0.8.7 (`net.fabricmc:sponge-mixin` 0.17.4, the build Fabric Loader 0.19.5 ships) and MixinExtras 0.5.5 on its game class loader through `PolyMixinService`, adapted from Fabric Loader's `MixinServiceKnot`. Configurations are added mod by mod with each mod's compatibility level, as in Fabric Loader. Mixin starts only when a loaded Fabric mod has a Mixin configuration
- The Fabric bridge applies Fabric Loader's own class transformations before Mixin, in Fabric Loader's order: `@Environment` stripping on mod and library classes, and class tweaker `inject-interface` on Minecraft classes. `extend-enum` stays blocked (`PLEXUS-COMPAT-127`)
- New bridge SPI `ModLoaderBridge.classTransformer` (`BridgeClassTransformer`): a bridge's transformation step that the game class loader runs after Poly Mod Loader's own rules, and that also defines Mixin's generated classes
- Fabric entrypoints run where Fabric Loader runs them: `preLaunch` right after Mixin is ready, before the game; `main`, `client` and `server` after Minecraft's bootstrap (dedicated server and game test server: before `Util.startTimerHackThread()`; client: in the `Minecraft` constructor). The version adapters mark that point with the new transformation action `InvokeHookAtCall` (`GameVersionAdapter.bindModInitialization`). Poly Mods still initialise before the game. A Poly Mod that depends on a Fabric mod still gets load order and classes, but no longer the guarantee that the Fabric mod's initialisation finished first (ADR-0014 changed)
- When a foreign mod is loaded, the game class loader also owns Minecraft's library jars so Mixin can transform them (Fabric API changes DataFixerUpper's `TaggedChoice`), as Fabric's Knot does. Libraries Poly Mod Loader uses itself stay on the parent. Runs without foreign mods are unchanged (ADR-0003 changed)
- Built-in rules keep vanilla calls that Fabric API injects around: `poly:world_unloaded` and `poly:entity_joined_world` now call their hook next to the vanilla call (`InvokeHookAtCall`) instead of replacing it. The call redirects that must replace a call (`poly:block_place`, creative tab pages) run after the bridge step; if a Mixin `@Redirect` or `@WrapOperation` already took the call, Poly Mod Loader leaves its rule out of that class and warns (`PLEXUS-TRANSFORM-011`)
- Same verdicts as Fabric Loader:
  - `::` entrypoint values (static and instance methods, constructors) and `preLaunch` are supported; `PLEXUS-COMPAT-105` and `106` are retired. `PLEXUS-COMPAT-101` (Mixin) is retired
  - `FabricLoader.getMappingResolver()` returns the `official` namespace and maps names to themselves, as Fabric Loader without mappings does
  - A Mixin configuration that is missing, unreadable or not an object is skipped with an error, as Mixin does (`PLEXUS-COMPAT-136`, not blocking). Only a `required` configuration that needs a newer Mixin blocks the mod (`132`)
  - A class tweaker line whose target this game does not have is left out instead of blocking (`137`, not blocking). Targets outside the game jar still block (`128`)
- Link check: interfaces a mod injects and interfaces its mixins add count as supertypes. An injected interface no installed jar has blocks the mod (`135`). Classes of other-side-only mods (Fabric API client modules on a server), JDK incubator classes, and game members whose types no installed jar has are warnings (`113`)
- New codes: `PLEXUS-COMPAT-131` (which Mixin configurations apply on this side), `132`, `133` (a bridge transformer failed on a class; for Mixin the error names the mixin and its mod), `134` (Mixin could not start, or two mods use the same configuration), `135`, `136`, `137`, `PLEXUS-TRANSFORM-011`
- New libraries in the runtime and installer: Mixin, MixinExtras and ASM `asm-commons` (listed in `THIRD_PARTY_NOTICES.md`)
- New test mods: `fabric-mixin` (`@Inject`, `@Invoker`, `@Accessor`, `@ModifyArg`, MixinExtras `@WrapOperation`, a config plugin, a mixin stacked on a method Poly Mod Loader already transformed, plain, nested and generic interface injection), `fabric-mixin-broken`, `fabric-gametest-harness`. New scenarios `fabricMixin` (in `compatibilityMatrix`) and `corpusFabricServer` (the real `net.minecraft.server.Main` with every corpus Fabric mod, up to the EULA check)
- Real-mod corpus on Minecraft 26.2 (`compatibilityCorpus`): directly installed Fabric mods that load together went from 3 to 42 of 52 on the client and from 3 to 28 on the dedicated server (most of the rest are client-only, `108`); Fabric API submodules from 2 to 44 of 44 (37 on the server). 99 mods pass the real dedicated server start; 97 create a world, pass GameTest, tick and save on the game test server. NeoForge and Forge mods still do not load. Details in `docs/COMPATIBILITY.md`
- The client was verified later the same day (`corpusFabricClient`, above). `launcherProfileTest` was not run

## 0.1.0-alpha.3 — 2026-10-22 (first public release)

### Native API parity on Minecraft 26.1, 26.1.1 and 26.1.2

- The Native API expansion (event priorities and results, interaction events, cancellable block break and place, server, world, respawn and entity lifecycle events, the `poly:player_death` fix, identity-keyed entity data, tags, paged mod creative tabs, the client item tooltip event, `GameTestContext` helpers) now also runs on 26.1, 26.1.1 and 26.1.2. `poly-game-v26_1` uses the same code as 26.2; the 21 new rules in `Minecraft26_1Adapter` keep their 26.2 targets, descriptors and preconditions, checked with `javap -c` against the 26.1 jars; 26.1.1 and 26.1.2 have the same target classes on client and server. New `BuiltInRulesTest` for 26.1 (all 67 rules on both sides against the 26.1 classes). Verified for 26.1, 26.1.2 and 26.2: `serverBootSmokeTest`, `worldCreateSaveTest`, `nativeApiGameTests` (62 game tests), `compatibilityMatrix` (11 scenarios). Client-only rules were checked without a window

### Minecraft 26.1, 26.1.1 and 26.1.2 (2026-10-21)

- Poly Mod Loader now also runs Minecraft 26.1, 26.1.1 and 26.1.2 (all unobfuscated, Java 25); 26.2 stays the default. New modules `poly-version-adapter-v26_1` and `poly-game-v26_1`, copied from 26.2 and fixed against the 26.1 jar. What differs from 26.2 is listed in each module's README: the HUD hook targets `Gui` (26.1 has no `Hud`), world painters hook `LevelRenderer.submitEntities` (no `submitFeatures`), mod shader pipelines declare uniforms one by one (no bind group layouts), block entity types are created reflectively (private constructor), and smaller API differences
- 26.1.1 and 26.1.2 run on the 26.1 modules: compared class by class, they change no transformation target and no game member the game layer uses. `gradle/minecraft-versions.properties` lists them as `hotfixes.26.1`; hotfixes have no modules of their own, can be picked with `-PpolyMinecraft`, and are offered by the installer
- Fixed: an adapter covering several versions (`GameVersionAdapter.gameVersions()`, ADR-0011) had all its built-in rules rejected on any version but the one they name (`PLEXUS-TRANSFORM-006`). The runtime now plans the selected adapter's own rules for the running version (`AdapterTransformRules`); mod rules still need the exact version
- The test mods and `transform-demo-mod` are built for the version a build runs, so `serverBootSmokeTest`, `worldCreateSaveTest`, `nativeApiGameTests` and `compatibilityMatrix` verify every supported version with the same expected lines. `compatibilityCorpus` still needs `compat/mod-corpus-<version>.json`, which exists for 26.2 only
- Verified for each of 26.1, 26.1.1 and 26.1.2 with `-PpolyMinecraft=<version>`: `serverBootSmokeTest`, `worldCreateSaveTest`, `nativeApiGameTests` (52 game tests), `compatibilityMatrix` (11 scenarios). Client-only rules were checked without a window (transformation plan, preconditions, bytecode verification and hook signatures against the client jar); `clientWorldReloadTest` was not run
- Minecraft 26.3 is not supported yet. Its modules compile and pass `serverBootSmokeTest` and `compatibilityMatrix` (branch `wip-minecraft-26_3`), but `native-showcase-mod` ships 26.2-format worldgen JSON (`noise_settings`, `configured_feature`, block states) that 26.3 cannot read, so `worldCreateSaveTest` and `nativeApiGameTests` fail. Native mods that ship vanilla-format data are tied to its format version even with `"26.*"`

### Public Maven repository for the mod SDK (2026-10-21)

- Mod developers no longer need the Poly Mod Loader repository. The website hosts a Maven repository at `https://polyloader.dothome.co.kr/maven/` with the `dev.polymodloader.mod` plugin and everything a mod project resolves through it (ADR-0008, follow-up)
- `./gradlew publishSdk` publishes that set into `.poly/sdk-maven` (git-ignored, kept by `clean`, accumulates versions; another folder with `-PpolySdkRepo=<folder>`), including the included build's plugin, then checks it (`verifySdkRepository`):
  - 17 modules, found from the modules `dev.polymodloader.mod` uses (`poly-lifecycle-api`, `poly-bootstrap`, `poly-mod-metadata`, every version adapter) through the dependency graph. Not the installer, examples, test mods or tools
  - No source jars. JavaDoc jars only for `poly-lifecycle-api`, `poly-runtime-api`, `poly-system-api`, `poly-event-api` and `poly-game-api`
  - `dev.polymodloader:poly-gradle-plugin` and the `dev.polymodloader.mod` marker only, without sources
  - `dev.polymodloader:poly-mod-template:<version>@zip`, the mod template set to that version (`packageModTemplate`)
  - One version is about 2.8 MB. `publishToMavenLocal` is unchanged (all modules, with sources)
- JavaDoc is built with `--no-fonts`, which leaves out about 3.8 MB of web fonts per module
- New `initPolyMod -PmodId=<id> [-PmodName] [-PmodPackage]` in the `dev.polymodloader.mod` plugin renames an unzipped template in place, with the same renaming as `newPolyMod`
- Mod projects (template, `examples/crystal-garden`, `dev.polymodloader.mod`) look for Poly Mod Loader in the website repository first, then Maven Local. `-PpolyLocalSdk` puts Maven Local first, to try a local build of a version that is already published

### Local Minecraft files for new versions

- `MinecraftFiles/<version>/` (a copy of the launcher's `.minecraft/versions/<version>/`: `<version>.json`, `<version>.jar` or `client.jar`, optional `server.jar` bundler and Maven-layout `libraries/`) seeds the download cache instead of downloading. Another folder: `-PpolyMinecraftFiles=<path>`; mod projects use `<project>/MinecraftFiles` or the property
- Every local jar is checked against the SHA-1 in the version JSON before it is copied into the cache; a mismatch fails with the file, both hashes, and what to do. Missing files, other libraries, and assets are still downloaded. Local version JSONs with a different `id` or `inheritsFrom` (modded profiles) are rejected
- The installer now fails with a clear message for version JSONs it cannot run (pre-1.13 `minecraftArguments`, natives-only libraries, no `downloads.<side>`, non-bundler server jars) instead of a `NullPointerException`
- `newMinecraftVersion` prints which local files it found for `-Pto`. `MinecraftFiles/README.md` documents the layout and next steps; everything else in `MinecraftFiles/` is ignored by git. Versions before 26.1 are obfuscated and still need a mapping layer that does not exist

### Fabric class tweakers (2026-10-21)

- Fabric mods with a class tweaker (`accessWidener` in `fabric.mod.json`) are no longer blocked for that alone. The Fabric bridge reads the file with Fabric Loader 0.19.5's grammar (`accessWidener v1/v2`, `classTweaker v1/v2`, `transitive-*`) and turns its `accessible`/`extendable`/`mutable` lines into Poly Mod Loader access widenings, including the class access Fabric implies. The link check verifies every target against the game jar before the mod loads (ADR-0018)
- New codes:
  - `PLEXUS-COMPAT-125`: class tweaker missing, unreadable or malformed, listing each bad line by number
  - `126`: namespace other than `official`
  - `127`: `inject-interface` / `extend-enum`, not supported yet
  - `128`: a target this game version lacks, blocking (link check)
  - `129`: what a class tweaker widens, informational
  - `130`: client targets left out on a dedicated server
- `PLEXUS-COMPAT-102` (any class tweaker blocks) is retired
- Access widenings may now make a constructor `extendable` (protected; calls stay `invokespecial`). `mutable` leaves interface fields final. Transform engine revision 3
- Bridges can read other entries of the mod jar (`ModJarContents`), and `BridgeAssessment` carries access widenings
- New scenario `fabricClassTweaker` in `compatibilityMatrix` with test mods `fabric-class-tweaker` (widens and uses `Mth.SIN` and `SharedConstants.prefixDebugFlagName`) and `fabric-class-tweaker-stale` (blocked with `128`)
- Real-mod corpus:
  - All 80 class tweakers are read and match 26.2, with no format, namespace or target errors.
  - 42 still block on interface injection (`127`), and Mixin blocks 74 of the 80 mods.
  - Loadable foreign mods: 17 to 18 (`fabric-transitive-access-wideners-v1`).
  - The game test server applies 433 widenings and starts normally (`corpusFabric` 18 loaded / 156 not, `corpusAll` 19 / 247).

### Event priorities, decision results and interaction events

- `EventPriority` (`HIGHEST`, `HIGH`, `NORMAL`, `LOW`, `LOWEST`) and `EventRegistry.register(key, priority, listener)`. Listeners run by priority, then in registration order; the existing `register(key, listener)` uses `NORMAL`, so existing mods keep their behaviour
- `EventResult` (`PASS`, `ALLOW`, `DENY`): the standard result of decision events. The first listener that does not return `PASS` decides and later listeners are skipped. A decision listener returning `null` is disabled with the new code `PLEXUS-EVENT-003`
- Server-side interaction events with results (`dev.polymodloader.api.event.interaction`): `InteractionEvents.USE_BLOCK`, `USE_ITEM`, `USE_ENTITY` (`InteractionResult`; `PASS` continues, anything else ends the click) and `ATTACK_ENTITY` (`EventResult.DENY` cancels). New `Hand` enum
- `BlockEvents.BREAK` (before, cancellable; fires before `BROKEN`), `BlockEvents.PLACE` (cancellable) and `PLACED` for players placing block items, including beds and doors
- New transformation rules (javap-verified against 26.2): `poly:use_block`, `poly:use_item`, `poly:use_entity`, `poly:attack_entity`, `poly:block_break`, `poly:block_place` (call redirect), `poly:block_placed`; hooks in the new `InteractionHooks`
- `GameTestContext.interactBlock`, `interactItem`, `interactEntity`, `attackEntity`, `breakBlock`: a mock server player acts like a client's input, events included
- native-showcase-mod: `warded_block` and 6 game tests proving that each event cancels its action and that the uncancelled action still works
- Roadmap of the remaining Fabric API / NeoForge gaps: `docs/API_PARITY_ROADMAP.md`

### Server, world, respawn and entity lifecycle events

- `ServerEvents.STARTING` (before worlds are created) and `STOPPED` (after worlds are saved and closed)
- `WorldEvents.LOADED`, `SAVING`, `UNLOADED` with the shared `WorldListener`
- `PlayerEvents.COPY` (old and new player object during a respawn, after entity data was copied) and `PlayerEvents.RESPAWNED`
- `EntityEvents.JOINED_WORLD` for every entity kind (spawned, loaded with its chunk, or arriving from another dimension)
- New transformation rules: `poly:world_loaded`, `poly:world_saving`, `poly:world_unloaded` (call redirect of `ServerLevel.close()` in `stopServer`), `poly:server_stopped`, `poly:player_respawned`, `poly:entity_joined_world` (call redirect, because `ServerLevel.EntityCallbacks` is package-private), `poly:player_death`; hooks in the new `LifecycleHooks`
- `GameTestContext.createConnectedMockPlayer`, `respawn`, `disconnect`: a player that joins over an in-memory connection and respawns through the client's respawn request
- Fixed: `EntityDataKey` data of a respawned player was lost, because entity data was kept in a map that compares entities by entity ID and the game hands the old ID to the new player object; it is now keyed by identity
- Fixed: `EntityEvents.DIED` never fired for server players (`ServerPlayer.die` does not call `LivingEntity.die`), and could not fire again for a respawned player for the same ID reason
- native-showcase-mod: `LifecycleContent` (respawn counter in entity data, lifecycle log lines checked by `nativeApiGameTests`) and 2 game tests

### Tags

- Tag API (`dev.polymodloader.api.tag`): `TagKey` (`block`, `item`, `entityType`), `TagRegistry`, `TagView` (`contains`, `entries`) from `WorldView.tags()`, and `WorldView.isBlockIn`, `EntityView.isIn`, `ItemStackRef.isIn`. A tag of the wrong kind is refused with `IllegalArgumentException`
- `ContentRegistrar.addToTag(tag, entries...)` writes `replace: false` tag files with optional entries to the generated data pack; entries that are not registered when the registries freeze are reported with the new code `PLEXUS-CONTENT-007` and left out
- native-showcase-mod: `TagContent` (`#native_showcase:warded` now drives the warded block's protection, `#native_showcase:sparkly`, the warded block added to `#minecraft:mineable/pickaxe`) and 2 game tests

### Mod creative tabs

- `ContentRegistrar.creativeTab(path, CreativeTabDefinition)` declares a mod's own tab with an icon and entries (mod or game items), titled `itemGroup.<mod id>.<path>`. The game's tabs through the `CreativeTab` enum work as before
- Mod tabs go on extra pages of the creative screen (ten per page; the game's right-hand tabs stay on every page) with page buttons above the tabs. New rules: `poly:creative_tab_pages` (the game's position check does not know pages; Poly Mod Loader checks per page instead when mod tabs exist), client-only `poly:client_creative_tabs_clicked`/`_released`/`_hovered`/`_drawn` (call redirects of `CreativeModeTabs.tabs()`) and `poly:client_creative_page_buttons`
- Entries or icons that are not registered items when the registries freeze are reported with the new code `PLEXUS-CONTENT-008` and left out
- New unit test `BuiltInRulesTest` (poly-game-v26_2) plans and applies every built-in rule to the real 26.2 classes for the client and the dedicated server and checks that every inserted call reaches a public static hook with the exact descriptor, and that hook classes resolve their private accessors. This covers client-only rules without opening a window
- The look of the paged creative screen (button placement, tab drawing) has not been checked by a person yet; no window-opening task was run
- native-showcase-mod: a "Native Showcase" tab

### Item tooltips

- `ClientEvents.ITEM_TOOLTIP` with `ItemTooltipListener` and `TooltipLines` (read, add, insert, remove plain-text lines; section-sign formatting codes work), fired on the client thread after the game's lines; not for tooltips the game hides. New client-only rule `poly:client_item_tooltip` (return hook of `ItemStack.getTooltipLines`), covered by `BuiltInRulesTest` and `ItemTooltipsTest`; the drawn tooltip was not looked at (no window-opening task was run)
- native-showcase-mod: items in `#native_showcase:sparkly` show "Sparkly" under their name

## 0.1.0-alpha.2 — 2026-10-21 (공개하지 않음, 내용은 0.1.0-alpha.3에 포함)

### 설치 프로그램, 첫 Poly 모드 튜토리얼, 라이선스, 배포 자동화 (2026-10-21)

- 플레이어용 설치 프로그램 `PolyModLoader-<버전>.jar`·`.exe`: Minecraft Launcher에 "Poly 모드 로더 26.2" 프로필을 추가하고 `mods/` 폴더를 만듭니다. 창과 명령줄(`install`, `uninstall`)을 모두 지원하고, `.exe`는 런처가 받아 둔 Java로 실행됩니다(ADR-0017)
- `poly.gameJar`가 없으면 클래스 경로에서 게임 jar를 찾습니다(런처 프로필 실행). 찾지 못하면 `PLEXUS-BOOTSTRAP-006`
- `:poly-bootstrap:launcherProfileTest`: 설치 jar로 새 런처 폴더에 설치하고, 런처와 같은 방식으로 프로필을 실행해 월드 접속까지 확인
- "Poly 모드": Poly 모드 로더의 Native API로 만든 모드를 부르는 이름(Fabric 모드·Forge 모드처럼). 문서와 메시지를 이 이름으로 통일
- 튜토리얼 "첫 Poly 모드 만들기"를 새 예제 [Crystal Garden](examples/crystal-garden)으로 다시 씀: 자라는 블록(블록 상태·블록 엔티티), 엔티티 데이터·월드 저장소, 명령어·권한, 접속 확인, 블록 엔티티 그리기·HUD·키, 게임 테스트 4개
- 라이선스: PolyLoader Non-Commercial License 1.0(비상업적 사용·수정·배포 허용, 상업적 이용 제한, 자동 분석·AI 재구현을 파생물로 정의). 제3자 고지 `THIRD_PARTY_NOTICES.md`. 모든 jar의 `META-INF`에 둘 다 들어갑니다
- 쓰지 않던 빈 `vml-*` 폴더와 `templates/vml-mod-template` 삭제

### Fabric Loader 런타임 API (2026-10-21)

- Fabric 모드에 `FabricLoader.getInstance()`를 제공합니다: 모드 조회(Poly 모드 포함), `ModMetadata`(`custom` 값 포함), `ModContainer`·`ModOrigin`, 모든 키의 진입점, `ObjectShare`, 설정 폴더, 실행 환경·인수(ADR-0016)
- 언어 어댑터: `languageAdapters`를 선언한 모드가 어댑터를 제공하고, 그 어댑터를 쓰는 모드는 그 모드를 필요로 합니다(`fabric-language-adapter:<이름>`). 기본 어댑터는 클래스·정적 필드·정적 메서드를 지원합니다
- 브리지 jar는 Fabric Loader 본체 대신 공개 API와 그 닫힘만 담습니다(Apache-2.0 고지 포함). `getGameInstance`·`getMappingResolver`를 쓰는 모드는 링크 검사가 막습니다(`PLEXUS-COMPAT-111`). 로더 런타임 패키지에서 실제로 없는 클래스도 이제 막습니다. 브리지 준비 실패는 `PLEXUS-COMPAT-003`
- 새 시나리오 `fabricLoaderApi`와 테스트 모드 3개. 실제 모드 묶음에서 로드 가능한 외부 모드가 3개에서 17개로 늘었고(`placeholder-api`, `fabric-language-kotlin`과 Kotlin 라이브러리 13개 포함), 이 상태로 게임 테스트 서버가 정상 시작합니다

### Fabric 중첩 jar (2026-10-21)

- Fabric `jars`(jar-in-jar)를 풀어 각각 하나의 모드로 판정합니다. 여러 겹 중첩도 따라가고, `.poly/nested-jars/`에 내용 해시로 저장합니다. 바깥 모드가 로드될 때만 안쪽도 로드되고(`PLEXUS-COMPAT-121`), 같은 모드의 사본은 하나만 씁니다(Native > 직접 설치 > 최고 버전, `122`). 출처 표시는 `120`, 없거나 읽을 수 없는 중첩 jar는 `123`, 일부만 로드되는 바깥 모드 경고는 `124`입니다(ADR-0015)
- 중첩 jar 자체로 차단하던 `PLEXUS-COMPAT-103`은 폐기
- 새 시나리오 `nestedJars`와 테스트 모드 4개. 실제 모드 묶음에서 중첩 모드 142개를 새로 판정(예외·크래시 0건). 로드 가능한 직접 설치 모드는 `fabric-api` 하나뿐이며, 하위 모듈은 44개 중 1개만 로드됩니다(`124`)

### 로더를 넘는 의존성, 시작 전 링크 검사, 실제 모드 호환성 테스트 (2026-10-21)

- 서로 의존하는 모드: Poly 모드가 Fabric 모드에, Fabric 모드가 Native·Fabric 모드에 의존할 수 있습니다(`provides` 별칭 포함). 엔트리포인트는 로더를 가리지 않고 의존 대상이 먼저 돕니다(ADR-0014)
- Fabric 의존성은 Fabric Loader의 버전 해석기로 판정합니다. `minecraft`·`java`·`fabricloader` 조건도 이제 확인하므로, 다른 Minecraft 버전용 Fabric 모드는 로드되지 않습니다
- 차단 연쇄: 필요한 모드가 없음·차단됨·버전 불일치(`PLEXUS-COMPAT-114`), `breaks`(`115`), `conflicts` 경고(`116`), 중복 ID(`117`). 각 모드가 모든 이유를 받습니다. Poly 모드가 차단된 외부 모드에 의존하면 `PLEXUS-DEPENDENCY-009`. 다른 모드 의존 자체를 차단하던 `PLEXUS-COMPAT-104`는 폐기
- 시작 전 링크 검사(`ModLinkVerifier`): 로드하려는 외부 모드가 이 게임 버전에 없는 Minecraft 멤버(`112`), 제공하지 않는 Fabric Loader 런타임(`111`), 없는 JDK 클래스·읽을 수 없는 클래스 파일(`118`), 없는 엔트리포인트(`119`)를 쓰면 게임 도중이 아니라 시작 전에 제외합니다
- 크래시 대신 진단: 깨진 jar(`PLEXUS-DISCOVERY-003`), NeoForge 라이브러리 jar(`PLEXUS-COMPAT-205`), 형식이 틀린 `fabric.mod.json`·`mods.toml` 값, 예외를 던지는 브리지(`PLEXUS-COMPAT-002`)를 그 파일만 제외하고 계속 판정합니다
- 실제 모드 호환성 테스트 `compatibilityCorpus`: Modrinth에서 26.2용 인기 모드 124개(Fabric·NeoForge·Forge 각 상위 40개와 필수 의존 모드)를 SHA-512로 고정한 목록(`poly-bootstrap/compat/mod-corpus-26.2.json`)으로 받습니다. 클라이언트·서버에서 모드 하나씩과 전부 함께 판정하고, 게임 테스트 서버에서도 실행합니다. 결과: 판정 예외·크래시 0건, 로드 가능 0개(Mixin·FML 필요). COMPATIBILITY.md
- 새 시나리오 `dependencyCrossLoader`, `dependencyBlockedChains`와 테스트 모드 10개([test-mods/README.md](test-mods/README.md))
- 고친 문제: `placeholder-api`처럼 Fabric Loader 런타임을 쓰는 라이브러리가 로드되어 게임 도중에 실패할 수 있던 문제. NeoForge 라이브러리가 "모드 아님"으로 보고되던 문제. 문서의 `PLEXUS-COMPAT-110` 설명 오류(엔트리포인트 예외가 맞음)
- `build-logic`: Java가 OS 인증서 저장소의 루트만 신뢰하는 PC(HTTPS 검사 소프트웨어 등)에서도 `modCorpus`가 받도록, Windows에서는 Windows 신뢰 저장소도 함께 신뢰(`SystemTrustedTls`)

### 모드 제작 도구 (2026-10-21)

- `newPolyMod`(Poly 모드 로더 저장소 루트): `-PmodId=ruby_mod [-PmodName=… -PmodPackage=… -PmodDir=…]`로 템플릿에서 새 모드 프로젝트를 만들고 모드 ID·이름·패키지·엔트리포인트 클래스·프로젝트 이름을 모두 바꿈
- `dev.polymodloader.mod` 플러그인의 `polyResources { item("ruby"); block("ruby_block") { minedWith = "pickaxe" } }`: 아이템 정의·모델·블록 상태·전리품·영어 이름·도구 태그를 빌드 때 생성(`generatePolyResources`). 직접 쓴 파일이 이기고, `lang/en_us.json`과 도구 태그는 합침
- `checkPolyResources`(`check`에 포함): 게임이 건너뛰는 경로, JSON 문법, 없는 모델·텍스처, 빠뜨린 네임스페이스, 잘못된 번역 값을 게임을 켜기 전에 모두 보고. 새 오류 코드 `PLEXUS-RESOURCE-004`~`009`
- 모드 템플릿: 아이템 JSON 3개를 `polyResources`로 바꾸고 블록 하나와 블록 게임 테스트를 추가

### 힙 고정 틱 측정, 클라이언트 프레임 벤치마크 (2026-10-21)

- `tickBenchmark -PtickBenchmarkHeap=2g`: 두 변형에 같은 고정 힙을 주고 GC 직후 힙도 비교(측정 3). 작업 부하를 돌 대신 유리로 채워 조명 계산 경쟁을 없앰
- `:poly-bootstrap:frameBenchmark`: 바닐라 대 Poly 모드 로더 클라이언트 프레임 시간(`Minecraft.runTick`) p50/p95/p99 비교
- `frameBenchmark`: 게임 창을 닫은 뒤 다음 창을 열기 전에 기다림(기본 20초, `-PframeBenchmarkCooldown`), 실행마다 결과를 `runs.jsonl`에 바로 기록. 개발 PC(NVIDIA 노트북 GPU)가 창을 연달아 다시 여는 순간 디스플레이 드라이버 오류(버그체크 0xD1)로 재부팅된 뒤 추가
- 첫 클라이언트 프레임 시간 측정(측정 4): 개발용 모드를 함께 넣은 Poly 모드 로더가 바닐라보다 프레임 p50이 0.14ms 김(측정된 저하), p95·p99는 편차 안. PERFORMANCE.md

### 서버 틱·힙·GC 측정 (2026-10-21)

- `:poly-bootstrap:tickBenchmark`: 바닐라와 Poly 모드 로더를 같은 부하(바닐라에서도 도는 데이터 팩)로 번갈아 실행해 서버 틱 시간 p50/p95/p99·50ms 초과 비율, 피크 힙, GC 횟수·정지 시간을 비교. 결과는 PERFORMANCE.md
- `tools/tick-probe`: 틱 메서드를 호출마다 재는 측정용 Java 에이전트(JDK Class-File API, 양쪽에 똑같이 붙임)
- 시작 시간 벤치마크와 실행 명령을 함께 쓰도록 정리(`BenchmarkLaunch`)

### 변환 엔진: 순서 계약, call-site 변경, 접근 확대, 캐시 상한 (2026-10-21)

- 같은 메서드를 고치는 규칙은 `after`가 하나의 순서를 정하면 함께 적용(시작 훅·반환 훅은 선언 순서대로 실행). 상수 교체와 같은 호출을 바꾸는 규칙 둘은 여전히 함께 쓸 수 없음 (ADR-0013)
- 새 동작 `RedirectCall`: 메서드 안의 특정 호출(모두 또는 n번째)을 정적 훅으로 바꿈
- 접근 확대 `AccessWidening`(Fabric access widener와 같은 뜻: `accessible`, `extendable`, `mutable`), 대상이 없으면 `PLEXUS-TRANSFORM-010`
- `poly.mod.json`: `transforms`에 `invoke_hook_at_head`·`invoke_hook_before_return`·`redirect_call`과 `after`, 새 필드 `accessWidenings`(권한 `internal.callsite.intercept`, `internal.member.access`), 잘못된 접근 확대는 `PLEXUS-METADATA-016`
- 변환 캐시 크기 상한(기본 256 MiB, `-Dpoly.transformCacheMaxMegabytes`), 가장 오래 쓰지 않은 항목부터 정리
- `transform-demo-mod`: 내장 규칙 뒤에 순서를 선언한 call-site 변경과 필드 접근 확대 예제

### 셰이더 텍스처·모드 유니폼, 상태별 블록 모델 (2026-10-21)

- 모드 셰이더 파이프라인에 텍스처(`ShaderPipelineDefinition.Builder.texture`, `Sampler0`~`3`)와 텍스처 좌표(`VertexSink.vertex(x, y, z, u, v, argb)`)
- 모드 유니폼(`Builder.uniform`, `ShaderUniform`): std140 블록 `ModUniforms`, 매 프레임 렌더 스레드에서 값을 올림, 잘못된 값은 `PLEXUS-CLIENT-007`. 새 변환 규칙 `poly:client_shader_uniforms`(`RenderPass.setPipeline`)
- 블록 엔티티 그리기의 상태별 블록 모델(`BlockEntityCanvas.block(BlockStateView, …)`, `defaultState`), 상태 사본 `BlockStateView.with`
- 고친 문제: 깨끗한 체크아웃(`build/` 없음)에서 버전 모듈 컴파일이 실행 사양 파일을 찾지 못해 실패하던 문제

### 이름 변경: Poly 모드 로더 (2026-10-21)

- 프로젝트 이름을 Void Mod Loader(VML)에서 Poly 모드 로더로 바꿈. 패키지 `dev.polymodloader`, 모듈 `poly-*`, 메타데이터 `poly.mod.json`, 오류 코드 `POLY-*`(번호와 의미는 그대로), 모드 ID `poly`, 보고서 폴더 `.poly/`. 전체 대응표는 ADR-0012

### 문서 사이트와 API 레퍼런스 (2026-10-21)

- `site/`를 Docusaurus 3 문서 사이트로 바꿈: 시작하기, Native API, 테스트, 레퍼런스, 기여 섹션, Minecraft 버전별 문서 드롭다운, 오프라인 검색(한국어 포함), 버전 값 한 곳(`site/src/versionInfo.js`)
- API 레퍼런스: `./gradlew apiReference`가 공개 API의 Javadoc에서 패키지별 페이지를 만듦(모든 형식과 멤버의 시그니처·설명·인자·반환값·예외)

### 여러 Minecraft 버전 지원 구조 (2026-10-21)

- 지원 버전 목록 `gradle/minecraft-versions.properties`(버전, 기본 버전, 버전별 Java). 버전 카탈로그의 `minecraft` 항목은 없앰
- 버전마다 어댑터·게임 계층 모듈을 목록에서 자동으로 포함하고, 버전별 jar와 Java로 컴파일
- `-PpolyMinecraft=<버전>`으로 실행·검증 버전 선택. 모드 프로젝트는 `gradle.properties`의 `polyMinecraft`
- `./gradlew newMinecraftVersion -Pfrom=<버전> -Pto=<새 버전>`: 가장 가까운 버전의 모듈을 복사하고 이름을 바꿈. `./gradlew minecraftVersions`: 지원 버전 목록
- `poly.mod.json`의 `"minecraft"`가 와일드카드(`26.*`)와 범위(`>=26.2 <27`)를 받음. Native 예제와 템플릿은 `26.*`
- 버전 어댑터가 여러 핫픽스 버전을 맡을 수 있음(`GameVersionAdapter.gameVersions()`)

### Native API 4단계 (2026-10-20)

- 묶음 A: 엔티티 데이터 옵션(추적자 동기화, 버전·마이그레이션), 모든 종류 파일의 리로드 리스너(`onDataFiles`/`onAssetFiles`), `PlayerEvents.LOGIN_CHECK`, 월드 백업 개수 제한
- 묶음 E: 접속 준비 단계의 교환(`configurationExchange`: 서버 요청, 클라이언트 답, 서버 검사와 거절, 대기 시간)
- 묶음 D: 월드에 그리기(`worldPainter`: 선·상자·점·글자·셰이더 사각형), 블록 엔티티 그리기의 블록 모델(`BlockEntityCanvas.block`)과 셰이더 사각형, 모드 코어 셰이더 파이프라인(`shaderPipeline`)
- 묶음 C: 코드 배치 기능(`feature`, `FeaturePlacement`), 노이즈 지형에 끼우는 코드 density function(`densityFunction`), 코드 구조물(`structure`, `StructureDefinition`)과 생성 팩의 configured/placed feature·structure·structure_set
- 고친 문제: `addFeature`로 바꾼 바이옴을 쓰는 노이즈 차원에서 기능 배치 중 게임이 멈추던 문제(생성기의 기능 색인을 다시 만듦)
- 묶음 B: 블록 모양·충돌 모양(`BlockShape`, 상태별·방향별), 나는 몹과 헤엄치는 몹(`flying`, `swimming`: 길찾기·이동 제어·배회 목표), 몹 모델 키프레임 애니메이션(`KeyframeAnimation`, `ALWAYS`/`WHILE_MOVING`/`ON_DEMAND`, `MobView.playAnimation`)
- 고친 문제: `custom_goal_seeks_glow_block` 게임 테스트가 약 10번에 1번 실패하던 문제(목표 블록이 탐색 반경 끝에 있었음)

### Native API 3단계 (2026-10-19)

- 묶음 A(콘텐츠 심화): 이름 블록 속성(`choice`), 상태별 빛, 칸 배치 메뉴와 진행 막대, 아이템 데이터 컴포넌트와 실제 스택 참조(`ItemStackRef`), 투사체, 자연 스폰
- 묶음 B(게임플레이): 몹별 AI 목표(`AiGoal`, `MobView`), 속도·방향·중력·탑승 API와 조종 가능한 탈것 몹, 피해량 수정(`MODIFY_DAMAGE`), 발전 과제 트리거와 부여·취소
- 묶음 C(월드): 코드 바이옴(생성 팩에 기록), 코드 지형 생성기(`TerrainGenerator`), 청크 강제 로드, 청크 로드·언로드 이벤트, `biomeAt`. 생성 팩 버전을 내용 해시로 정함
- 묶음 D(클라이언트 그리기): 몹 상자 모델과 부품 애니메이션, 블록 엔티티 그리기(아이템·글자), 모드 파티클 종류, 시야각 이벤트·시점 전환, 모드 후처리 셰이더, 동적 텍스처와 `HudCanvas.drawTexture`
- 묶음 E(리소스·네트워크·운영): 데이터·에셋 리로드 리스너, 엔티티 데이터(저장·리스폰 유지·본인 동기화), 저장소 버전·마이그레이션·클라이언트 동기화, 블록 엔티티 데이터 버전, 권한 노드·공급자, 클라이언트 접속·퇴장 이벤트와 `leaveWorld`, 모드가 바뀐 월드의 자동 백업, 게임 테스트 공간 `TestArea`
- 고친 문제: 모드 블록 상태가 게임의 상태 번호 표에 들어가지 않아 클라이언트로 보낼 수 없던 문제(1단계부터 있던 결함)

### Native API 2단계 (2026-10-19)

- 블록 상태 속성, 블록 엔티티(데이터·틱·동기화), 상자형 인벤토리, 월드 저장소, 작업 예약, `WorldEvents.READY`
- 몹 타입(AI 목표·속성·생성 알·렌더러), 상태 효과, 게임 규칙, 사운드, 파티클, 피해 취소·사망 이벤트
- 모드 팩 `KnownPack` 표시: 데이터 레지스트리(월드 생성·차원·피해 유형)를 안정적으로 사용. 바이옴 기능 추가, 차원 이동
- 모드 화면(Screen)과 위젯, `ModContext.configDirectory()`
- 변환 엔진: 원시형 반환 메서드의 `RETURN_IF_NON_NULL`

### Native API 1단계 (2026-10-19)

- Native API(`poly-game-api`, 모두 `PREVIEW`)
  - 블록·아이템·음식·창작 탭
  - 월드·엔티티·플레이어 뷰
  - 플레이어·블록·클라이언트 이벤트
  - 명령어, 네트워크 페이로드 채널, 키 바인딩, HUD 레이어
  - 게임 내 테스트
- 모드 jar의 `assets/`·`data/`를 필수 리소스·데이터 팩으로 자동 추가
- 게임 계층 `poly-game-v26_2`: Minecraft 26.2 jar에 컴파일되고 게임 클래스로더가 로드(ADR-0010)
- 변환 동작 추가
  - `InvokeHookAtHead`(인수 전달, 취소·조기 반환)
  - `InvokeHookBeforeReturn`(인수·반환값 전달, 매개변수 재할당 시 거부)
- Gradle
  - `poly.minecraft-compile` 플러그인 추가
  - 모드 프로젝트용 `gameTests` 작업 추가
  - 모드 플러그인에 FabricMC 저장소를 추가해, 템플릿에서 `polyRuntime`을 해석하지 못하던 문제 수정
- 예제 `native-showcase-mod`, 템플릿에 아이템·게임 테스트 예시

## 0.1.0-alpha.1 — 2026-10-19 (개발자 미리보기)

Minecraft 26.2 / Java 25 대상 첫 미리보기입니다. 모든 공개 API는 `PREVIEW`입니다.

- 부트스트랩, 변환 클래스로더, 로딩 파이프라인(검색 → 메타데이터 → 의존성 → 시스템 충돌 → 변환 계획 → 시스템 등록 → 엔트리포인트 → 게임 → 종료)
- `poly.mod.json` 스키마 1: 엔트리포인트, 의존성, 충돌, 권한(`capabilities`), 시스템 교체, 변환 선언
- 시스템 교체 `poly:game_brand`, 서버 생명주기 이벤트
- 변환 엔진: 사전 계획, descriptor·바이트코드 사전조건, 충돌 거부, 진입 후크, 해시 기반 캐시
- 로더 브리지: Fabric 엔트리포인트 실행(Experimental), Fabric·NeoForge·Forge 기능별 진단
- 개발 도구: `dev.polymodloader.mod` Gradle 플러그인, 모드 템플릿, 실제 게임 검증 작업, 혼합 로더 행렬, 시작 시간 벤치마크

알려진 제한은 `docs/sprints/PHASE_0*.md`의 "남은 제한"과 `docs/COMPATIBILITY.md`에 있습니다.
