# ADR-0001: First target version, Minecraft 26.2 on Java 25

- Status: accepted, 2026-10-19

## Context

Bootstrapping, checking transformation targets and running integration tests all need one exact Minecraft version to work against. Minecraft has shipped without obfuscation since 26.1, so 26.2 classes carry Mojang's original names. The 26.2 version manifest requires Java 25.

## Decision

- Minecraft 26.2 is the first target, and Java 25 is the toolchain for every module.
- Transformation targets on 26.x are written with Mojang's names and JVM descriptors. No mapping layer is involved.
- A further version gets its own adapter module. The rules of one adapter are not reused for another version automatically.

## Consequences

- 26.2 is now one of several supported versions. [ADR-0011](0011-multiple-minecraft-versions.md) defines how they are organised, and `gradle/minecraft-versions.properties` is the list that counts. The default version is 26.3.
- Versions before 26.1 are obfuscated and do need mappings. [ADR-0019](0019-obfuscated-minecraft-versions.md) covers them.
