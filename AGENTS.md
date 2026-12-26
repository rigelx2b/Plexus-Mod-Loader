# Working rules for Plexus Mod Loader

These rules are for everyone who changes this repository, people and AI coding agents (Claude Code, Codex, Gemini CLI and others) alike. [CONTRIBUTING.md](CONTRIBUTING.md) covers the license of contributions, [DEVELOPING.md](DEVELOPING.md) the setup, and [docs/README.md](docs/README.md) what each folder and document holds.

## Repository facts

- Supported Minecraft versions are listed in `gradle/minecraft-versions.properties`, which also sets the default. Do not write or assume support for a version that is not in it. Some versions run on another version's modules as hotfixes; the file says which.
- The project builds and runs on Java 25 with the Gradle Wrapper and the Kotlin DSL. Dependency versions live in `gradle/libs.versions.toml` only. Shared build settings are the `plexus.java-conventions` plugin in `build-logic/`: all compiler warnings are errors, tests use JUnit, and Spotless formats with palantir-java-format.
- Versions before 26.1 run on a game jar that is remapped on the player's computer with Mojang's official mappings. Never redistribute the mappings or a remapped jar ([ADR-0019](docs/adr/0019-obfuscated-minecraft-versions.md)).
- Mods written against the Native API are called **Plexus mods**.
- The latest release is on the repository's releases page, and `CHANGELOG.md` lists what changed. Compatibility and known limits are in [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).
- Claims about compatibility come only from the results of `compatibilityMatrix` and `compatibilityCorpus`. Claims about performance come only from the benchmark tasks, with the numbers before and after.

## Checking a change

Run Gradle from the repository root. On Windows use `.\gradlew.bat`. The commands below use the default Minecraft version; add `-PplexusMinecraft=<version>` for another one, in quotes in PowerShell. [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) lists all tasks and what they need.

- `check`: compiles, checks the format and runs unit and integration tests. Fix format errors with `spotlessApply`, and keep formatter changes in a commit of their own.
- `-p build-logic check`: needed after a change in `build-logic/`, which the root `check` does not include.
- `:plexus-bootstrap:compatibilityMatrix`, `:plexus-bootstrap:compatibilityCorpus`, `:plexus-bootstrap:serverBootSmokeTest`, `:plexus-bootstrap:worldCreateSaveTest`: headless runs of the real game. They need the network on the first run.
- Tasks that open a game window, such as `runClient` and `clientWorldReloadTest`: run them after the headless checks, one at a time, with a pause of about 20 seconds between windows. Many windows in a row have crashed a graphics driver.
- `examples/crystal-garden` is a separate Gradle project with its own build.

If you could not run a check, say so in the pull request and say what is not verified.

## Principles

1. Before a change, read the README of the module and the decision records in [docs/adr/](docs/adr/README.md) that it touches, and keep to the responsibilities they set.
2. Start a large feature with the smallest proof of concept that can be repeated. Search first for something that already does the job.
3. Keep planned and finished work apart. Call something done only on the evidence of tests that ran.
4. A new public API comes with `@ApiStability`, Javadoc (purpose, when to call it, thread, failure conditions), a test and an example.
5. A new module has a README: what it does, what it owns, what it does not do, its dependencies, entry points, build and tests, flow, and limits.
6. Names of Minecraft classes and methods stay in the version adapters `plexus-version-adapter-v<id>` (package `dev.plexusmodloader.game.version.*`) and the game layers `plexus-game-v<id>` (package `dev.plexusmodloader.game.layer.*`). A change to a game layer goes into the same code of every other supported version. The public API (`dev.plexusmodloader.api.*`) exposes no Minecraft types. Check targets in the real jar, for example with `javap`; do not guess them.
7. Declare class transformations as `TransformRuleDefinition`. Do not transform without the target's owner, name and descriptor, the bytecode precondition and a failure policy. Never record a failure as a success.
8. Do not swallow exceptions broadly, and do not remove a check to make a test pass.
9. Do not add vague catch-all classes such as `Manager`, `Helper` or `Utils`.
10. Claim a performance gain only with measurements from before and after the change.
11. Record decisions about class loading, version mapping, the transformation engine and the loader bridges as an ADR.
12. Plexus Mod Loader runs mods of several loaders in one game. Do not reduce that goal to a mod manager or a loader for one kind of mod.

Error codes look like `PLEXUS-<AREA>-<number>`, for example `PLEXUS-COMPAT-229`. Use an area that exists; search the code for `"PLEXUS-` to see them. Do not change what an existing code means; add a new number. Mark a code that is no longer used as retired and never reuse its number.

## Commits

- Write commit messages in English as `<type>(<scope>): <summary>`.
- `<type>` is one of `feat`, `fix`, `docs`, `refactor`, `perf`, `test`, `build`, `ci`, `chore`.
- The summary starts with a lowercase verb in the imperative, has no period at the end and is at most 72 characters long. For example: `fix(config): prevent crash on malformed json input`.
- Keep your personal email address out of commits. GitHub's `noreply` address is recommended.
- Keep the messages of security fixes general. Do not describe a weakness, or how to reach it, in a commit, pull request or release note before a release fixes it. Report weaknesses privately to the maintainer, not in a public issue.

## Versions and releases

Changes that go into a build (the loader, the installer, the SDK, the mod templates) get a new version when they are released. The version is `major.minor.patch`, chosen by how large the update feels to a player:

- Small updates, simple fixes and small interface changes: the last number (`1.2.3` to `1.2.4`).
- An update that players notice as a big step: the middle number (`1.2.4` to `1.3.0`).
- Large API changes or a broad rework: the first number (`1.3.0` to `2.0.0`).

Changes to documents, tests or workflows alone do not make a new version. `.github/scripts/check-release-changes.py` stops a release in which nothing that goes into the build has changed.

Release notes are in English and are titled `v<version> - <short highlights>` or `v<version>`. They start with one sentence that sums up the release, followed by the sections that apply:

```markdown
Brief 1-sentence summary of this release.

### ⚠️ Before You Update
- What a player must do or know before updating, so that no world or data is lost.

### ✨ What's New
- Action-oriented bullet point describing new features.

### 🔧 Improvements & Fixes
- Concise bullet point describing internal improvements, refactors, or bug fixes.

### 📌 Known Limitations
- Concise bullet point describing what does not work yet and what to do instead.
```

`.github/scripts/release-notes.py` adds the `Minecraft:` line at the top, which the download page reads, and the "not an official Minecraft product" line at the end. Keep both.

## Do not

- Do not commit Minecraft jars or any part of them, original or remapped, or Mojang's mappings. `run/` and `build/` are ignored for that reason.
- Do not accept the Minecraft EULA for someone else.
- Do not delete or change `LICENSE`, `templates/LICENSE`, `examples/LICENSE`, `TRADEMARKS.md` or `THIRD_PARTY_NOTICES.md`. When third-party code goes into something we distribute, check first that its license allows distribution together with this project's license, and add its notice.
- Do not put secrets, tokens, account IDs or personal paths into code, logs, documents or commits. Pass them as environment variables.

## What belongs here

From 3.0.0 on, development happens in this repository, through branches and pull requests. Four things stay out of it: original Minecraft files, personal settings and session logs of AI tools, plans for announcements and promotion, and urgent security fixes until a release contains them.

The task guides in `.claude/skills/plexus-*` are part of the repository. Any agent, or person, can read them before work on the area they name.
