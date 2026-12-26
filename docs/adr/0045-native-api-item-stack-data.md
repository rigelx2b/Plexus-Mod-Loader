# ADR-0045: Native API item stack data

- Status: Accepted (2026-11-07)
- Related: [ADR-0010](0010-native-api-game-layer.md), [ADR-0035](0035-promote-early-minecraft-versions-to-supported.md)

## Context

Mods need the data that the game keeps on item stacks: enchantments, lore, unbreakable and custom model data. On 1.20.1 and 1.20.4 the game stores them as NBT tags. On 1.21.1 and later it uses data components. Enchantments are a fixed registry on 1.20.x and come from data on later versions.

## Decision

1. **One typed API.** `ItemStackRef` has these pairs:
   - `enchantments()` and `setEnchantment(id, level)`
   - `lore()` and `setLore(lines)`
   - `unbreakable()` and `setUnbreakable(boolean)`
   - `customModelData()` and `setCustomModelData(Integer)`

   Values are plain Java types. There is no accessor for any vanilla component by ID, because NBT and components do not agree on what a component is.
2. **Two backends in the game layers.** 1.20.1 and 1.20.4 read and write NBT. The later versions use data components. Where custom model data is a list of values, the API reads its first number and writes a list with one number.
3. **Enchantments from data need a server.** From 1.21, `setEnchantment` looks in the registries of the last server that started. Before any server has started it throws `IllegalStateException`. An unknown enchantment throws `IllegalArgumentException` on every version.
4. **Text is plain.** Lore lines are plain strings. Formatting is dropped when reading and cannot be written.
5. **Rules.** The methods are `PREVIEW` and belong to the server thread. On an empty stack, setters throw `IllegalStateException` and getters return empty values.

### Alternatives considered

- **Expose data components, with a shim over NBT on 1.20.x.** This would put the component model into the public API and force it on versions that do not have it.
- **Support 1.21.1 and later only.** Every Native API feature has to work on all supported versions.
- **Pass `Enchantment` objects.** They are Minecraft types.

## Consequences

- The stored enchantments of enchanted books are separate data and are not covered.
- Enchantment levels go from 0 to 255 on every version.
- Supporting another vanilla field means one method pair in the API and an implementation in every game layer.
