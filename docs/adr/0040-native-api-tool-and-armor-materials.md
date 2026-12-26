# ADR-0040: Native API tool and armour materials

- Status: Accepted (2026-11-05)
- Related: [ADR-0010](0010-native-api-game-layer.md), [ADR-0011](0011-multiple-minecraft-versions.md), [ADR-0035](0035-promote-early-minecraft-versions-to-supported.md)

## Context

Most content mods need their own tool and armour materials. The game types behind them differ between the supported versions:

| Versions | Tools | Armour |
|---|---|---|
| 1.20.1, 1.20.4 | `Tier` interface with a numeric level; tool classes take the tier | `ArmorMaterial` interface; `ArmorItem` takes it |
| 1.21.1 | `Tier` interface with a block tag instead of a level; attack values are item attributes | `ArmorMaterial` record in a registry, with its texture layers |
| 1.21.11 and later | `ToolMaterial` record; `Item.Properties` helpers fill the item's components | `ArmorMaterial` record that names an equipment asset; repair items are a tag |

## Decision

1. **The material is data in the item definition.** `ItemDefinition` has the optional parts `tool` (`ToolDefinition`: kind, `ToolMaterialDefinition`, attack damage, attack speed) and `armor` (`ArmorDefinition`: piece, `ArmorMaterialDefinition`). `ToolKind`, `MiningTier`, `ArmorPiece` and `ArmorEquipSound` hold no Minecraft type. The definition travels through the existing item declaration.
2. **The game layer absorbs the difference.** Each game layer has a class `Equipment` that builds the item for its version.
3. **The mining tier is a closed enum.** `MiningTier` goes from `WOOD` to `NETHERITE`. It maps to the harvest level on 1.20.x and to the tag `minecraft:incorrect_for_<material>_tool` on later versions. A tier between two vanilla tiers would need its own block tags and is not offered.
4. **Repair items are item IDs.** Before 1.21.11 the game layer builds the repair ingredient when the game asks for it. From 1.21.11 the game wants a tag, so the loader writes one item tag per repair item, `plexus:repairable_by/<namespace>/<path>`, into its generated data pack.
5. **Version differences are documented** in the JavaDoc of `ToolDefinition` and `ArmorMaterialDefinition`:
   - Attack damage of swords, pickaxes and hoes is a whole number on 1.20.x, and of swords on 1.21.1. The value is rounded there.
   - 1.20.x reads armour textures only from the `minecraft` namespace. The texture name is `<namespace>_<path>`, and the files go in `assets/minecraft/textures/models/armor/`. 1.21.1 uses the mod's namespace. 1.21.11 and later need an `equipment/<path>.json` asset.
   - `ItemBehavior` callbacks are ignored for tools and armour, as for block items.
6. **No tool or armour classes are exposed.** Special attacks and set bonuses are written with events.
7. **Fuel, composting and flammability follow the same rule.** They are values of `ItemDefinition` and `BlockDefinition`, not separate registrations. The game layer applies them where the version keeps them: burn times through hooks on the game's fuel table (`ModFuel`), and fire odds in the two maps of the fire block (`Flammability`).

## Consequences

- One declaration works on every supported version, and only the game layers contain Minecraft names.
- A Minecraft version that changes these types again needs a new `Equipment`.
- An item is a tool, armour or food, never two of them. The definition rejects a combination.
- Not offered: custom tiers, armour trims, dyeable layers and horse armour.
