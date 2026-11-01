[English](README.md) | [한국어](README.ko.md)

# native-showcase-mod

An example demonstrating all areas of the Plexus Mod Loader Native API in a single mod. It also serves as the baseline mod for verifying behavior on actual 26.2.

| Area | Content |
|---|---|
| Content | Glowing block `glow_block` (light level 12, requires pickaxe, grants `spark` on use), item `spark`, food `star_fruit`, creative tab placement |
| Data | Loot table, 2 recipes, `#minecraft:mineable/pickaxe` tag (`src/main/resources/data`) |
| Resources | Block states, models, item models, textures, English and Korean names (`src/main/resources/assets`) |
| Commands | `/showcase info`, `/showcase add <a> <b>` (returns result), `/showcase place <pos>` (permission level 2) |
| Networking | Channel `native_showcase:greetings`. Server → client greeting on connection, client → server response |
| Events | `PlayerEvents.JOINED`, `BlockEvents.BROKEN`, `ClientEvents.TICK` |
| Interaction Events | Warded block `warded_block` (`InteractionContent`): cannot be broken without a spark (`BlockEvents.BREAK`, `EventPriority.HIGH`), rejects placement on top, use, entity use, and entity attack (`PLACE`, `USE_BLOCK`, `USE_ENTITY`, `ATTACK_ENTITY`), rejects use of items named "Sealed" (`USE_ITEM`), records placed location (`PLACED`). 6 game tests |
| Lifecycle Events | `LifecycleContent`: logs server `STARTING`/`STOPPED`, Overworld `LOADED`/`SAVING`/`UNLOADED`, counts respawns in entity data (`PlayerEvents.COPY`, `RESPAWNED`), records `EntityEvents.JOINED_WORLD` and `DIED`. 2 game tests (death and respawn of connected mock player) |
| Tags | `TagContent`: adds entries via code to `#native_showcase:warded` (used for warded block checks), `#native_showcase:sparkly`, and `#minecraft:mineable/pickaxe`. 2 game tests for `TagView`, `isBlockIn`, and `isIn` |
| Creative Tab | Mod tab "Native Showcase" (`ContentRegistrar.creativeTab`): glowing block icon, mod items, and amethyst shard. Second page of the creative inventory screen |
| Client | Key binding `K` (displays action bar), HUD layer |
| Game Tests | 9 (`ShowcaseGameTests`) |

```powershell
.\gradlew.bat :plexus-bootstrap:nativeApiGameTests      # 9 game tests (headless)
.\gradlew.bat :plexus-bootstrap:clientWorldReloadTest   # Client: key binding, HUD, network round-trip (opens a window)
.\gradlew.bat :plexus-bootstrap:runClient               # Play directly
```
