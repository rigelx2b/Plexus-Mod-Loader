# ADR-0020: Run Fabric mods as Fabric Loader does

- Status: accepted (2026-10-22)
- Related: [ADR-0003](0003-game-class-loader.md), [ADR-0005](0005-shared-game-libraries.md), [ADR-0013](0013-transform-order-callsite-access.md), [ADR-0014](0014-cross-loader-dependencies-and-link-check.md), [ADR-0016](0016-fabric-loader-api.md), [ADR-0018](0018-fabric-class-tweakers.md)

## Context

Most Fabric mods, and Fabric API itself, use Mixin. Running real mods showed that Mixin alone is not enough: they also rely on interface injection, `@Environment` stripping, Fabric Loader's initialization point, transformed game libraries, and vanilla calls that are still in place when their mixins look for them.

## Decision

1. **Mixin.** Plexus Mod Loader ships the Mixin and MixinExtras versions that Fabric Loader 0.19.5 uses (`sponge-mixin` 0.17.4+mixin.0.8.7, MixinExtras 0.5.5). `PlexusMixinService` reads class bytes from the game class loader. The startup order and the compatibility level per mod follow Fabric Loader.
2. **Bridge stage.** A bridge can return a `BridgeClassTransformer` from `ModLoaderBridge.classTransformer`. The game class loader applies it to every class after Plexus Mod Loader's own early transformations, and defines Mixin's synthetic classes.
3. **Order in the Fabric stage.** Fabric Loader's own transformations come first: `@Environment` stripping on mod and library classes, class tweaker changes on Minecraft classes. Mixin comes next and reads classes in that state.
4. **Interface injection** (`inject-interface`) has the meaning it has in Fabric Loader. `extend-enum` was added later and works the same way.
5. **Environment stripping** refuses to load classes of the other side and removes members and interfaces of the other side.
6. **Initialization point.** The `main`, `client` and `server` entrypoints run where Fabric Loader runs them: after Minecraft's bootstrap and before the server or the client window starts. The version adapter marks the place (`GameVersionAdapter.bindModInitialization`). `preLaunch` runs before the game, right after Mixin is ready. Plexus mods still initialize before Minecraft starts.
7. **Game libraries.** When a mod of another loader is loaded, the game class loader can also transform Minecraft's library jars. Libraries that Plexus Mod Loader uses itself stay in the parent loader.
8. **Built-in rules keep vanilla calls in place.**
   - `InvokeHookAtCall` calls a hook before or after a call and leaves the call there.
   - Rules that replace a call, end a method early or hook its return run after the bridge stage, so mixins still find the vanilla code.
   - If a mixin has already taken over a call that a rule wants to redirect, the rule is left out for that class with a warning (`PLEXUS-TRANSFORM-011`).
9. **Same verdicts as Fabric Loader.**
   - A missing or unreadable Mixin configuration does not block a mod (`PLEXUS-COMPAT-136`). A `required` one that needs a newer Mixin does (`PLEXUS-COMPAT-132`).
   - A class tweaker target that this game lacks is skipped (`PLEXUS-COMPAT-137`). A target outside the game jar still blocks the mod (`PLEXUS-COMPAT-128`).
   - Entrypoints written with `::` are supported.
10. **Link check.** Injected interfaces count as supertypes. References that belong to the other side or to another loader's code path are reported without blocking the mod (`PLEXUS-COMPAT-113`).

The game class loader is the thread's context class loader before Mixin and `preLaunch` run. `FabricLoader.getGameInstance` returns the client, or the dedicated server once it runs; during a server's `onInitialize` it is `null`, as in Fabric.

## Consequences

- This changes three earlier decisions: libraries can be transformed when mods of other loaders are present (ADR-0003), a missing class tweaker target no longer blocks a mod (ADR-0018), and a Plexus mod that depends on a Fabric mod can use its classes but may run its entrypoint before that mod is initialized (ADR-0014). [ADR-0022](0022-mods-initialized-event.md) adds an event for the last case.
- The initialization point and the built-in rules name Minecraft methods, so each new version adapter has to check them against the game jar.
- `PlexusMixinService`, `MixinCompatibility`, `EnvironmentStripper` and `InterfaceInjector` are adapted from Fabric Loader (Apache-2.0) and have to follow its changes.
- [ADR-0027](0027-quilt-mods-on-poly-mod-loader.md) extends the Fabric bridge to Quilt mods. [ADR-0037](0037-translate-intermediary-mods-on-the-players-machine.md) adds the `intermediary` namespace for versions before 26.1.
