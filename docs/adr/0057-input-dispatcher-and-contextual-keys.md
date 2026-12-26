# ADR-0057: Input dispatcher and contextual keys

- Status: Accepted (2026-12-05); design only, not implemented in 3.0.0
- Related: [ADR-0029](0029-poly-key-codes.md), [ADR-0055](0055-mod-attribution-model.md), [ADR-0056](0056-system-contract-extensions.md)

## Context

With the Native API a mod can register key bindings and observe input (`KEY_INPUT`, `MOUSE_BUTTON`, `MOUSE_SCROLL`). A mod cannot consume a key in a defined order, nobody can see which mod handled a key, and the game reports a conflict for any two bindings on one key. A key used only while flying and the same key used only on foot never act at the same time.

This record fixes the design of a system that would solve this. In 3.0.0 the only system is `plexus:game_brand`.

## Decision

1. **One system owns key dispatch**, with two points under ADR-0056: `dispatch` sends a key event to the matching bindings, and `conflicts` decides whether two bindings conflict. The default keeps the game's behaviour on every version.
2. **The owner of a binding is known at registration.** A Plexus binding carries its mod ID. A binding of another loader's mod is an instance of the game's `KeyMapping`, so its class says nothing about the mod. Its owner is the class that created it, looked up as in ADR-0055, or `UNKNOWN`.
3. **Consuming a key is separate from observing it.** `KEY_INPUT` stays observe-only, so existing mods behave the same. A handler that may consume a key is an extension of `dispatch`. The first one that consumes it stops later handlers and the game's own handling.
4. **A binding may declare a context**: a screen condition (in the world, on any screen, on a named mod screen, always) and player states that must or must not hold, starting with flying, riding and under water.
   - Two bindings on one key conflict only when both contexts can hold at the same time. This is decided from the declared IDs, without testing any state.
   - States are tested only when a binding's key was pressed, not per frame.
   - State IDs are part of the Plexus API and carry no Minecraft types; the tests live in the game layer. An ID is never renamed or given a new meaning.
   - A mod may define states in its own namespace. A test that throws counts as not holding.
   - NeoForge's `IKeyConflictContext` is compared by screen condition only. A context that cannot be read counts as "always".

## Alternatives considered

- **Make `KEY_INPUT` cancellable.** This would change a published event for existing mods, and an event has no fixed order between mods.
- **Conflicts by key only, as the game does.** This reports conflicts that cannot happen in play.
- **Use NeoForge's context types in the API.** This would put another loader's types into the Plexus API, and they do not exist without NeoForge.

## Consequences

- Until this is implemented, Plexus Mod Loader does not change how keys are handled or how conflicts are shown.
- The game's conflict check would have to be written again for every supported version.
- Mods that read the window library directly, or change the keyboard handler with a Mixin, would stay outside the dispatcher.
