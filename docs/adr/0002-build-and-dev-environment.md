# ADR-0002: Build and development environment

- Status: accepted, 2026-10-19

## Context

The same build, tests and game runs must work from IntelliJ and from the command line. Minecraft files must be fetched reproducibly and must never be in the repository. Fabric Loom and NeoGradle assume the launch structure of their own loaders, while Plexus Mod Loader has its own bootstrap and class loader ([ADR-0003](0003-game-class-loader.md)).

## Decision

- Gradle Wrapper 9.8.1 with a pinned `distributionSha256Sum`, Kotlin DSL scripts, and library versions in `gradle/libs.versions.toml`.
- Shared settings are convention plugins written in Java in the included build `build-logic`. `plexus.java-conventions` sets the Java 25 toolchain, `-Xlint:all -Werror`, JUnit 6, and Spotless with palantir-java-format, which runs as part of `check`.
- The project has its own plugin, `plexus.minecraft-dev`, for preparing and running the game. It follows Mojang's version manifest and checks every downloaded file against the manifest's SHA-1. The server jar and libraries unpacked from the server bundle are checked with SHA-256.
- Downloads are cached in `~/.gradle/caches/plexus-minecraft` and shared between checkouts.

## Consequences

- The plugin depends on the format of Mojang's manifest. If that changes, `LibraryRules` and `MinecraftDistributionInstaller` need changes.
- Minecraft files stay under Mojang's EULA and are not redistributed.
- New Java syntax may have to wait until the formatter supports it.
