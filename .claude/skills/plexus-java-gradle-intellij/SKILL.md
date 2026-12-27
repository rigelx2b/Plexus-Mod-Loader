---
name: plexus-java-gradle-intellij
description: Use in the Plexus Mod Loader repository when creating, changing or checking Gradle build scripts, build-logic convention plugins, the Gradle Wrapper, the JDK toolchain, the version catalog, the list of supported Minecraft versions, the multi-module setup, or IntelliJ IDEA import, run configurations and debugging. Also when running gradlew builds or tests or fixing their failures ("JAVA_HOME is not set", PKIX, Spotless, -Werror warnings, dependency resolution), when adding a Minecraft version, when raising a dependency version, after changing a Gradle task class in build-logic (ModCorpusTask, benchmark and game run tasks), and when choosing which checks fit a change ("what do I need to run?").
---

# Plexus Mod Loader Java, Gradle and IntelliJ

**Shared rules:** `plexus-architecture-and-code-style`. `docs/DEVELOPMENT.md` lists all tasks. This guide covers how to choose among them and what goes wrong.

## Setup

- The Gradle Wrapper sets the Gradle version. Scripts use the Kotlin DSL.
- Dependency versions live only in `gradle/libs.versions.toml`. Supported Minecraft versions, the default one, hotfixes and the Java version of each live only in `gradle/minecraft-versions.properties` (ADR-0002, ADR-0011).
- Shared settings are plugins in `build-logic/`. `plexus.java-conventions` sets the Java toolchain, `-Xlint:all -Werror`, JUnit, and Spotless with palantir-java-format. `build-logic/README.md` lists the other plugins.
- To set up a machine, read `DEVELOPING.md` and `docs/DEVELOPMENT.md`.

## Before you run something

- **`JAVA_HOME is not set`**: point it to a JDK 25, for example `$env:JAVA_HOME = "<JDK 25 folder>"; .\gradlew.bat check` in PowerShell. `javap`, `jfr` and `jcmd` are in the `bin` folder of the same JDK.
- **`PKIX path building failed`**: some machines reach the internet through software that signs HTTPS again with its own root certificate. On Windows that root may exist only in the Windows certificate store, which the JDK does not read by default. `ModCorpusTask` handles this with `SystemTrustedTls`, which trusts the JDK's store and the Windows store. Other downloads, such as `VerifiedDownloader`, use the JDK's store only. Use `SystemTrustedTls` for new download code in `build-logic`. Never turn certificate checks off.
- Use the wrapper (`.\gradlew.bat`, or `./gradlew` on Linux and macOS), not a Gradle installed on the system.
- In PowerShell, quote `-P` arguments that contain a dot, such as `"-PplexusMinecraft=26.2"`. Without quotes PowerShell splits them at the dot.
- Run long tasks (benchmarks, mod sets) in the background and read the result when they end.
- Tasks that open a window (`runClient`, `clientWorldReloadTest`, `frameBenchmark`, `launcherProfileTest`, the `corpus*Client` tasks) come after the headless checks. Run them one at a time, with a pause of about 20 seconds between windows. Many windows in a row have crashed a graphics driver.

## Rules

- **Do not raise versions without a reason.** Give the reason and the evidence of compatibility when you change the JDK, Gradle, a plugin or a library, in an ADR if needed.
- To add a Minecraft version, copy the closest one and fix what no longer compiles or passes. `docs/DEVELOPMENT.md` has all the steps:

  ```powershell
  .\gradlew.bat newMinecraftVersion "-Pfrom=<closest version>" "-Pto=<new version>"
  ```

- A hotfix that changes nothing the modules use needs no new modules. Add it in **both** places: `hotfixes.<version>` in `gradle/minecraft-versions.properties`, and `gameVersions()` of that version's adapter (`GameVersionAdapter`, ADR-0011 point 4).
- Put shared settings into `build-logic`, not into each `build.gradle.kts`. Write the logic of a Gradle task as a Java class there, with unit tests.
- Because of `-Werror`, fix the cause of a warning instead of hiding it. Keep `@SuppressWarnings` narrow and say why it is there.
- Fix format errors with `.\gradlew.bat spotlessApply`, and commit formatter changes apart from other changes.
- Name a new module `plexus-<responsibility>`, the same as its folder, and add it to the `includeIfPresent(...)` list in `settings.gradle.kts`. That function skips a project whose top folder is missing, so a typing error in the folder name leaves the module out **without an error**; check it with `.\gradlew.bat projects`. The two modules of each Minecraft version are included from `gradle/minecraft-versions.properties`, not from this list.
- Check the license of a new library. If it goes into something we distribute, add it to `THIRD_PARTY_NOTICES.md`.
- The build uses `FAIL_ON_PROJECT_REPOS`. Add Maven repositories only in `settings.gradle.kts`, and tie their groups to them with `exclusiveContent`.
- Shared run configurations are in `.run/`. Each one needs a command line task that does the same. Personal IDE settings must not be needed for a build.

## Which checks to run

| Changed | Run at least |
|---|---|
| Ordinary Java code | `check` |
| `build-logic/` | `-p build-logic check`, and the changed task itself |
| Bootstrap, class loader or game layer | `check`, `worldCreateSaveTest`, `serverBootSmokeTest`. For a game layer, also `nativeApiGameTests`, on every version you changed |
| Bridges or compatibility decisions | `check`, `compatibilityMatrix`, and `compatibilityCorpus` if needed |
| Installer | `:plexus-installer:serverInstallTest`, then `launcherProfileTest` (window) |
| Mod SDK or template | `publishSdk`, and a build of a project made with `newPlexusMod` |
| `examples/crystal-garden` | Its own build, after publishing to Maven Local (`docs/DEVELOPMENT.md`) |

Do not leave out checks that the project asks for. Report the commands you ran, whether they passed, and the number of tests that passed, failed and were skipped. If you are not sure of a task name, run `.\gradlew.bat :plexus-bootstrap:tasks --all`.

## IntelliJ

- [ ] Opening the root folder imports the Gradle project with all modules and dependencies
- [ ] Tests give the same result in IntelliJ and on the command line
- [ ] The run configurations in `.run/` start the client and the server, and breakpoints work in the runtime and in the example mods

If you cannot check something because it needs IntelliJ itself, report it as "needs a check by the user".
