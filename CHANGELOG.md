# Changelog

## Unreleased

### Native API: after every mod is initialised (2026-10-22, ADR-0022)

- New event `LifecycleEvents.MODS_INITIALIZED` (`ModsInitializedListener`, PREVIEW): once, on the main thread, after Minecraft's bootstrap when every mod has run its initialisers, including Fabric mods, which initialise where Fabric Loader runs them. It comes at the same point when no Fabric mod is installed. A Poly Mod that uses a Fabric mod waits for it here; its entrypoints still run before the game starts
- `dependencyCrossLoader`: `native_addon` sees the Fabric library "not ready" in its entrypoint and ready in this event. The `native-showcase-mod` example uses it

## 0.1.0-alpha.9 — 2026-10-22

### Highlights

- The installer can now set up a dedicated server. Choose "Server" and a folder; it downloads Mojang's server and writes `run.bat`, `run.sh` and `polyloader-server.jar`. You still accept Minecraft's EULA yourself.
- The download page has a way to support PolyLoader on GitHub Sponsors.

### 주요 변경

- 설치 프로그램으로 전용 서버도 설치할 수 있습니다. "서버"와 폴더를 고르면 Mojang 서버를 받고 `run.bat`, `run.sh`, `polyloader-server.jar`를 만듭니다. Minecraft EULA 동의는 직접 합니다.
- 다운로드 페이지에서 GitHub Sponsors로 PolyLoader를 후원할 수 있습니다.

### Server install (2026-10-22)

- `ServerInstaller` (window: "Server"; command line: `install-server [--dir] [--minecraft] [--max-memory] [--min-memory]`): finds the version in Mojang's version manifest, downloads the version JSON and the server bundler checked by SHA-1, extracts the bundled server jar and libraries to `versions/` and `libraries/` checked by the bundler's SHA-256 (the bundler's own layout), and copies the PolyLoader jars to `libraries/`
- `polyloader-server.jar` holds only a manifest: `Main-Class` is the new `PolyServerMain` (`PolyLauncherMain` with the launch target defaulting to `dedicated_server`), and `Class-Path` lists every jar, so `java -jar polyloader-server.jar nogui` works on any host. `ClassPathGameJarLocator` now follows manifest `Class-Path` entries, as the JVM does, to find the game jar
- `run.bat` and `run.sh` carry the memory setting; `mods/` is created. The installer never writes `eula.txt`: the first start stops at Minecraft's EULA check. Installing again keeps worlds, settings, mods and `eula.txt`
- New check `:poly-installer:serverInstallTest`: installs a server with the installer jar (network) and starts it through PolyLoader up to the EULA check. Forge mods on an installed server are still left out (`POLY-COMPAT-206`), as on the client

### Website (2026-10-22)

- Download page: a "Support PolyLoader" box linking to GitHub Sponsors, and a footer link. The URL is `POLY_SPONSOR_URL` (default `https://github.com/sponsors/xyrz47-spec`)
- Install guide: the dedicated server section describes the server install

## 0.1.0-alpha.8 — 2026-10-22

### Highlights

- A Forge mod now runs through PolyLoader in our tests: Forge creates it, runs its setup event and registers its item, next to a Poly mod in the same game. An installed PolyLoader does not load Forge mods yet.

### 주요 변경

- Forge 모드가 이제 PolyLoader 위에서 실행됩니다(테스트 환경). Forge가 모드를 만들고 설정 이벤트를 실행하고 아이템을 등록하며, 같은 게임에서 Poly 모드도 함께 동작합니다. 설치한 PolyLoader에서 Forge 모드가 로드되는 것은 아직입니다.

### Forge mods through FML (2026-10-22, ADR-0021 G4)

- FML sees exactly the Forge mods PolyLoader found: their jars are resources of the game class loader, where FML's `ClasspathLocator` finds them. FML's own mods folder scan (`ModsFolderLocator`) is left out of the BOOT layer; it read every jar in `mods/` as a Forge mod and stopped at Fabric and Poly mods as "not a Forge mod"
- New test mod `forge-hello`, written as for Forge (`@Mod`, the mod event bus, `FMLCommonSetupEvent`, a `DeferredRegister` item) and compiled against the real 26.2 game classes and Forge's API. `forgeGameTest` now runs it with a Poly mod: FML constructs it in module `forge_hello`, its setup listener sees `forge_hello:hello_item` registered, and the Poly mod works in the same run
- Build: a module not named after a Minecraft version can compile against game classes with `polyCompileMinecraft=<version>` in its `gradle.properties` (`poly.minecraft-compile`)

## 0.1.0-alpha.7 — 2026-10-22

### Highlights

- The installer is simpler: the Minecraft version, the game's memory and Install. Everything else is under "Advanced".
- MinecraftForge itself now starts through PolyLoader in our tests: Forge loads, creates a world and passes a game test. Forge mods do not load in an installed PolyLoader yet.

### 주요 변경

- 설치 프로그램을 단순하게 바꿨습니다. Minecraft 버전, 게임 메모리, 설치 버튼만 보이고 나머지는 "고급 설정"에 있습니다.
- MinecraftForge 자체가 이제 PolyLoader 위에서 시작됩니다(테스트 환경). Forge가 로드되고 월드를 만들고 게임 테스트를 통과합니다. 설치한 PolyLoader에서 Forge 모드가 로드되는 것은 아직입니다.

### Installer (2026-10-22)

- The main view shows the Minecraft version, the memory (-Xmx) and Install; the launcher folder, the profile option, starting memory, closing when done, uninstall and the log are under "Advanced" (closed). Enter presses Install

### MinecraftForge on PolyLoader's game class loader (2026-10-22, ADR-0021 G3b–G3d)

- `ForgeInstallation` prepares Forge's files on the player's PC: the installer (SHA-1 pinned per Minecraft version in `forge-releases.properties`), the libraries its `version.json` lists (each checked by SHA-1), and the game jar with Forge's binary patches, in `.poly/forge/<version>/`
- `ForgeBootModules` defines FML's BOOT layer in the game class loader. Libraries PolyLoader's class path already has are shared; `cpw.mods.modlauncher` is ModLauncher's API plus PolyLoader's own `Launcher`, `Environment` and launch (`forge-host.jar`, written from ModLauncher's public API, not copied)
- `PolyModLauncher` runs FML's services in ModLauncher's order and defines the SERVICE, PLUGIN and GAME layers in the game class loader. Launch plugins (access transformers, `RuntimeDistCleaner`, …) and transformation services become a class transformation stage. Forge's launch handler starts the game; `polyloader_server_gametest` starts Mojang's game test server, which Forge only runs outside production
- Bridge API: `GameHost` and `ModLoaderBridge.gameHost` for a loader that starts the game itself, `GameModuleLayers` for module layers. The game class loader can define layers whose classes are not transformed, expose jars as resources only, and gives module packages their manifest's version attributes (FML reads its version from them)
- `PolyRuntime` asks for the host when Forge mods are found (or `-Dpoly.forge=always`): transformation is planned against the patched jar, FML finds and loads the Forge mods, and the game starts through Forge. New codes: `POLY-COMPAT-206` (Forge's files could not be prepared, or PolyLoader's class path lacks Forge's file systems), `207` (Forge mods together with Fabric mods, not run yet), `208` (FML failed while starting)
- Java finds file systems on the class path only, so Forge's `securemodules`, `unsafe`, `JarJarFileSystems` and `roimfs` must be on PolyLoader's class path, as Forge's own shim puts them. The installed launcher profile does not have them yet, so an installed PolyLoader still leaves Forge mods out (`206`)
- On Forge's patched jar one built-in rule, `poly:server_brand`, no longer matches and is rejected; the other 70 apply. `-Dpoly.transform.disable=<rule IDs|*>` leaves built-in rules out, for diagnosing such conflicts
- New scenarios on 26.2: `forgeGameTest` (Forge's mod loading, a world, a GameTest, saving) and `forgeServerBoot` (up to the EULA check)

### Website (2026-10-22)

- Home page and introduction: "Before the game starts, PolyLoader checks your mods. Mods that cannot run are left out of the launch, with the reason in the log." (Korean: "게임을 시작하기 전 모드를 확인하고 / 실행이 불가한 모드는 로그와 함께 실행에서 제외합니다.")
- Error codes `POLY-COMPAT-206` to `208`

## 0.1.0-alpha.6 — 2026-10-22

### Highlights

- Groundwork for Forge mods: PolyLoader can now give mods the Java module setup Forge is built on. Forge mods do not run yet, and nothing changes for players.

### 주요 변경

- Forge 모드를 위한 기반 작업: Forge가 전제로 하는 Java 모듈 구성을 PolyLoader가 만들 수 있게 됐습니다. Forge 모드는 아직 실행되지 않고, 플레이어에게 바뀌는 점은 없습니다.

### Forge groundwork: modules in the game class loader (2026-10-22)

- ADR-0021 revised after reading Forge's own source jars: `fmlcore`, `javafmllanguage` and Forge itself use the JPMS game layer (services found on the layer, mod classes opened with `findModule`, module opens), so replacing only `fmlloader`'s state classes is not enough. The proposal now: the game class loader also defines the JPMS game layer for Minecraft, Forge, FML and Forge mods, and PolyLoader implements ModLauncher's service contracts. Running ModLauncher itself stays rejected (it would own the game classes). G3 is split into G3a–G3d in `docs/plans/FORGE_SUPPORT.md`, with where each Forge jar goes
- G3a: `GameClassLoader.defineModuleLayer` defines a module layer whose modules belong to the game class loader. Their classes go through PolyLoader's transformer and the bridges' stages like any other and land in their named module; `Class.forName(module, name)`, `ServiceLoader.load(layer, …)` and module resources work (`GameClassLoaderModulesTest`). Not used at run time yet; runs without modules are unchanged

## 0.1.0-alpha.5 — 2026-10-22

### Highlights

- The installer can set the game's memory: maximum (-Xmx) and starting (-Xms). It suggests a maximum that fits your PC.
- When the install is done, a notification says whether it worked, and the installer closes by itself. Click the notification to open the mods folder.
- The website is easier to read, with short lines and a gentle page transition.

### 주요 변경

- 설치 프로그램에서 게임 메모리를 정할 수 있습니다. 최대(-Xmx)와 시작(-Xms) 메모리이며, PC에 맞는 최대 메모리를 미리 골라 둡니다.
- 설치가 끝나면 설치 여부를 알림으로 알려 주고, 설치 프로그램은 저절로 닫힙니다. 알림을 누르면 mods 폴더가 열립니다.
- 웹사이트 문장을 짧은 줄로 나눠 읽기 쉽게 했고, 페이지를 옮길 때 부드러운 전환 효과를 넣었습니다.

### Installer: memory, notification, closing when done (2026-10-22)

- New memory settings in the installer window ("Maximum memory (-Xmx)", "Starting memory (-Xms)") and on the command line (`--max-memory`, `--min-memory`; also `--xmx`, `--xms`). Sizes such as `4G`, `4096M` or `4096` (MiB). They are written to the launcher profile's `javaArgs`, which the launcher uses instead of its default `-Xmx2G`. Other JVM arguments already in the profile are kept; "Launcher default" leaves `javaArgs` alone. The window suggests 4G on a PC with about 8 GB and 6G with 16 GB or more. A maximum below 1G or a starting size above the maximum is refused; a maximum above the PC's memory gives a warning (`JavaMemory`)
- When an install or uninstall ends, a system notification says how it went (`DesktopNotification`, a short-lived tray icon). Clicking the notification after an install opens `mods/`. The installer then closes after 10 seconds, unless "Close the installer when done" is unticked or there is a warning to read. Without a notification area the installer shows its dialog as before
- `launcherProfileTest` installs with `--max-memory 3G --min-memory 1G`, checks the profile's `javaArgs`, and starts the game with them as the launcher does

### Website (2026-10-22)

- Home page: the tagline names the goal, "Fabric, Forge, NeoForge and Quilt in one mod loader". The loader cards still say what runs today
- Long descriptions are split into short lines (home, developers, introduction); the status table in the introduction breaks each row into lines
- Page transition: the content of the new page fades in when you follow a link inside the site (`src/clientModules/pageTransition.js`); off when the system asks for reduced motion
- The install guide explains the memory settings and the notification. The Fabric row now also gives the 26.1 client result (119 mods)
- The Korean footer's "Project" column is translated

## 0.1.0-alpha.4 — 2026-10-22

### Highlights

- Fabric mods that use Mixin now run, the way Fabric Loader runs them.
- Of 52 popular Fabric mods for 26.2, 42 load on the client and 28 on a dedicated server; most of the rest are client-only. All 44 Fabric API modules load.
- 137 Fabric mods together, Sodium, Iris and Lithium among them, load on the client and join a world. 99 get through a real dedicated server start.
- Fabric mods were also tested with popular mods for Minecraft 26.1: 88 start a real dedicated server, and the client joins a world.
- Fabric mods that use `getGameInstance` or class tweaker enum extension now load too. PolyLoader now provides every part of Fabric Loader's public API.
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
- `FabricLoader.getGameInstance()` returns the game object, as in Fabric Loader: the client's `Minecraft` object, or the server whose `runServer()` started (new rule `poly:server_running`; integrated servers are not returned). The version adapters provide it (`GameVersionAdapter.gameInstance`), and bridges get it through `BridgeLaunchContext.gameInstance`. The Fabric bridge no longer blocks any public API member; `POLY-COMPAT-111` remains for Fabric Loader internal classes, and the `fabric-loader-user` test mod now uses one (`FabricLauncherBase`)
- Real-mod corpus for Minecraft 26.1 (`compat/mod-corpus-26.1.json`, 127 jars from Modrinth). Jars are now kept per version in `build/poly/mod-corpus/<version>/`. Only the reviewed 26.2 corpus has exact expected counts; other versions check a clean start, world save and server start. On 26.1: 88 foreign mods through the real dedicated server start, 86 on the game test server, and the client joins a world
- Class tweaker `extend-enum` lines are applied as in Fabric Loader: the enum gets a `public static final` stub constant after its existing ones, marked `org.spongepowered.asm.mixin.StubEnumConstant`, which Mixin's enum support lets the mod's mixin initialise (`EnumExtender`, adapted from FabricMC class-tweaker 0.3.0, Apache-2.0). `POLY-COMPAT-127` is retired. The `fabric-mixin` test mod adds `Difficulty.POLY_MIXIN_TEST`
- `launcherProfileTest` also installs the `fabric-mixin` test mod, so the installed launcher profile is checked to carry Mixin
- Forge groundwork (ADR-0021 G2, not used at run time yet): `ForgePatchSet` in `poly-bridge-forge` applies the binary patches of Forge's installer (`data/<side>.lzma`: LZMA zip of `.binpatch` files, GDIFF deltas, format read from `binarypatcher` 1.3.4) to the vanilla jar. For Forge 26.2-65.1.5's server patches the result is byte-identical to Forge's installer output for all 1394 classes (`ForgePatchSetTest` with `-PforgeInstaller`, `-PforgeVanillaServer`, `-PforgePatchedServer`). New library XZ for Java 1.9 (public domain)
- Plans: the rest of Fabric support in `docs/plans/FABRIC_FULL_SUPPORT.md`; Forge support in `docs/plans/FORGE_SUPPORT.md` with the proposed [ADR-0021](docs/adr/0021-forge-on-polyloader.md) (run Forge's own code on a Forge-patched game jar built on the player's PC; nothing implemented yet)

### Releases carry a short summary (2026-10-22)

- Each version section of `CHANGELOG.md` starts with `### Highlights` and `### 주요 변경`, a few bullets each. `.github/scripts/release-notes.py` turns them into the `## Highlights` and `## 주요 변경` sections of the release notes and refuses a version without them
- The download page shows the first highlight under every build in the list; the rest open with one click
- New `.github/scripts/publish-release.py` publishes a release to the public repository from this PC (draft, upload, publish), for as long as there is no private source repository running `release.yml`

### Fabric mods run as under Fabric Loader: Mixin, interface injection, environment stripping (2026-10-22)

- Fabric mods that use Mixin now load and run ([ADR-0020](docs/adr/0020-fabric-mixin-and-runtime-fidelity.md)). PolyLoader starts Mixin 0.8.7 (`net.fabricmc:sponge-mixin` 0.17.4, the build Fabric Loader 0.19.5 ships) and MixinExtras 0.5.5 on its game class loader through `PolyMixinService`, adapted from Fabric Loader's `MixinServiceKnot`. Configurations are added mod by mod with each mod's compatibility level, as in Fabric Loader. Mixin starts only when a loaded Fabric mod has a Mixin configuration
- The Fabric bridge applies Fabric Loader's own class transformations before Mixin, in Fabric Loader's order: `@Environment` stripping on mod and library classes, and class tweaker `inject-interface` on Minecraft classes. `extend-enum` stays blocked (`POLY-COMPAT-127`)
- New bridge SPI `ModLoaderBridge.classTransformer` (`BridgeClassTransformer`): a bridge's transformation step that the game class loader runs after PolyLoader's own rules, and that also defines Mixin's generated classes
- Fabric entrypoints run where Fabric Loader runs them: `preLaunch` right after Mixin is ready, before the game; `main`, `client` and `server` after Minecraft's bootstrap (dedicated server and game test server: before `Util.startTimerHackThread()`; client: in the `Minecraft` constructor). The version adapters mark that point with the new transformation action `InvokeHookAtCall` (`GameVersionAdapter.bindModInitialization`). Poly Mods still initialise before the game. A Poly Mod that depends on a Fabric mod still gets load order and classes, but no longer the guarantee that the Fabric mod's initialisation finished first (ADR-0014 changed)
- When a foreign mod is loaded, the game class loader also owns Minecraft's library jars so Mixin can transform them (Fabric API changes DataFixerUpper's `TaggedChoice`), as Fabric's Knot does. Libraries PolyLoader uses itself stay on the parent. Runs without foreign mods are unchanged (ADR-0003 changed)
- Built-in rules keep vanilla calls that Fabric API injects around: `poly:world_unloaded` and `poly:entity_joined_world` now call their hook next to the vanilla call (`InvokeHookAtCall`) instead of replacing it. The call redirects that must replace a call (`poly:block_place`, creative tab pages) run after the bridge step; if a Mixin `@Redirect` or `@WrapOperation` already took the call, PolyLoader leaves its rule out of that class and warns (`POLY-TRANSFORM-011`)
- Same verdicts as Fabric Loader:
  - `::` entrypoint values (static and instance methods, constructors) and `preLaunch` are supported; `POLY-COMPAT-105` and `106` are retired. `POLY-COMPAT-101` (Mixin) is retired
  - `FabricLoader.getMappingResolver()` returns the `official` namespace and maps names to themselves, as Fabric Loader without mappings does
  - A Mixin configuration that is missing, unreadable or not an object is skipped with an error, as Mixin does (`POLY-COMPAT-136`, not blocking). Only a `required` configuration that needs a newer Mixin blocks the mod (`132`)
  - A class tweaker line whose target this game does not have is left out instead of blocking (`137`, not blocking). Targets outside the game jar still block (`128`)
- Link check: interfaces a mod injects and interfaces its mixins add count as supertypes. An injected interface no installed jar has blocks the mod (`135`). Classes of other-side-only mods (Fabric API client modules on a server), JDK incubator classes, and game members whose types no installed jar has are warnings (`113`)
- New codes: `POLY-COMPAT-131` (which Mixin configurations apply on this side), `132`, `133` (a bridge transformer failed on a class; for Mixin the error names the mixin and its mod), `134` (Mixin could not start, or two mods use the same configuration), `135`, `136`, `137`, `POLY-TRANSFORM-011`
- New libraries in the runtime and installer: Mixin, MixinExtras and ASM `asm-commons` (listed in `THIRD_PARTY_NOTICES.md`)
- New test mods: `fabric-mixin` (`@Inject`, `@Invoker`, `@Accessor`, `@ModifyArg`, MixinExtras `@WrapOperation`, a config plugin, a mixin stacked on a method PolyLoader already transformed, plain, nested and generic interface injection), `fabric-mixin-broken`, `fabric-gametest-harness`. New scenarios `fabricMixin` (in `compatibilityMatrix`) and `corpusFabricServer` (the real `net.minecraft.server.Main` with every corpus Fabric mod, up to the EULA check)
- Real-mod corpus on Minecraft 26.2 (`compatibilityCorpus`): directly installed Fabric mods that load together went from 3 to 42 of 52 on the client and from 3 to 28 on the dedicated server (most of the rest are client-only, `108`); Fabric API submodules from 2 to 44 of 44 (37 on the server). 99 mods pass the real dedicated server start; 97 create a world, pass GameTest, tick and save on the game test server. NeoForge and Forge mods still do not load. Details in `docs/COMPATIBILITY.md`
- The client was verified later the same day (`corpusFabricClient`, above). `launcherProfileTest` was not run

### Quilt in the goals (2026-10-22)

- Quilt mods join Fabric, NeoForge and Forge mods in PolyLoader's goal (design doc, API parity roadmap, website, READMEs). Today `quilt.mod.json` is not read: a jar with only that file is not loaded (`POLY-DISCOVERY-002`), and a Quilt mod that also ships `fabric.mod.json` is judged as a Fabric mod. Compatibility tables list Quilt as Untested
- Website: the download page selects the newest Minecraft version first; the home page lists every Minecraft version the installer offers

## 0.1.0-alpha.3 — 2026-10-22 (first public release)

### Native API parity on Minecraft 26.1, 26.1.1 and 26.1.2

- The Native API expansion (event priorities and results, interaction events, cancellable block break and place, server, world, respawn and entity lifecycle events, the `poly:player_death` fix, identity-keyed entity data, tags, paged mod creative tabs, the client item tooltip event, `GameTestContext` helpers) now also runs on 26.1, 26.1.1 and 26.1.2. `poly-game-v26_1` uses the same code as 26.2; the 21 new rules in `Minecraft26_1Adapter` keep their 26.2 targets, descriptors and preconditions, checked with `javap -c` against the 26.1 jars; 26.1.1 and 26.1.2 have the same target classes on client and server. New `BuiltInRulesTest` for 26.1 (all 67 rules on both sides against the 26.1 classes). Verified for 26.1, 26.1.2 and 26.2: `serverBootSmokeTest`, `worldCreateSaveTest`, `nativeApiGameTests` (62 game tests), `compatibilityMatrix` (11 scenarios). Client-only rules were checked without a window

### Minecraft 26.1, 26.1.1 and 26.1.2 (2026-10-21)

- PolyLoader now also runs Minecraft 26.1, 26.1.1 and 26.1.2 (all unobfuscated, Java 25); 26.2 stays the default. New modules `poly-version-adapter-v26_1` and `poly-game-v26_1`, copied from 26.2 and fixed against the 26.1 jar. What differs from 26.2 is listed in each module's README: the HUD hook targets `Gui` (26.1 has no `Hud`), world painters hook `LevelRenderer.submitEntities` (no `submitFeatures`), mod shader pipelines declare uniforms one by one (no bind group layouts), block entity types are created reflectively (private constructor), and smaller API differences
- 26.1.1 and 26.1.2 run on the 26.1 modules: compared class by class, they change no transformation target and no game member the game layer uses. `gradle/minecraft-versions.properties` lists them as `hotfixes.26.1`; hotfixes have no modules of their own, can be picked with `-PpolyMinecraft`, and are offered by the installer
- Fixed: an adapter covering several versions (`GameVersionAdapter.gameVersions()`, ADR-0011) had all its built-in rules rejected on any version but the one they name (`POLY-TRANSFORM-006`). The runtime now plans the selected adapter's own rules for the running version (`AdapterTransformRules`); mod rules still need the exact version
- The test mods and `transform-demo-mod` are built for the version a build runs, so `serverBootSmokeTest`, `worldCreateSaveTest`, `nativeApiGameTests` and `compatibilityMatrix` verify every supported version with the same expected lines. `compatibilityCorpus` still needs `compat/mod-corpus-<version>.json`, which exists for 26.2 only
- Verified for each of 26.1, 26.1.1 and 26.1.2 with `-PpolyMinecraft=<version>`: `serverBootSmokeTest`, `worldCreateSaveTest`, `nativeApiGameTests` (52 game tests), `compatibilityMatrix` (11 scenarios). Client-only rules were checked without a window (transformation plan, preconditions, bytecode verification and hook signatures against the client jar); `clientWorldReloadTest` was not run
- Minecraft 26.3 is not supported yet. Its modules compile and pass `serverBootSmokeTest` and `compatibilityMatrix` (branch `wip-minecraft-26_3`), but `native-showcase-mod` ships 26.2-format worldgen JSON (`noise_settings`, `configured_feature`, block states) that 26.3 cannot read, so `worldCreateSaveTest` and `nativeApiGameTests` fail. Native mods that ship vanilla-format data are tied to its format version even with `"26.*"`

### Public Maven repository for the mod SDK (2026-10-21)

- Mod developers no longer need the PolyLoader repository. The website hosts a Maven repository at `https://polyloader.dothome.co.kr/maven/` with the `dev.polyloader.mod` plugin and everything a mod project resolves through it ([ADR-0008](docs/adr/0008-mod-sdk-distribution.md), follow-up)
- `./gradlew publishSdk` publishes that set into `.poly/sdk-maven` (git-ignored, kept by `clean`, accumulates versions; another folder with `-PpolySdkRepo=<folder>`), including the included build's plugin, then checks it (`verifySdkRepository`):
  - 17 modules, found from the modules `dev.polyloader.mod` uses (`poly-lifecycle-api`, `poly-bootstrap`, `poly-mod-metadata`, every version adapter) through the dependency graph. Not the installer, examples, test mods or tools
  - No source jars. JavaDoc jars only for `poly-lifecycle-api`, `poly-runtime-api`, `poly-system-api`, `poly-event-api` and `poly-game-api`
  - `dev.polyloader:poly-gradle-plugin` and the `dev.polyloader.mod` marker only, without sources
  - `dev.polyloader:poly-mod-template:<version>@zip`, the mod template set to that version (`packageModTemplate`)
  - One version is about 2.8 MB. `publishToMavenLocal` is unchanged (all modules, with sources)
- JavaDoc is built with `--no-fonts`, which leaves out about 3.8 MB of web fonts per module
- New `initPolyMod -PmodId=<id> [-PmodName] [-PmodPackage]` in the `dev.polyloader.mod` plugin renames an unzipped template in place, with the same renaming as `newPolyMod`
- Mod projects (template, `examples/crystal-garden`, `dev.polyloader.mod`) look for PolyLoader in the website repository first, then Maven Local. `-PpolyLocalSdk` puts Maven Local first, to try a local build of a version that is already published
- Website: `npm run build:site` copies the SDK folder (`POLY_SDK_REPO`, `sdkRepo` in `deploy.local.json`, default `../.poly/sdk-maven`) to `maven/`, with an index page and content types in `maven/.htaccess`. `npm run deploy:site` never deletes files below `maven/`, so a build without the SDK folder (CI) keeps the server's copy. `maven-metadata.xml` is uploaded after the files of its versions

### Website: English first, download page, 404 page (2026-10-21)

- The website is English by default and Korean under `/ko/` (language menu in the navbar). Korean pages live in `site/i18n/ko/`; the API reference is generated in both languages (`./gradlew apiReference`)
- New download page `/download/` that lists the GitHub releases of the public repository (`POLY_RELEASE_REPO`, default `xyrz47-spec/PolyLoader`) by Minecraft version: newest build with Windows (`.exe`) and other-OS (`.jar`) downloads, SHA-256, release notes, older builds. Release notes now start with a `Minecraft: <versions>` line and include an English install line
- Missing pages show "404 ERROR" with links home, to the docs and to the download page, instead of the theme's "contact the site owner" text
- Fixed: code blocks with line numbers had very tall lines and their copy/wrap buttons fell below the block, over the next paragraph (`--ifm-pre-padding` held two values; the theme needs one)
- Fixed: navbar items wrapped onto two lines between 997 and 1320 px wide
- READMEs lead with English; the public repository now holds only the player README, the license and the release files (`.github/public-repo/README.md`)

### Local Minecraft files for new versions

- `MinecraftFiles/<version>/` (a copy of the launcher's `.minecraft/versions/<version>/`: `<version>.json`, `<version>.jar` or `client.jar`, optional `server.jar` bundler and Maven-layout `libraries/`) seeds the download cache instead of downloading. Another folder: `-PpolyMinecraftFiles=<path>`; mod projects use `<project>/MinecraftFiles` or the property
- Every local jar is checked against the SHA-1 in the version JSON before it is copied into the cache; a mismatch fails with the file, both hashes, and what to do. Missing files, other libraries, and assets are still downloaded. Local version JSONs with a different `id` or `inheritsFrom` (modded profiles) are rejected
- The installer now fails with a clear message for version JSONs it cannot run (pre-1.13 `minecraftArguments`, natives-only libraries, no `downloads.<side>`, non-bundler server jars) instead of a `NullPointerException`
- `newMinecraftVersion` prints which local files it found for `-Pto`. `MinecraftFiles/README.md` documents the layout and next steps; everything else in `MinecraftFiles/` is ignored by git. Versions before 26.1 are obfuscated and still need a mapping layer that does not exist

### Fabric class tweakers (2026-10-21)

- Fabric mods with a class tweaker (`accessWidener` in `fabric.mod.json`) are no longer blocked for that alone. The Fabric bridge reads the file with Fabric Loader 0.19.5's grammar (`accessWidener v1/v2`, `classTweaker v1/v2`, `transitive-*`) and turns its `accessible`/`extendable`/`mutable` lines into PolyLoader access widenings, including the class access Fabric implies. The link check verifies every target against the game jar before the mod loads ([ADR-0018](docs/adr/0018-fabric-class-tweakers.md))
- New codes:
  - `POLY-COMPAT-125`: class tweaker missing, unreadable or malformed, listing each bad line by number
  - `126`: namespace other than `official`
  - `127`: `inject-interface` / `extend-enum`, not supported yet
  - `128`: a target this game version lacks, blocking (link check)
  - `129`: what a class tweaker widens, informational
  - `130`: client targets left out on a dedicated server
- `POLY-COMPAT-102` (any class tweaker blocks) is retired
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
- `EventResult` (`PASS`, `ALLOW`, `DENY`): the standard result of decision events. The first listener that does not return `PASS` decides and later listeners are skipped. A decision listener returning `null` is disabled with the new code `POLY-EVENT-003`
- Server-side interaction events with results (`dev.polyloader.api.event.interaction`): `InteractionEvents.USE_BLOCK`, `USE_ITEM`, `USE_ENTITY` (`InteractionResult`; `PASS` continues, anything else ends the click) and `ATTACK_ENTITY` (`EventResult.DENY` cancels). New `Hand` enum
- `BlockEvents.BREAK` (before, cancellable; fires before `BROKEN`), `BlockEvents.PLACE` (cancellable) and `PLACED` for players placing block items, including beds and doors
- New transformation rules (javap-verified against 26.2): `poly:use_block`, `poly:use_item`, `poly:use_entity`, `poly:attack_entity`, `poly:block_break`, `poly:block_place` (call redirect), `poly:block_placed`; hooks in the new `InteractionHooks`
- `GameTestContext.interactBlock`, `interactItem`, `interactEntity`, `attackEntity`, `breakBlock`: a mock server player acts like a client's input, events included
- native-showcase-mod: `warded_block` and 6 game tests proving that each event cancels its action and that the uncancelled action still works
- Roadmap of the remaining Fabric API / NeoForge gaps: [`docs/API_PARITY_ROADMAP.md`](docs/API_PARITY_ROADMAP.md)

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

- Tag API (`dev.polyloader.api.tag`): `TagKey` (`block`, `item`, `entityType`), `TagRegistry`, `TagView` (`contains`, `entries`) from `WorldView.tags()`, and `WorldView.isBlockIn`, `EntityView.isIn`, `ItemStackRef.isIn`. A tag of the wrong kind is refused with `IllegalArgumentException`
- `ContentRegistrar.addToTag(tag, entries...)` writes `replace: false` tag files with optional entries to the generated data pack; entries that are not registered when the registries freeze are reported with the new code `POLY-CONTENT-007` and left out
- native-showcase-mod: `TagContent` (`#native_showcase:warded` now drives the warded block's protection, `#native_showcase:sparkly`, the warded block added to `#minecraft:mineable/pickaxe`) and 2 game tests

### Mod creative tabs

- `ContentRegistrar.creativeTab(path, CreativeTabDefinition)` declares a mod's own tab with an icon and entries (mod or game items), titled `itemGroup.<mod id>.<path>`. The game's tabs through the `CreativeTab` enum work as before
- Mod tabs go on extra pages of the creative screen (ten per page; the game's right-hand tabs stay on every page) with page buttons above the tabs. New rules: `poly:creative_tab_pages` (the game's position check does not know pages; PolyLoader checks per page instead when mod tabs exist), client-only `poly:client_creative_tabs_clicked`/`_released`/`_hovered`/`_drawn` (call redirects of `CreativeModeTabs.tabs()`) and `poly:client_creative_page_buttons`
- Entries or icons that are not registered items when the registries freeze are reported with the new code `POLY-CONTENT-008` and left out
- New unit test `BuiltInRulesTest` (poly-game-v26_2) plans and applies every built-in rule to the real 26.2 classes for the client and the dedicated server and checks that every inserted call reaches a public static hook with the exact descriptor, and that hook classes resolve their private accessors. This covers client-only rules without opening a window
- The look of the paged creative screen (button placement, tab drawing) has not been checked by a person yet; no window-opening task was run
- native-showcase-mod: a "Native Showcase" tab

### Item tooltips

- `ClientEvents.ITEM_TOOLTIP` with `ItemTooltipListener` and `TooltipLines` (read, add, insert, remove plain-text lines; section-sign formatting codes work), fired on the client thread after the game's lines; not for tooltips the game hides. New client-only rule `poly:client_item_tooltip` (return hook of `ItemStack.getTooltipLines`), covered by `BuiltInRulesTest` and `ItemTooltipsTest`; the drawn tooltip was not looked at (no window-opening task was run)
- native-showcase-mod: items in `#native_showcase:sparkly` show "Sparkly" under their name

## 0.1.0-alpha.2 — 2026-10-21 (공개하지 않음, 내용은 0.1.0-alpha.3에 포함)

### 설치 프로그램, 첫 Poly 모드 튜토리얼, 라이선스, 배포 자동화 (2026-10-21)

- 플레이어용 설치 프로그램 `PolyLoader-<버전>.jar`·`.exe`: Minecraft Launcher에 "PolyLoader 26.2" 프로필을 추가하고 `mods/` 폴더를 만듭니다. 창과 명령줄(`install`, `uninstall`)을 모두 지원하고, `.exe`는 런처가 받아 둔 Java로 실행됩니다([ADR-0017](docs/adr/0017-launcher-profile-installation.md))
- `poly.gameJar`가 없으면 클래스 경로에서 게임 jar를 찾습니다(런처 프로필 실행). 찾지 못하면 `POLY-BOOTSTRAP-006`
- `:poly-bootstrap:launcherProfileTest`: 설치 jar로 새 런처 폴더에 설치하고, 런처와 같은 방식으로 프로필을 실행해 월드 접속까지 확인
- "Poly 모드": PolyLoader의 Native API로 만든 모드를 부르는 이름(Fabric 모드·Forge 모드처럼). 문서와 메시지를 이 이름으로 통일
- 튜토리얼 "첫 Poly 모드 만들기"를 새 예제 [Crystal Garden](examples/crystal-garden)으로 다시 씀: 자라는 블록(블록 상태·블록 엔티티), 엔티티 데이터·월드 저장소, 명령어·권한, 접속 확인, 블록 엔티티 그리기·HUD·키, 게임 테스트 4개
- 라이선스: PolyLoader Non-Commercial License 1.0(비상업적 사용·수정·배포 허용, 상업적 이용 제한, 자동 분석·AI 재구현을 파생물로 정의). 제3자 고지 `THIRD_PARTY_NOTICES.md`. 모든 jar의 `META-INF`에 둘 다 들어갑니다
- GitHub용 README. 개발 현황과 모듈 표는 `docs/DEVELOPMENT.md`로 옮김
- 웹사이트: 호스팅용 빌드 `npm run build:site`(출력 폴더·주소는 커밋하지 않는 `deploy.local.json`), FTP 배포 `npm run deploy:site`(바뀐 파일만), 페이지를 폴더 형식(`docs/intro/`)으로 만들어 Apache에서 바로 동작. 플레이어 설치 안내 페이지 추가. 기여·내부 구조 페이지는 저장소의 `docs/`로 옮김
- GitHub Actions: `ci.yml`(검증), `release.yml`(태그 → 릴리스에 설치 파일), `docs.yml`(웹사이트 배포). 절차는 [`docs/RELEASE_AND_DEPLOY.md`](docs/RELEASE_AND_DEPLOY.md)
- 성능 모드 PolyBoost 계획: [`docs/POLY_BOOST_PLAN.md`](docs/POLY_BOOST_PLAN.md)(코드·측정 없음)
- 쓰지 않던 빈 `vml-*` 폴더와 `templates/vml-mod-template` 삭제

### Fabric Loader 런타임 API (2026-10-21)

- Fabric 모드에 `FabricLoader.getInstance()`를 제공합니다: 모드 조회(Poly 모드 포함), `ModMetadata`(`custom` 값 포함), `ModContainer`·`ModOrigin`, 모든 키의 진입점, `ObjectShare`, 설정 폴더, 실행 환경·인수([ADR-0016](docs/adr/0016-fabric-loader-api.md))
- 언어 어댑터: `languageAdapters`를 선언한 모드가 어댑터를 제공하고, 그 어댑터를 쓰는 모드는 그 모드를 필요로 합니다(`fabric-language-adapter:<이름>`). 기본 어댑터는 클래스·정적 필드·정적 메서드를 지원합니다
- 브리지 jar는 Fabric Loader 본체 대신 공개 API와 그 닫힘만 담습니다(Apache-2.0 고지 포함). `getGameInstance`·`getMappingResolver`를 쓰는 모드는 링크 검사가 막습니다(`POLY-COMPAT-111`). 로더 런타임 패키지에서 실제로 없는 클래스도 이제 막습니다. 브리지 준비 실패는 `POLY-COMPAT-003`
- 새 시나리오 `fabricLoaderApi`와 테스트 모드 3개. 실제 모드 묶음에서 로드 가능한 외부 모드가 3개에서 17개로 늘었고(`placeholder-api`, `fabric-language-kotlin`과 Kotlin 라이브러리 13개 포함), 이 상태로 게임 테스트 서버가 정상 시작합니다

### Fabric 중첩 jar (2026-10-21)

- Fabric `jars`(jar-in-jar)를 풀어 각각 하나의 모드로 판정합니다. 여러 겹 중첩도 따라가고, `.poly/nested-jars/`에 내용 해시로 저장합니다. 바깥 모드가 로드될 때만 안쪽도 로드되고(`POLY-COMPAT-121`), 같은 모드의 사본은 하나만 씁니다(Native > 직접 설치 > 최고 버전, `122`). 출처 표시는 `120`, 없거나 읽을 수 없는 중첩 jar는 `123`, 일부만 로드되는 바깥 모드 경고는 `124`입니다([ADR-0015](docs/adr/0015-fabric-nested-jars.md))
- 중첩 jar 자체로 차단하던 `POLY-COMPAT-103`은 폐기
- 새 시나리오 `nestedJars`와 테스트 모드 4개. 실제 모드 묶음에서 중첩 모드 142개를 새로 판정(예외·크래시 0건). 로드 가능한 직접 설치 모드는 `fabric-api` 하나뿐이며, 하위 모듈은 44개 중 1개만 로드됩니다(`124`)

### 로더를 넘는 의존성, 시작 전 링크 검사, 실제 모드 호환성 테스트 (2026-10-21)

- 서로 의존하는 모드: Poly 모드가 Fabric 모드에, Fabric 모드가 Native·Fabric 모드에 의존할 수 있습니다(`provides` 별칭 포함). 엔트리포인트는 로더를 가리지 않고 의존 대상이 먼저 돕니다([ADR-0014](docs/adr/0014-cross-loader-dependencies-and-link-check.md))
- Fabric 의존성은 Fabric Loader의 버전 해석기로 판정합니다. `minecraft`·`java`·`fabricloader` 조건도 이제 확인하므로, 다른 Minecraft 버전용 Fabric 모드는 로드되지 않습니다
- 차단 연쇄: 필요한 모드가 없음·차단됨·버전 불일치(`POLY-COMPAT-114`), `breaks`(`115`), `conflicts` 경고(`116`), 중복 ID(`117`). 각 모드가 모든 이유를 받습니다. Poly 모드가 차단된 외부 모드에 의존하면 `POLY-DEPENDENCY-009`. 다른 모드 의존 자체를 차단하던 `POLY-COMPAT-104`는 폐기
- 시작 전 링크 검사(`ModLinkVerifier`): 로드하려는 외부 모드가 이 게임 버전에 없는 Minecraft 멤버(`112`), 제공하지 않는 Fabric Loader 런타임(`111`), 없는 JDK 클래스·읽을 수 없는 클래스 파일(`118`), 없는 엔트리포인트(`119`)를 쓰면 게임 도중이 아니라 시작 전에 제외합니다
- 크래시 대신 진단: 깨진 jar(`POLY-DISCOVERY-003`), NeoForge 라이브러리 jar(`POLY-COMPAT-205`), 형식이 틀린 `fabric.mod.json`·`mods.toml` 값, 예외를 던지는 브리지(`POLY-COMPAT-002`)를 그 파일만 제외하고 계속 판정합니다
- 실제 모드 호환성 테스트 `compatibilityCorpus`: Modrinth에서 26.2용 인기 모드 124개(Fabric·NeoForge·Forge 각 상위 40개와 필수 의존 모드)를 SHA-512로 고정한 목록(`poly-bootstrap/compat/mod-corpus-26.2.json`)으로 받습니다. 클라이언트·서버에서 모드 하나씩과 전부 함께 판정하고, 게임 테스트 서버에서도 실행합니다. 결과: 판정 예외·크래시 0건, 로드 가능 0개(Mixin·FML 필요). [COMPATIBILITY.md](docs/COMPATIBILITY.md)
- 새 시나리오 `dependencyCrossLoader`, `dependencyBlockedChains`와 테스트 모드 10개([test-mods/README.md](test-mods/README.md))
- 고친 문제: `placeholder-api`처럼 Fabric Loader 런타임을 쓰는 라이브러리가 로드되어 게임 도중에 실패할 수 있던 문제. NeoForge 라이브러리가 "모드 아님"으로 보고되던 문제. 문서의 `POLY-COMPAT-110` 설명 오류(엔트리포인트 예외가 맞음)
- `build-logic`: Java가 OS 인증서 저장소의 루트만 신뢰하는 PC(HTTPS 검사 소프트웨어 등)에서도 `modCorpus`가 받도록, Windows에서는 Windows 신뢰 저장소도 함께 신뢰(`SystemTrustedTls`)

### 모드 제작 도구 (2026-10-21)

- `newPolyMod`(PolyLoader 저장소 루트): `-PmodId=ruby_mod [-PmodName=… -PmodPackage=… -PmodDir=…]`로 템플릿에서 새 모드 프로젝트를 만들고 모드 ID·이름·패키지·엔트리포인트 클래스·프로젝트 이름을 모두 바꿈
- `dev.polyloader.mod` 플러그인의 `polyResources { item("ruby"); block("ruby_block") { minedWith = "pickaxe" } }`: 아이템 정의·모델·블록 상태·전리품·영어 이름·도구 태그를 빌드 때 생성(`generatePolyResources`). 직접 쓴 파일이 이기고, `lang/en_us.json`과 도구 태그는 합침
- `checkPolyResources`(`check`에 포함): 게임이 건너뛰는 경로, JSON 문법, 없는 모델·텍스처, 빠뜨린 네임스페이스, 잘못된 번역 값을 게임을 켜기 전에 모두 보고. 새 오류 코드 `POLY-RESOURCE-004`~`009`
- 모드 템플릿: 아이템 JSON 3개를 `polyResources`로 바꾸고 블록 하나와 블록 게임 테스트를 추가

### 힙 고정 틱 측정, 클라이언트 프레임 벤치마크 (2026-10-21)

- `tickBenchmark -PtickBenchmarkHeap=2g`: 두 변형에 같은 고정 힙을 주고 GC 직후 힙도 비교(측정 3). 작업 부하를 돌 대신 유리로 채워 조명 계산 경쟁을 없앰
- `:poly-bootstrap:frameBenchmark`: 바닐라 대 PolyLoader 클라이언트 프레임 시간(`Minecraft.runTick`) p50/p95/p99 비교
- `frameBenchmark`: 게임 창을 닫은 뒤 다음 창을 열기 전에 기다림(기본 20초, `-PframeBenchmarkCooldown`), 실행마다 결과를 `runs.jsonl`에 바로 기록. 개발 PC(NVIDIA 노트북 GPU)가 창을 연달아 다시 여는 순간 디스플레이 드라이버 오류(버그체크 0xD1)로 재부팅된 뒤 추가
- 첫 클라이언트 프레임 시간 측정(측정 4): 개발용 모드를 함께 넣은 PolyLoader가 바닐라보다 프레임 p50이 0.14ms 김(측정된 저하), p95·p99는 편차 안. [PERFORMANCE.md](docs/PERFORMANCE.md)

### 서버 틱·힙·GC 측정 (2026-10-21)

- `:poly-bootstrap:tickBenchmark`: 바닐라와 PolyLoader를 같은 부하(바닐라에서도 도는 데이터 팩)로 번갈아 실행해 서버 틱 시간 p50/p95/p99·50ms 초과 비율, 피크 힙, GC 횟수·정지 시간을 비교. 결과는 [PERFORMANCE.md](docs/PERFORMANCE.md)
- `tools/tick-probe`: 틱 메서드를 호출마다 재는 측정용 Java 에이전트(JDK Class-File API, 양쪽에 똑같이 붙임)
- 시작 시간 벤치마크와 실행 명령을 함께 쓰도록 정리(`BenchmarkLaunch`)

### 변환 엔진: 순서 계약, call-site 변경, 접근 확대, 캐시 상한 (2026-10-21)

- 같은 메서드를 고치는 규칙은 `after`가 하나의 순서를 정하면 함께 적용(시작 훅·반환 훅은 선언 순서대로 실행). 상수 교체와 같은 호출을 바꾸는 규칙 둘은 여전히 함께 쓸 수 없음 ([ADR-0013](docs/adr/0013-transform-order-callsite-access.md))
- 새 동작 `RedirectCall`: 메서드 안의 특정 호출(모두 또는 n번째)을 정적 훅으로 바꿈
- 접근 확대 `AccessWidening`(Fabric access widener와 같은 뜻: `accessible`, `extendable`, `mutable`), 대상이 없으면 `POLY-TRANSFORM-010`
- `poly.mod.json`: `transforms`에 `invoke_hook_at_head`·`invoke_hook_before_return`·`redirect_call`과 `after`, 새 필드 `accessWidenings`(권한 `internal.callsite.intercept`, `internal.member.access`), 잘못된 접근 확대는 `POLY-METADATA-016`
- 변환 캐시 크기 상한(기본 256 MiB, `-Dpoly.transformCacheMaxMegabytes`), 가장 오래 쓰지 않은 항목부터 정리
- `transform-demo-mod`: 내장 규칙 뒤에 순서를 선언한 call-site 변경과 필드 접근 확대 예제

### 셰이더 텍스처·모드 유니폼, 상태별 블록 모델 (2026-10-21)

- 모드 셰이더 파이프라인에 텍스처(`ShaderPipelineDefinition.Builder.texture`, `Sampler0`~`3`)와 텍스처 좌표(`VertexSink.vertex(x, y, z, u, v, argb)`)
- 모드 유니폼(`Builder.uniform`, `ShaderUniform`): std140 블록 `ModUniforms`, 매 프레임 렌더 스레드에서 값을 올림, 잘못된 값은 `POLY-CLIENT-007`. 새 변환 규칙 `poly:client_shader_uniforms`(`RenderPass.setPipeline`)
- 블록 엔티티 그리기의 상태별 블록 모델(`BlockEntityCanvas.block(BlockStateView, …)`, `defaultState`), 상태 사본 `BlockStateView.with`
- 고친 문제: 깨끗한 체크아웃(`build/` 없음)에서 버전 모듈 컴파일이 실행 사양 파일을 찾지 못해 실패하던 문제

### 이름 변경: PolyLoader (2026-10-21)

- 프로젝트 이름을 Void Mod Loader(VML)에서 PolyLoader로 바꿈. 패키지 `dev.polyloader`, 모듈 `poly-*`, 메타데이터 `poly.mod.json`, 오류 코드 `POLY-*`(번호와 의미는 그대로), 모드 ID `poly`, 보고서 폴더 `.poly/`. 전체 대응표는 [ADR-0012](docs/adr/0012-rename-to-polyloader.md)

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
- 개발 도구: `dev.polyloader.mod` Gradle 플러그인, 모드 템플릿, 실제 게임 검증 작업, 혼합 로더 행렬, 시작 시간 벤치마크

알려진 제한은 `docs/sprints/PHASE_0*.md`의 "남은 제한"과 `docs/COMPATIBILITY.md`에 있습니다.
