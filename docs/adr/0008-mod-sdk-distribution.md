# ADR-0008: Mod SDK as Maven artifacts, a Gradle plugin and a template

- Status: accepted, 2026-10-19. Public repository added 2026-10-21

## Context

Mod developers should be able to build and run a Plexus mod without a checkout of this repository. A run from a mod project should behave like a run inside the repository.

## Decision

- Artifacts use the group `dev.plexusmodloader`. The Gradle plugin for mod projects is `dev.plexusmodloader.mod`, published in `plexus-gradle-plugin`.
- The plugin sets the Java toolchain, adds the API as `compileOnly`, checks `plexus.mod.json` with the loader's own reader (`validatePlexusModJson`, part of `check`), and adds run and test tasks such as `runClient`, `runServer` and `worldCreateSaveTest`.
- `templates/plexus-mod-template` is a standalone Gradle project to start from.
- The public Maven repository is `https://www.plexusmc.net/maven/`. `publishSdk` fills it with only what a mod project resolves: the API and runtime modules, the adapters and game layers of the supported versions, the plugin with its marker, and the template. The installer, examples, test mods and tools are left out.
- Public artifacts have no source jars. JavaDoc jars exist only for the API modules mods compile against. `publishToMavenLocal` publishes source and JavaDoc jars.
- `verifySdkRepository` checks the repository folder after publishing. Older versions stay in it.
- Mod projects look in the public repository first, then in Maven Local. `-PplexusLocalSdk` puts Maven Local first, for testing a local build.

## Consequences

- JavaDoc is part of `check`, so errors in API documentation fail the build.
- If the public repository cannot be reached, Gradle fails and does not fall back to Maven Local. Use `--offline` when working offline.
