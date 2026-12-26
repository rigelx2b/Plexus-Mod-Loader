# ADR-0042: Native API registration events and mod-owned registries

- Status: Accepted (2026-11-06)
- Related: [ADR-0010](0010-native-api-game-layer.md), [ADR-0011](0011-multiple-minecraft-versions.md), [ADR-0040](0040-native-api-tool-and-armor-materials.md), [ADR-0044](0044-native-api-removals-and-loot-edits.md)

## Context

A mod registers content as declarations: it calls a registrar of `ModContext`, the runtime stores a record, and the game layer reads the records when it installs content (ADR-0010). Three kinds of things do not fit that:

- things without a Minecraft type, such as a typed config file or a registry of plain Java values
- things that must be built at a moment the game chooses, with the game's own builders
- registries that one mod owns and other mods fill, which need an order and an end

## Decision

1. **Plain Java first.** A feature that needs no Minecraft type is a plain class in `plexus-game-api`, without a declaration or game layer code. `ConfigSpec` and `ModRegistry` are such classes.
2. **Mod-owned registries.** The owner calls `ModRegistry.create(id, type)`. Other mods call `ModRegistry.find(id, type)` and `register(key, value)`. The owner calls `freeze()` when the entries should stop changing; after that, registering fails and the `onFreeze` listeners run once. Mods register in the loader's initialization order, which follows their dependencies. Raw IDs are the registration order and can differ between sides and sessions, so saved or sent data uses the entry's `ResourceId`.
3. **Registration events for things the game builds.** When a kind needs the game's builders at a moment the game picks, the game layer is to publish an event whose listener gets a registrar that is valid only during the call. This is the pattern for such kinds. No registration event exists in the API yet, and mods cannot register fluids.
4. **Data stays a declaration.** Items, blocks, attributes and trades use the registrars of `ModContext`. Features of an item or block are properties of its definition (ADR-0040).
5. **Read-only queries belong to the views.** Recipe lookup, for example, is a method of `WorldView` that returns the Minecraft-free `RecipeLookup`.
6. **Events that edit data the game produces** give the listener a small mutable view that is valid only during the call, such as `LootDrops`. The game layer uses the edited result.

## Consequences

- `ConfigSpec` and `ModRegistry` behave the same on every version, because they hold no game type.
- `ModRegistry.create` throws when the ID is taken. Code that can run twice in one JVM calls `find` first.
- Registries are not sent to clients, not saved in a world and not filled from data packs. A mod that needs a client to know the entries sends their IDs over a `PayloadChannel` or a `ConfigurationExchange`.
