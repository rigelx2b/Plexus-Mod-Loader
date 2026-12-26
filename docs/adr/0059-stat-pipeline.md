# ADR-0059: Stat pipeline for entity attributes

- Status: Accepted (2026-12-05); design only, not implemented in 3.0.0
- Related: [ADR-0010](0010-native-api-game-layer.md), [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0055](0055-mod-attribution-model.md), [ADR-0056](0056-system-contract-extensions.md)

## Context

The Native API can declare attributes and add modifiers to an entity, and the game computes the final value. Nothing records which mod a modifier came from, so a player or a mod cannot see why a value is what it is. The modifier's ID does not tell: on 1.20.1 and 1.20.4 the game identifies modifiers by a UUID, and on later versions a mod may use any namespace.

This record fixes the design of a system that would solve this. In 3.0.0 the game computes attribute values itself, without this system.

## Decision

1. **One system owns the computation of attribute values**, with one point, `compute`, under ADR-0056. The default does the game's computation again and must give exactly the game's result on every version. Game tests have to compare the two.
2. **The computation has named stages**: the base value, `ADD_VALUE`, `ADD_MULTIPLIED_BASE`, `ADD_MULTIPLIED_TOTAL` and the range limit, plus stages that extensions add. Each stage can report its source, its amount and the running value. The game's cached value stays, so the computation runs only when the game would run it.
3. **The source of a modifier is recorded when it is added**, not read from its ID. For modifiers added outside the Plexus API it is the calling class, looked up as in ADR-0055. Modifiers of the game itself belong to `minecraft`. Everything else is `UNKNOWN`.
4. **Sources are not saved.** The world keeps modifiers as the game writes them. After loading, a saved modifier has the source `UNKNOWN`, and the namespace of its ID is only a hint.
5. **The breakdown is built on request**, not kept for every entity.
6. **Balance changes are not part of the loader.** A mod can build them as extensions or as a replacement of `compute`.

## Alternatives considered

- **Take the source from the modifier's ID.** It is a UUID on 1.20.x, and a free choice of each mod later.
- **An event for each modifier change.** Mods could observe changes, but there would be no order of stages and no breakdown.
- **Replace `AttributeInstance`.** The game and other loaders' mods use the class directly, and Mixins into it would break.

## Consequences

- The loader would own a computation that the game does today. If the default ever differed from the game's result, it would change the game without a mod asking for it, so the comparison tests are a condition for shipping it.
- Mixins of other mods into the game's computation would no longer take effect where the system replaces it, and would have to be reported.
