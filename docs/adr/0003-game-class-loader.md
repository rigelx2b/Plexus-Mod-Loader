# ADR-0003: A game class loader instead of a Java agent

- Status: accepted, 2026-10-19

## Context

Plexus Mod Loader has to check and transform Minecraft classes before they are defined. A Java agent needs an extra launch option, sees JDK and library classes too, and is limited once a class is loaded. Writing a transformed game jar to disk would mean a new jar for every combination of mods.

## Decision

- `GameClassLoader` in `plexus-runtime-impl` defines the game classes and the mod classes. Each class passes through the transformation engine first.
- Classes in its own jars are loaded child-first. JDK packages and Plexus Mod Loader's `api`, `bootstrap`, `game`, `internal` and `runtime` packages always come from the parent, so mods and the loader share one copy of the API. The game layer is the exception ([ADR-0010](0010-native-api-game-layer.md)).
- The transformation plan is fixed from the bytes of the game jar before this loader is created.
- The loader opens its jars itself and closes them in `close()`. `URL.openStream()` left files in the JDK's global jar cache, which kept jars locked on Windows.

## Consequences

- The scope of transformation is clear: only what this loader defines can be changed.
- Only one loader in a JVM can own the game classes. Fabric's Knot or FML cannot run beside it, so other loaders' mods need bridges.
- Resources were first looked up parent-first. They are now child-first, like classes.
- When a mod of another loader is loaded, this loader also owns Minecraft's library jars so that Mixin can transform them. Libraries the loader itself uses stay on the parent.
