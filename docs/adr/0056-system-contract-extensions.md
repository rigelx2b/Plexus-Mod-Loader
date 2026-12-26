# ADR-0056: System extensions, several replacement points, and order between systems

- Status: Accepted (2026-12-05)
- Related: [ADR-0006](0006-system-replacement.md), [ADR-0055](0055-mod-attribution-model.md)

## Context

ADR-0006 lets one mod replace a system of the loader. It had no way to add behaviour without replacing, a system could be replaced only as a whole, and systems could not depend on each other. Systems that several mods want to add to at the same time need all three.

## Decision

1. **Replacement points.** A system definition may name points. Each point is resolved on its own with the rule of ADR-0006: no replacement means the default, one replacement is used, and more than one needs `override` or the launch stops with `PLEXUS-SYSTEM-001`. An entry in `replacesSystems` may name a `point`. An entry without one replaces the whole system, so older mods keep working.
2. **Extensions are declared separately.** `extendsSystems` in `plexus.mod.json` adds an extension class to a point, with optional `before` and `after`. Any number of mods may extend one point, and extensions never conflict with each other. The contract of each system says what an extension at a point may do. An unknown point is `PLEXUS-SYSTEM-007`; a point that cannot be extended is `PLEXUS-SYSTEM-008`.
3. **Extensions belong to the system, not to its implementation.** They are called around whichever implementation is active. Replacing a point does not drop the extensions of other mods, and a replacement cannot opt out of them.
4. **The order is fixed before the start.** `before` and `after` name mod IDs. After those come mod dependencies, then the mod ID, so the same set of mods always gives the same order. A cycle stops the launch with `PLEXUS-SYSTEM-009`, which names the mods and the point.
5. **Failure rules differ on purpose.** A replacement that fails stops the launch (`PLEXUS-SYSTEM-003`); the default is never used silently in its place. An extension that cannot be created also stops the launch (`PLEXUS-SYSTEM-010`). An extension that throws while the game runs is reported once with its mod ID (`PLEXUS-SYSTEM-011`) and stays off, and the system goes on, as `EventBus` does with a failing listener.
6. **Dependencies and lifecycle.** A system definition lists the systems it requires. Providers are created and started in dependency order and stopped in reverse order. Start and stop callbacks are optional (`SystemLifecycle`). A provider may look up only the systems its own system declares; any other lookup throws `IllegalArgumentException`.
7. **Capability.** `extendsSystems` needs the capability `system.provider.extend`. Replacing still needs `system.provider.replace`.
8. **Report.** The startup report lists the active provider of each point with its mod, and the extensions in call order with theirs.

## Alternatives considered

- **Extensions as events.** An event cannot change a value in a defined order or record who consumed an input. Events remain the way to observe.
- **Let the replacement call the extensions.** It could forget or reorder them, and other mods would lose their extensions because of a mod they have nothing to do with.
- **Numeric priorities.** Numbers invite a race for the highest value and say nothing about intent. `before` and `after` can be shown in a diagnostic.

## Consequences

- Each system has to define its points and what an extension may do at each.
- Every extension adds a call where its point is used.
- [`examples/custom-system-mod`](../../examples/custom-system-mod/README.md) replaces and extends the `brand` point of `plexus:game_brand`, the only system in 3.0.0. Several points, dependencies between systems and lifecycle callbacks are covered by unit tests with test systems.

## Open question: starting without a broken replacement

A replacement that fails stops every launch until the player removes the mod. The chosen direction is an explicit choice for one start with the default of one named system, on the loading screen or, for a dedicated server, with a system property. A silent fallback and a switch that turns off all replacements were rejected. Version 3.0.0 has no such start.
