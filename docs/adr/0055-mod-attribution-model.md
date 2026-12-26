# ADR-0055: Mod attribution, from class origin to mod ID, for every loader

- Status: Accepted (2026-12-05)
- Related: [ADR-0003](0003-game-class-loader.md), [ADR-0015](0015-fabric-nested-jars.md), [ADR-0020](0020-fabric-mixin-and-runtime-fidelity.md), [ADR-0021](0021-forge-on-polyloader.md), [ADR-0026](0026-neoforge-on-poly-mod-loader.md), [ADR-0037](0037-translate-intermediary-mods-on-the-players-machine.md)

## Context

An error report should name the mod it belongs to, whether that is a Plexus, Fabric, Quilt, Forge or NeoForge mod. In a game with mods of several loaders this is where the hard errors come from.

Almost every mod class has a code source that names a file, but the file alone is not enough:

- Nested jars run from extracted copies (ADR-0015), and Fabric mods before 26.1 run from copies translated to Mojang's names (ADR-0037). Their code source is a path in a cache, not the file the player installed.
- One file can declare several mods.
- Classes that a bridge's transformer generates come from no file.
- A game class changed by Mixin still has the game jar as its source.

## Decision

1. **An attribution index is built at discovery, before any mod code runs.** For every file handed to a class loader or a host loader (installed jars, extracted nested copies, translated copies, FML module locations), it holds the file the player installed, the loader and the mod IDs declared in it. The startup report contains the index, with file names only.
2. **Class to mod.** A class is looked up in the index by the file it was loaded from. Every answer carries its precision:
   - `EXACT`: the file declares one mod.
   - `FILE`: the file declares several mods. All are listed and none is picked.
   - `GENERATED`: a bridge's transformer made the class.
   - `UNKNOWN`: there is no code source, or the index does not hold the file.

   Package names are never used to guess an owner.
3. **Method to mod.** A stack frame in a method that Mixin merged into a class carries `@MixinMerged`, which names the Mixin class; that class is then attributed by point 2. A frame in a method changed by a Plexus transformation rule names the rule and the mod it belongs to. This is read from class files when a report is written, never on each call. The transformation report also lists the classes that a bridge's transformer changed.
4. **Ownership is recorded at registration.** Listeners, key bindings, HUD layers, system providers, system extensions and transformation rules carry the ID of the mod that registered them. The stack of an error is attributed only when the error is reported.
5. **Reports name the mods.** Error reports, such as a failed launch or a failing listener (`PLEXUS-EVENT-001`), gain a line with the mods on the error's stack, each with its precision.

Mods can use the same lookup through `ModContext` and the types in `dev.plexusmodloader.api.diagnostics` (`ModAttribution`, `ClassOwner`, `FrameOwner`, `MethodChange`, `AttributionPrecision`).

## Alternatives considered

- **Guess by package name.** Wrong for shaded libraries, for mods that share a library package, and for mods whose package does not match their ID.
- **Walk the stack on every call.** This would name a caller for each event, but it costs time on every frame and tick.
- **Attribution for Plexus mods only.** Easy, but it leaves out the mods of other loaders, where most of these errors start.

## Consequences

- Bridges must report the copies they make and the classes they generate. A copy a bridge does not report shows as `UNKNOWN`, not as a wrong mod.
