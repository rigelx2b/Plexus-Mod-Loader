# ADR-0024: Put Forge's file systems on the JVM class path with a Java agent

- Status: accepted (2026-10-23)
- Related: [ADR-0003](0003-game-class-loader.md), [ADR-0017](0017-launcher-profile-installation.md), [ADR-0021](0021-forge-on-polyloader.md)

## Context

FML reads mod files through Forge's own file systems (`union`, `jij`, `path`, `roimfs`). Java looks for file system providers only in the system class loader, so the game class loader cannot supply them. Forge's files are downloaded only when a Forge mod is present, after the JVM has started. Java also lists its file systems only once: a jar added after the first `FileSystemProvider.installedProviders()` call brings no new file system.

## Decision

1. `plexus-bootstrap` contains a Java agent, `SystemClassPathAgent`. It only keeps the `Instrumentation` object that the JVM gives it and registers no class transformer.
2. The JVM starts the agent through `-javaagent` in the launcher profile, and through `Launcher-Agent-Class` in the manifest of `plexusmodloader-server.jar` on a dedicated server.
3. The internal interface `SystemClassPath` (`plexus-bridge-api`) passes the ability to add a jar to the loader bridges. It is absent when the JVM started without the agent.
4. Only when Forge is started for a launch, `ForgeFileSystems` does the following:
   1. Before any download, it checks that the file systems are already on the class path or that the agent is there.
   2. After the download, it adds the four Forge libraries (the three that provide the file systems, and `unsafe`) to the system class loader.
   3. Only then does it call `installedProviders()` and check that the four file systems exist.
5. If one of these steps fails, the Forge mods are not loaded and `PLEXUS-COMPAT-206` gives the reason.

Alternatives that were rejected: giving Forge's jars to every player, starting a second JVM, changing JDK internals by reflection, and replacing the system class loader.

## Consequences

- When Forge is not started, nothing is downloaded and the class path does not change.
- A profile or server made by an installer without the agent has to be installed again before it can run Forge mods. `PLEXUS-COMPAT-206` says so.
- Code that calls `installedProviders()` before Forge is set up stops Forge mods from loading. `PLEXUS-COMPAT-206` names this cause.
