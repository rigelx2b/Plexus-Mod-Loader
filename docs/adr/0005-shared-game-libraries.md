# ADR-0005: Libraries shared with Minecraft use Minecraft's versions

- Status: accepted, 2026-10-19

## Context

Plexus Mod Loader runs on the same JVM class path as Minecraft's libraries ([ADR-0003](0003-game-class-loader.md)). If it brought its own version of gson or slf4j, the class path would hold two versions of the same classes.

## Decision

- gson and slf4j-api are pinned to the versions in the Minecraft 26.2 manifest: gson 2.14.0 and slf4j-api 2.0.17. They are set in `gradle/libs.versions.toml`.
- Plexus Mod Loader depends on the logging API (slf4j) only. Minecraft's libraries provide the log4j implementation, so the loader and the game write to one log, `logs/latest.log`, in order.

## Consequences

- These pins must be reviewed whenever the supported Minecraft versions change.
- The installer leaves gson and slf4j-api out of the launcher profile and uses the game's copies ([ADR-0017](0017-launcher-profile-installation.md)).
- Unit tests have no slf4j implementation, so they check results and not log output.
