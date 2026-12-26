# ADR-0007: Transformation cache and transformations declared by mods

- Status: accepted, 2026-10-19. Extended by [ADR-0013](0013-transform-order-callsite-access.md)

## Context

Transforming the same classes on every start is wasted work, but a stale or damaged cached class would be worse. Mods also need a way to declare transformations that pass the same checks as the built-in rules ([ADR-0004](0004-transformation-engine.md)).

## Decision

Cache:

- The key is one SHA-256 over everything that can change the result: the original class bytes, the normalised rules, and the engine's fingerprint (loader version, engine revision, ASM). No separate invalidation is needed.
- An entry is a `<digest>.polyclass` file holding a checksum and the class file. It is written to a temporary file and then moved into place.
- A damaged entry is deleted and the class is transformed again (`PLEXUS-TRANSFORM-008`). A failed write is only a warning (`PLEXUS-TRANSFORM-009`).
- The default folder is `.plexus/transform-cache` in the game folder. `-Dplexus.transformCacheDir=none` turns the cache off.

Mod transformations:

- A mod lists rules under `transforms` in `plexus.mod.json` and needs the capability `internal.bytecode.transform` (`PLEXUS-METADATA-012` without it).
- Rule IDs have the form `<mod id>:<path>`. Another mod's namespace or an unknown action is `PLEXUS-METADATA-015`.
- Mod rules go through the same planning as built-in rules. `onFailure` is `disable_rule` by default, or `abort_startup`.

## Consequences

- `.plexus/transformation-report.json` records for each transformed class whether it came from the cache.
- Sets in a rule must be sorted before hashing. The iteration order of `Set.copyOf` changes between JVM runs, which would change the key every time.
- ADR-0013 added more actions for mods, an order between rules and a size limit for the cache.
