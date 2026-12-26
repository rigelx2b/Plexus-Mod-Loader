# ADR-0044: Native API removal of game content, and loot edits

- Status: Accepted (2026-11-07)
- Related: [ADR-0010](0010-native-api-game-layer.md), [ADR-0042](0042-native-api-registration-events-and-owned-registries.md)

## Context

Mods could add spawns, features, trades and loot. They also need to take the game's own entries out: a spawn of a biome, an ore feature, a villager trade, a drop. The game keeps these in code, in private lists or in data, depending on the kind and the version.

## Decision

1. **A removal is a declaration, applied before the additions.** It is on the same registrars:
   - `WorldgenRegistrar.removeSpawn` and `removeFeature`
   - `TradeRegistrar.removeVillagerTrades` and `removeWanderingTrades`

   The game layer applies the removals of all mods first and all additions after them. A mod replaces a game entry by removing it and adding its own, in any load order, and trades that mods add are not removed.
2. **Trades are removed by the item they give.** Trades have no ID that is stable across versions, and the result item exists in all of them. Level 0 means every level.
3. **Rules.** The methods are `PREVIEW` and work only in the registration phase; later calls throw `IllegalStateException`. Unknown names are logged and skipped (`PLEXUS-WORLDGEN-007`, `PLEXUS-TRADE-005`).
4. **Implementation per version.**
   - Spawns and features: the biome's own lists are rebuilt without the entry. On 26.3 spawns are an environment attribute of the biome, and that entry is rebuilt.
   - Trades up to 1.21.11: each game listing of an affected pool is wrapped, and the wrapper returns no offer when the offer gives a removed item. The game then draws another.
   - Trades from 26.1: the loaded trade sets are filtered.
5. **Loot edits work on the rolled items.** `LootTableEdits.addPool`, `removeItem` and `replaceItem` make listeners for the loot event. The loot table itself is not changed.

### Alternatives considered

- **Change the loot tables in place.** Their shape differs in every version, and their entries cannot be addressed.
- **Remove trades with a predicate over the game's objects.** This would put Minecraft types in the public API.
- **Remove trades by index or class.** Both change between versions.
- **Override trade tags with a data pack from 26.1.** This would drop trades that other data packs add.

## Consequences

- Removing a loot item does not make the game roll another one in its place.
- A wrapped trade listing still runs before its offer is discarded. A map trade may still search for a structure.
- Villagers and chunks that already exist keep their offers and features.
- The game layer reads private lists by reflection, so a Minecraft update that renames them needs a change there.
