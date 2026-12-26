# Plexus Mod Loader documents

These documents are for people who build on or contribute to Plexus Mod Loader. Player guides, tutorials and the API reference are on the website: [plexusmc.net/docs](https://www.plexusmc.net/docs/).

## Where to look

| Question | Document |
| :--- | :--- |
| What is Plexus Mod Loader and how do I install it? | [README](../README.md) |
| How do I set up the project and send a change? | [CONTRIBUTING](../CONTRIBUTING.md), [DEVELOPING](../DEVELOPING.md) |
| Which task tests what, and what does it need? | [DEVELOPMENT](DEVELOPMENT.md) |
| Which mods and loaders run on which Minecraft version? | [COMPATIBILITY](COMPATIBILITY.md) |
| How does the loader work inside? | [ARCHITECTURE](../ARCHITECTURE.md) |
| Why was it built this way? | [Decision records](adr/README.md) |
| What changed in a release? | [CHANGELOG](../CHANGELOG.md) |

Code comments and module READMEs name decision records by number, such as `ADR-0011`.

## Folders of the repository

The `plexus-*` modules each have a README. The [repository layout](../README.md#repository-layout) and the [module tree](../DEVELOPING.md#4-multi-project-module-hierarchy) describe them one by one. This table groups the families that repeat per Minecraft version and covers all other folders.

| Folder | What it holds |
| :--- | :--- |
| `plexus-game-v*` | One module per Minecraft version: the Native API written with that version's game classes |
| `plexus-version-adapter-v*` | One module per Minecraft version: launch targets and built-in transform rules |
| `plexus-fabric-api-forge-v*`, `plexus-fabric-api-neoforge-v*` | Fabric API modules rebuilt to run beside Forge or NeoForge, for 26.2 and 26.3 |
| `plexus-forge-on-neoforge-v*` | Adapters that let Forge mods run while NeoForge hosts the game, for 26.1, 26.2 and 26.3 |
| Other `plexus-*` folders | The loader, its public API, the loader bridges and the installer; see the two links above |
| [`build-logic`](../build-logic/README.md) | Gradle plugins and tasks for this build and for mod projects |
| `gradle` | The Gradle Wrapper, the dependency versions and the list of supported Minecraft versions |
| `examples` | Example Plexus Mods. `crystal-garden` is a separate Gradle project |
| `templates` | The template for new mod projects, [`plexus-mod-template`](../templates/plexus-mod-template/README.md) |
| [`test-mods`](../test-mods/README.md) | Small mods for the compatibility scenarios, one case each; not for players |
| `tools` | Build tools: `api-reference` writes the API reference pages, [`tick-probe`](../tools/tick-probe/README.md) times a method for the benchmarks, `logo` draws the logo |
| `docs` | These documents |
| `.claude/skills` | Task guides that AI coding agents can load, on topics such as API design, bytecode changes and testing |
| `.github` | The CI and release workflows and the scripts they use |
| `.run` | Shared IntelliJ IDEA run configurations: `check`, `runClient`, `runServer` and `serverBootSmokeTest` |

`examples`, `gradle`, `templates`, `tools`, `.claude`, `.github` and `.run` have no README of their own at the top level.
