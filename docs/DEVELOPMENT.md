# Building, running and testing

This page adds to [DEVELOPING.md](../DEVELOPING.md), which covers setup, the module tree, coding rules and pull requests. Here you find the full list of verification tasks and what each one needs, the test mods and mod sets, how a Minecraft version is added, and how to try a local build in a mod project.

Commands use Windows syntax. On Linux and macOS, write `./gradlew` instead of `.\gradlew.bat`.

## Choosing the Minecraft version

A build runs the game for one version at a time. The default is 26.3. `gradle/minecraft-versions.properties` holds the list and the default.

```powershell
.\gradlew.bat minecraftVersions
.\gradlew.bat :plexus-bootstrap:compatibilityMatrix "-PplexusMinecraft=1.20.4"
```

Quote `-P` arguments that contain a dot in PowerShell. Without quotes it splits them at the dot.

The modules of every supported version are compiled in every build. `-PplexusMinecraft` picks the version that is run, and the one the test mods are built for. The hotfixes 26.1.1 and 26.1.2 can be picked too; they run on the 26.1 modules.

Versions before 26.1 are obfuscated. The build remaps their game jar to Mojang's names on your computer and keeps the result in the Gradle cache. Do not commit or share Minecraft jars, mappings or remapped jars.

## Before you start a game task

- The first run downloads Minecraft, and for some tasks Forge, NeoForge or mods from Modrinth. "Network" below means that a run can download files.
- "Headless" tasks open no window and need no display. "Window" tasks open the real client. Run them one at a time, after the headless ones pass.
- Development clients use an offline account, so errors about Realms or online servers in the log are expected.
- `runServer` needs you to accept the Minecraft EULA in `run/server/eula.txt`. No task accepts it for you. The dedicated server checks stop at the EULA step, and the game test server does not ask for it.

## Checks without the game

| Task | What it does |
| :--- | :--- |
| `check` | Compiles all modules with warnings as errors, checks formatting, runs unit and integration tests |
| `-p build-logic check` | The same for `build-logic`. The root `check` does not include it, so run it when you change that folder |
| `spotlessApply` | Fixes formatting. Commit formatting changes apart from other changes |
| `:plexus-installer:installerDistributions` | Builds the installer jar |
| `:plexus-installer:installerJava17Test "-PplexusJava17=<folder>"` | Runs the installer's tests on the Java 17 runtime in that folder |

## Game tasks

All tasks in this section belong to `:plexus-bootstrap` unless another module is named, and all need the network on the first run.

### Headless

| Task | What it checks | Minecraft versions |
| :--- | :--- | :--- |
| `serverBootSmokeTest` | A dedicated server boots through Plexus Mod Loader, up to the EULA step | All |
| `worldCreateSaveTest` | World creation, game tests and saving on Mojang's game test server | All |
| `nativeApiGameTests` | The in-game tests of `examples/native-showcase-mod` | All |
| `gameTests "-PplexusTests=<mod id>:*"` | The game tests you select; `*:*` selects all | All |
| `compatibilityMatrix` | Small test mods of every loader, alone and mixed, dependencies across loaders, and regressions. On 26.x it includes the Forge on NeoForge scenarios | All; the set of scenarios depends on the version |
| `compatibilityCorpus` | Real mods from Modrinth (see [Mod sets](#mod-sets)) | All; the set of scenarios depends on the version |
| `forgeWorldTest`, `neoForgeWorldTest` | Forge or NeoForge itself, with a world saved | Those with a Forge or NeoForge release (no NeoForge on 1.20.1) |
| `forgeGameTest`, `forgeServerBoot`, `forgeFabricGameTest`, `neoForgeGameTest`, `neoForgeServerBoot`, `neoForgeFabricGameTest` | Forge and NeoForge with test mods written for 26.2 | 26.2 only |
| `:plexus-installer:serverInstallTest` | Installs a dedicated server from the installer jar and starts it, also with Forge, Quilt and NeoForge mods. `-PserverInstallMinecraft` picks its version | All |

### Window

| Task | What it does | Minecraft versions |
| :--- | :--- | :--- |
| `runClient` | Starts the client for a manual check | All |
| `clientWorldReloadTest` | Opens the world saved by `worldCreateSaveTest` in the client | All |
| `corpusFabricClient`, `corpusQuiltClient`, `corpusForgeClient`, `corpusNeoForgeClient` | Enters a world with the real mods of one loader, runs it, then saves and quits | Those with a release of the loader |
| `corpusForgeOnNeoForgeClient` | The same for Forge mods beside NeoForge | 26.1 to 26.3 |
| `launcherProfileTest`, `launcherProfileForgeTest`, `launcherProfileNeoForgeTest` | Installs into a new launcher folder and starts the game the way the launcher does | Those with a release of the loader |

`plexus-bootstrap/build.gradle.kts` defines more scenarios than this page lists. To run one scenario of the matrix or the corpus alone, use its own task name, for example `:plexus-bootstrap:matrixFabricOnly`.

## Mod sets

`compatibilityCorpus` runs popular mods from Modrinth. The files `plexus-bootstrap/compat/mod-corpus-*.json` list them per Minecraft version, and the mods are downloaded, not stored in this repository.

- On 26.1 to 26.3 the task covers Fabric, Quilt, Forge, NeoForge and mixed sets.
- Before 26.1 it covers the Fabric set, Fabric beside Forge where a scenario exists, and the Quilt set. The Forge and NeoForge sets of those versions run with their own tasks, such as `corpusForge`, `corpusForgeServer`, `corpusNeoForge`, `corpusNeoForgeServer` and `corpusFabricNeoForge`.
- For 26.2 and 26.1 many scenarios also check exact numbers of loaded and refused mods. For other versions they check that the game starts, saves the world and stops cleanly.
- On Linux without a display, `corpusFabricNeoForgeClientBootstrap` is skipped and the log says so. A skipped scenario has not passed.
- `-PmodCorpusRefresh` looks up the mods again and rewrites the list, and `-PmodCorpusTop=<n>` sets how many mods per loader it takes (default 40). Expect the exact counts to change after a refresh.

[COMPATIBILITY.md](COMPATIBILITY.md) says what the results mean for players.

## Test mods and examples

- [`test-mods/`](../test-mods/README.md) holds small mods that each reproduce one case. Its README lists the case and the expected result. Most are written for 26.2; the root build puts the selected version into their metadata, so the same mods check every version.
- `examples/` holds complete Plexus Mods. `minimal-native-mod`, `custom-system-mod`, `transform-demo-mod` and `native-showcase-mod` are part of this build.
- [`examples/crystal-garden`](../examples/crystal-garden/README.md) is a separate Gradle project with its own wrapper, and the root `check` does not build it. To test it against your changes, publish to Maven Local as below, then run in its folder:

```powershell
.\gradlew.bat build gameTests "-PplexusTests=crystal_garden:*" -PplexusLocalSdk
```

## Using a local build in a mod project

```powershell
.\gradlew.bat publishToMavenLocal
.\gradlew.bat -p build-logic publishToMavenLocal
```

Both commands are needed: the second publishes the Gradle plugin that mod projects apply. Add `-PplexusLocalSdk` to the commands of the mod project, so that it looks in Maven Local first.

`publishSdk` is a different task. It writes a complete Maven repository for mod developers to `.plexus/sdk-maven`, or to the folder given with `-PplexusSdkRepo=<folder>`, and checks it.

`newPlexusMod -PmodId=<id>` creates a mod project from `templates/plexus-mod-template`. `-PmodName`, `-PmodPackage` and `-PmodDir` are optional.

## Tests against real Forge and NeoForge jars

Some unit tests compare Plexus Mod Loader's rules with the game jars that the Forge and NeoForge installers produce. Those jars cannot be in the repository, so `check` skips these tests. `realJarTests` runs them, and stops before any test when a property is missing. Each property is a path, except `neoForgeSide`.

| Task | Properties |
| :--- | :--- |
| `:plexus-game-v26_1:realJarTests`, `:plexus-game-v26_2:realJarTests`, `:plexus-game-v26_3:realJarTests` | `-PneoForgePatchedClient`, `-PneoForgePatchedServer`: the game jars patched by NeoForge's installer. Set `-PplexusMinecraft` to the same version |
| `:plexus-bridge-forge:realJarTests` | The eleven properties below |

| Property of `:plexus-bridge-forge:realJarTests` | Value |
| :--- | :--- |
| `forgeInstaller`, `neoForgeInstaller` | The installer jars |
| `forgeUniversal`, `neoForgeUniversal` | The universal jars |
| `forgeVanillaServer` | `server-<mc>-unpacked.jar` |
| `forgePatchedServer`, `forgePatchedClient` | `forge-<version>-server.jar`, `forge-<version>-client.jar` |
| `neoForgeVanillaJar`, `neoForgePatchedJar` | The unpatched game jar and `minecraft-<side>-patched-<version>.jar` |
| `neoForgeSide` | `client` or `server`, the side of the two jars above |
| `neoForgePatchedClient` | The patched client jar |

The comments in `plexus-bridge-forge/build.gradle.kts` say which test uses which jar.

## Adding a Minecraft version

Each version has two modules: `plexus-version-adapter-v<id>` (launch targets and transform rules) and `plexus-game-v<id>` (the Native API written with that version's game classes). `<id>` is the version with `.` and `-` replaced by `_`. Minecraft class names belong only in these modules and in the other modules with a version in their name. [Decision records](adr/README.md): ADR-0011, and ADR-0019 for obfuscated versions.

1. See what changed. The report goes to `build/reports/minecraft-version-diff/`. It does not see inlined constants or the members that transform rules target.

   ```powershell
   .\gradlew.bat minecraftVersionDiff "-Pfrom=26.3" "-Pto=<new version>"
   ```

2. Copy the closest version. The task renames packages and classes and adds the version to the list. It does not change the default version.

   ```powershell
   .\gradlew.bat newMinecraftVersion "-Pfrom=26.3" "-Pto=<new version>"
   ```

   Add `-Pjava=<feature version>` when the Java version differs, and `-Pexperimental=true` for a version that should build and run here but not appear in the installer or SDK.

3. Fix the new modules until they compile. Then check with `javap` what the compiler cannot see: the targets of transform rules, members found by reflection, and the parameters of hooks. Leave the public API in `plexus-game-api` as it is.
4. Run `check`, then `serverBootSmokeTest`, `worldCreateSaveTest`, `nativeApiGameTests` and `compatibilityMatrix` with `-PplexusMinecraft=<new version>`, and `clientWorldReloadTest` last.

A hotfix that changes nothing the modules use needs no new modules. Add it to the adapter's `gameVersions()` and to `hotfixes.<version>` in `gradle/minecraft-versions.properties`.

To see an old version's jar with Mojang's names, run `remapMinecraft "-Pminecraft=<version>"`; `-Pside=server` picks the server jar. The report goes to `build/reports/minecraft-remap/`.

When you fix a bug in one game layer, make the same change in the other versions' layers.

## Benchmarks

| Task | Measures | Window |
| :--- | :--- | :--- |
| `startupBenchmark` | Start time, vanilla and Plexus Mod Loader | No |
| `tickBenchmark` | Server tick time and memory. `-PtickBenchmarkHeap=2g` fixes the heap for memory comparisons | No |
| `frameBenchmark` | Client frame time. It opens many windows in a row, with a pause of 20 seconds between them (`-PframeBenchmarkCooldown`) | Yes |

`startupBenchmarkFabric`, `startupBenchmarkForge`, `startupBenchmarkNeoForge`, `startupBenchmarkQuilt` and the matching `tickBenchmark*` tasks add real mods on the Plexus side only, so they do not compare Plexus Mod Loader with those loaders. State a performance gain only with measurements from before and after the change.
