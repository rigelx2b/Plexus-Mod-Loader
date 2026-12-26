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
| Interaction Events | Warded block `warded_block` (`InteractionContent`): cannot be broken without a spark (`BlockEvents.BREAK`, `EventPriority.HIGH`), rejects placement on top, use, entity use, entity attack, and starting to dig blocks on top (`PLACE`, `USE_BLOCK`, `USE_ENTITY`, `ATTACK_ENTITY`, `ATTACK_BLOCK`), rejects use of items named "Sealed" (`USE_ITEM`), records placed location (`PLACED`) and refused breaks (`BREAK_CANCELLED`). 7 game tests |
| Lifecycle Events | `LifecycleContent`: logs server `STARTING`/`STOPPED`, Overworld `LOADED`/`SAVING`/`UNLOADED`, counts respawns in entity data (`PlayerEvents.COPY`, `RESPAWNED`), records `EntityEvents.JOINED_WORLD`, `LEFT_WORLD` and `DIED`, counts `PlayerEvents.TICK` per player, and keeps pigs alive with `EntityEvents.ALLOW_DEATH`. 4 game tests (death and respawn of connected mock player, player ticks, join and leave, a pig that survives) |
| Tags | `TagContent`: adds entries via code to `#native_showcase:warded` (used for warded block checks), `#native_showcase:sparkly`, and `#minecraft:mineable/pickaxe`. 2 game tests for `TagView`, `isBlockIn`, and `isIn` |
| Creative Tab | Mod tab "Native Showcase" (`ContentRegistrar.creativeTab`): glowing block icon, mod items, and amethyst shard. Second page of the creative inventory screen |
| Fuel, Composting, Flammability | `FuelContent`: item `ember` (`fuel(800)`, `compostable(0.5)`) burns in a furnace and goes in a composter; block `kindling_block` (`flammable(30, 300)`) is taken by fire. 3 game tests |
| Recipes | `RecipeContent`: `WorldView.recipes()` asks what a crafting grid, furnace, blast furnace, smoker, campfire, or stonecutter makes from an input. 2 game tests |
| Loot | `LootContent`: `LootEvents.MODIFY` removes the logs from the bonus chest table and adds two `spark`. 1 game test |
| Combat | `CombatContent`: `EntityEvents.KILLED_OTHER` names the player who killed a chicken, and stays silent for a death without a cause. 1 game test |
| Chat | `ChatContent`: `ChatEvents.MESSAGE` upper-cases a message that starts with `shout ` and drops one that contains `spoiler`; a second listener sees the edited text. 1 game test |
| Sleep and gliding | `SleepContent`: `PlayerEvents.ALLOW_SLEEPING` denies a bed, `EntityEvents.STARTED_SLEEPING` and `STOPPING_SLEEP` report it, `PlayerEvents.ALLOW_FALL_FLYING` denies a glide. 2 game tests |
| Transfer | `TransferContent`: `WorldView.itemStorage` of a chest and of a furnace seen from three sides, `fluidStorage` of a cauldron. 3 game tests |
| Trades | `TradeContent`: `TradeRegistrar` adds a novice farmer trade, an apprentice toolsmith trade with two payment items, and a common and a rare wandering trader trade; a profession and an item that are not installed are skipped with `PLEXUS-TRADE-001`. 2 game tests |
| Biome changes | `BiomeChanges`: `WorldgenRegistrar.addSpawn` adds ocelots to the overworld biomes and skips a mob that does not exist. 1 game test |
| Recipes by result | in `RecipeContent`: `RecipeLookup.producing` lists the recipes that make oak planks and iron ingots. 1 game test |
| Config, Registry | `ApiToolsContent`: `ConfigSpec` reads `showcase-settings.properties` (typed, commented, corrected); `ModRegistry` `native_showcase:spells` holds two spells and is found by id. 2 game tests |
| Client | Key binding `K` (displays action bar), HUD layer |
| Game Tests | 9 (`ShowcaseGameTests`) |

```powershell
.\gradlew.bat :plexus-bootstrap:nativeApiGameTests      # 9 game tests (headless)
.\gradlew.bat :plexus-bootstrap:clientWorldReloadTest   # Client: key binding, HUD, network round-trip (opens a window)
.\gradlew.bat :plexus-bootstrap:runClient               # Play directly
```
