# ADR-0049: Loader hook calls in Fabric and Quilt Mixins

- Status: Accepted (2026-11-09)
- Related: [ADR-0020](0020-fabric-mixin-and-runtime-fidelity.md), [ADR-0027](0027-quilt-mods-on-poly-mod-loader.md), [ADR-0048](0048-qsl-and-quilt-config-before-26-1.md)

## Context

Fabric Loader and Quilt Loader patch a call to their own `Hooks` class into the game: `Hooks.startClient(File, Object)` in the constructor of `Minecraft`, and `Hooks.startServer(File, Object)` in the dedicated server's `Main.main`. Mod entrypoints run there.

Plexus Mod Loader does not apply that patch. Its version adapters insert their own call, `onModInitialization()V`, at the same places.

Some mods inject at the loader's call. owo-lib does so to freeze registries right after the entrypoints. It has one handler per loader in a Mixin `@Group` that requires exactly one of them to apply. On Plexus Mod Loader neither handler found its target, and Mixin stopped the game.

## Decision

1. `InjectionPointReplacement.Placement.LOADER_HOOK` describes an injection point at a loader's hook call. `GameVersionAdapter.modInitializationCalls()` names the class, method and call that Plexus Mod Loader has there, for the client and the dedicated server.
2. When no host loader runs the game, `LoaderHookCalls` in the Fabric bridge rewrites the Mixin class before Mixin reads it. Annotation strings that exactly match a loader's hook call are replaced with the Plexus call, and the change is logged once per class. Next to Forge or NeoForge nothing is rewritten.
3. When a class targets the calls of both loaders, only the Fabric Loader call moves. The Quilt one stays without a target, so a `@Group` that expects exactly one handler is satisfied.

## Consequences

- owo-lib's Mixins apply on the client and on the dedicated server.
- Only annotation strings are rewritten. A Mixin whose code calls the loader's `Hooks` class is not supported.
- The Plexus call has no arguments. An injection that expects the `File` and `Object` arguments does not get them.
- The call runs the initialization of all mods in Plexus Mod Loader's order (Plexus mods, then Fabric and Quilt entrypoints), not Fabric Loader's internal code.

## Alternatives considered

- **Apply Fabric Loader's game patch and ship its `Hooks` class.** Rejected: it would add a second way to run entrypoints and bring in Fabric Loader internals.
- **Relax `@Group` in Mixin.** Rejected: it would change Mixin's behaviour for every mod.
- **Leave such mods out.** Rejected: many mods depend on owo-lib.
