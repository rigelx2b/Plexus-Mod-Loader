# ADR-0051: Forge on NeoForge: NeoForge hosts Forge mods

- Status: Accepted (2026-11-14, extended up to 3.0.0), experimental
- Related: [ADR-0021](0021-forge-on-polyloader.md), [ADR-0025](0025-foreign-mods-in-host-mod-list.md), [ADR-0026](0026-neoforge-on-poly-mod-loader.md) (this record changes its point 34), [ADR-0043](0043-neoforge-fml4-on-modlauncher.md)

## Context

MinecraftForge and NeoForge both patch the same game classes, so only one of them can host a game. Before this record, a game with mods of both loaders ran on Forge, and the NeoForge mods were left out with `PLEXUS-COMPAT-221` (ADR-0026 point 34).

A measurement on Minecraft 26.3 compared Forge's jars and 41 Forge mods with NeoForge's patched game. Forge's base libraries (`eventbus`, `forgespi`, `fmlcore`, `fmlloader`, `javafmllanguage` and others) linked completely. In Forge's universal jar 1047 of 1119 classes linked. The other 72 use members that only Forge's patches add to game classes. So most of Forge's own code can run on NeoForge's game, and what is missing is the part that connects it: events, registration, networking, and the patched members.

## Decision

When Forge mods and NeoForge mods are in the same game on Minecraft 26.1 to 26.3, NeoForge hosts the game and Plexus Mod Loader runs the Forge mods in it. Forge's own classes are kept, not reimplemented. Where Forge's code expects Forge's patched game, a bridge answers from NeoForge.

### Stages

Code comments name the stage a part belongs to.

| Stage | Meaning |
|---|---|
| F-N1 | NeoForge hosts the game when mods of both loaders are present. |
| F-N2 | Forge mods that pass the checks are handed to NeoForge's FML and constructed with Forge's own mod container. |
| F-N3 | Forge's lifecycle and game events are posted from NeoForge's. |
| F-N4 | Forge mods register content with registry keys, through NeoForge's `RegisterEvent`. |
| F-N5 | Overrides of Forge's extension methods in Forge mods work on NeoForge, or the mod is left out. |
| F-N6 | `@Mod.EventBusSubscriber`, configs, networking and client features. |
| F-N8 | A set of real Forge mods is checked and run. |
| F-N9 | The measure for that set: every mod that runs on MinecraftForge itself counts. |

### How it works

1. **Choosing the host.** `-Dplexus.forgeOnNeoForge` decides. Without it, NeoForge hosts on the versions in `ForgeOnNeoForgeScope.VERIFIED_MINECRAFT` (26.1, 26.1.1, 26.1.2, 26.2, 26.3). With `off`, and on older versions, MinecraftForge hosts and the NeoForge mods are left out with `PLEXUS-COMPAT-221`. `-Dplexus.forge=always` always chooses MinecraftForge. If NeoForge cannot host, for example because its files cannot be prepared, MinecraftForge hosts and one log line says so. A pack with mods of only one of the two loaders runs on that loader as before.
2. **Checks before launch.** `ForgeOnNeoForgeScope` reads every class of a Forge mod's jar and collects the Forge classes and members it names. The link check (`ForgeOnNeoForgeLinks`), the Mixin check (`ForgeOnNeoForgeMixins`) and the access transformer check (`ForgeOnNeoForgeAccessTransformers`) then compare the mod with NeoForge's patched game. A mod that needs something unsupported is left out with `PLEXUS-COMPAT-229` and the reason. The rest of the pack starts.
3. **Loading.** The host passes the accepted jars to NeoForge's FML, with `META-INF/mods.toml` translated to what FML reads (`ForgeModsToml`). Forge's `FMLModContainer` constructs each mod.
4. **Events.** `ForgeEventPairs` lists pairs of a NeoForge event and a Forge event, with the getters that fill Forge's constructor. `ForgeEventPairCheck` checks the pairs against the running releases before launch. Events that need more than getters have Java adapters in the `plexus-forge-on-neoforge-v<id>` modules.
5. **Changed names and members.** Some Forge classes are renamed to NeoForge's as a Forge mod's class loads. Calls of members that only Forge's patches add are rewritten to NeoForge's member of the same effect. The game's classes are not changed for this.
6. **Mixins.** NeoForge's patches move code that Forge mods inject into. `ForeignMixinRetargets` holds rules that move an injection to the matching place. Each rule applies only when the patched class has the expected shape.

MinecraftForge and FML are licensed under LGPL 2.1. Forge's jars are downloaded, checked with SHA-1 and loaded from disk. A few of their classes are patched in memory while they load. The loader's own code has no class under `net.minecraftforge.*`; a few test stand-ins do.

## Consequences

- Forge and NeoForge mods can be played together on Minecraft 26.1 to 26.3.
- An unsupported mod is named before the game starts, so it does not fail later or run with listeners that are never called.
- Each pinned Forge and NeoForge release has to be compared again when a pin moves, because the event pairs, adapters and Mixin rules depend on the shape of both games.
- Forge registry names of worlds that come from MinecraftForge are recorded separately (decisions 87 and 144 to 154), because NeoForge does not keep them in `level.dat`. If they cannot be read or kept, the world does not load (`PLEXUS-COMPAT-321`).

## Limits

- Only Minecraft 26.1 to 26.3 is covered.
- Not every Forge mod runs. Mods that hook into MinecraftForge's own startup are left out (decision 70).
- When Fabric or Quilt mods share NeoForge's Mixin, a Forge mod with Mixin configurations is left out (`ForgeOnNeoForgeScope.SHARED_MIXIN`).
- Forge listeners run inside one NeoForge listener. Forge event priorities order Forge listeners among themselves, not against NeoForge listeners.
- Messages between mods (`InterModComms`) reach Forge mods only.
- `ViewportEvent$ComputeCameraAngles` comes at an earlier point than on Forge (M3).
- Items, fluids and energy: a NeoForge transaction reaches one slot of a Forge block (decision 172). Two blocks that share one store, such as two ports of a multiblock, cannot be told apart from two stores, so contents can still be lost or doubled there. The log has a warning.

## Numbered decisions

The code refers to these numbers. A class named here is in this repository unless the line says it is Forge's or NeoForge's. Numbers that are missing were steps the code does not refer to.

| No. | Decision |
|---|---|
| 19 | Forge mods' configs run on Forge's own config tracker (`ConfigTracker`, `ModConfig`, `ForgeConfigSpec`). They are not translated to NeoForge's config system. |
| 22 | Forge networking runs over NeoForge's payloads, so Forge channels work while NeoForge owns the connection. |
| 23 | Data-only Forge mods (`lowcodefml`) are loaded by NeoForge's FML with its default language loader. `ForgeModsToml.translate` drops `modLoader` and `loaderVersion` for them. |
| 24 | Forge's `ModList.getMods()` answers with the handed-over Forge mods. `ForgeModInfosPatch` redirects one field read in Forge's `fmlcore`; if that read is not found exactly once, all Forge mods are left out. |
| 25 | A Forge game event whose constructor differs between releases is passed on with the shape of the running release. `ItemTooltipEvent` is the first; the table is `ForgeEventPairs.RELEASE_EVENTS`. |
| 26 | A Forge mod's `@ModifyConstant` is checked against NeoForge's patched game: each target method must load the constant, and the handler must take its type. |
| 27 | `-Dplexus.forgeOnNeoForge.diagnose=all` runs every check on every Forge mod and logs one line per jar. It is off by default. |
| 28 | A Forge mod whose `mods.toml` says `clientSideOnly = true` is left out on a dedicated server, as Forge does. |
| 29 | Forge's screen and input events are passed on in a client game. |
| 30 | A Forge mod may nest plain libraries with Forge's jar-in-jar. `ForgeOnNeoForgeJarInJar` leaves the mod out if the metadata is not in Forge's format or a nested jar is missing or not usable. |
| 31 | Forge's `ScreenEvent` mouse button `Post` events are passed on, and the result is written back to NeoForge's event. |
| 32 | Forge's event network channels and `isRemotePresent` are supported. |
| 33 | On a server, a Forge client event class that a mod names does not keep the mod out. |
| 34 | On Minecraft 26.1 and 26.1.1, pack metadata that NeoForge cannot parse falls back to default metadata with a warning, when Forge mods run (`NeoForgePackMetadataFallback`). |
| 35 | Classes in a Forge mod's jar that are in packages of the host's own loader jars are treated as copies of the host's classes and hidden (`HostClassCopies`). Forge's `ConfigTracker` is allowed with `fileMap` and `unloadConfigs` only. |
| 36 | `@Inject` handlers that capture locals are checked against NeoForge's patched method. |
| 37 | Forge's own `RuntimeDistCleaner` runs on Forge mods' classes, before Mixin, so `@OnlyIn` works as on Forge (`ForgeDistCleaning`). |
| 38 | The host builds Forge's own records of the Forge mods' files (`ModFile`, `ModFileInfo`, scan data), so Forge's `ModList` and `LoadingModList` answer (`ForgeModFiles`). |
| 39 | On a server, naming Forge's `IClientItemExtensions` does not keep a mod out. |
| 40 | An access transformer line that no game of these Forge releases could match, such as a member with an SRG name, is not checked. |
| 41 | Forge's `ForgeVersion` and `MCPVersion` may be used, except `ForgeVersion.getStatus` and `getTarget`. |
| 42 | On a server, naming Forge's GUI layer classes or client command classes does not keep a mod out. |
| 43 | Forge's permission API is answered by NeoForge's: each Forge permission node gets a NeoForge node of the same name and type (`ForgePermissions`). |
| 44 | Service files in a Forge mod jar whose every named class is missing are hidden from FML, which would otherwise stop the game (`ForgeServiceFiles`). |
| 45 | Forge's dist cleaner is applied only to the classes Forge's own `handlesClass` selects. |
| 46 | A jar with Forge metadata next to Fabric or Quilt metadata, and no NeoForge metadata, is offered to Forge on NeoForge first. |
| 47 | A mixin into a class of the game's libraries is checked against that class, like a mixin into a game class. |
| 48 | The exception of decision 40 for client-only classes applies on a dedicated server only. |
| 49 | Forge's client command registration and client reload listener events are passed on in a client game. |
| 50 | `ForgePatchMembers` lists members that Forge's patches add to the game and NeoForge's member of the same effect. Calls are rewritten in the Forge mods; the game's classes are not changed. |
| 51 | A well-formed access transformer line that names something the game does not have is skipped and logged. |
| 52 | Forge's GUI overlay layers and name tag event work on a client. `ForgeGuiLayerTree` reads the layer tree from the running Forge release. |
| 53 | `ForgeOnNeoForgeConstruction` follows the code that a Forge mod's constructor runs, to find mods that cannot be constructed at the usual time. |
| 54 | The mods found by decision 53, and the Forge mods that require them, are constructed later instead of being left out (`GameHost.constructForgeModsLate`). |
| 55 | `ItemTooltipEvent` has a third shape that takes the tooltip display from the item stack. |
| 56 | `@Local` parameters of `@Inject` handlers and `@ModifyVariable` are checked the way Mixin finds the local variable. |
| 57 | Forge's new registry events are passed on. `ForgeDataPackRegistryPatch` passes `dataPackRegistry` registrations to NeoForge. |
| 58 | Forge's `ItemTossEvent` is passed on. |
| 59 | MixinExtras' `@WrapOperation` and `@ModifyExpressionValue` with a single `@At` are checked against NeoForge's patched game. |
| 60 | A Forge mod nested in another Forge mod's jar is extracted and run as a mod of its own (`ForgeOnNeoForgeNestedMods`). |
| 61 | Event pairs can write values and Forge results back to NeoForge's event (`writeBacks`). |
| 62 | Forge's `TagsUpdatedEvent` is passed on. |
| 63 | Layer definitions registered through Forge's `ForgeHooksClient` reach the game through a hook in the game layer (`plexus:forge_layer_definition_register`). |
| 64 | A Forge mod may define and fire its own events: naming the event bus's internal event type no longer leaves it out. The rest of the bus's internal package still does. |
| 65 | Forge's screen opening and screen init events are passed on from NeoForge's. A `null` screen left by Forge's listeners cancels the opening. |
| 66 | Forge's tooltip gathering, tooltip component factories and client item extensions work through NeoForge's. |
| 67 | A Forge mod's injection right after a call that NeoForge moved into a helper is pointed at the helper's call (`ForeignMixinRetarget`). |
| 68 | A Mixin configuration with a plugin is not checked before launch, because the plugin decides at launch what applies. A warning names it. |
| 69 | `META-INF/coremods.json` does not leave a mod out. MinecraftForge 26.x ignores the file too. |
| 70 | Mods that hook into how MinecraftForge itself starts (`IModLocator`, `IDependencyLocator` and similar) stay left out, and the message says why. |
| 71 | Forge payload channels and the remaining `PacketDistributor` targets are supported. |
| 72 | Forge's fluid types and sound actions are renamed to NeoForge's as a Forge mod's class loads (`ForgeFluidTypes`). |
| 73 | When the patched method calls one helper that now holds its body, the injection moves to the helper (`ForeignMixinRetarget.Kind.MOVED_BODY`). |
| 74 | Container screen drawing, crafting and chat events are passed on. Changed chat messages are written back. |
| 75 | Forge's launch paths and its `minecraft` and `forge` mod files are set before Mixin starts, because mixins may read them early. |
| 76 | `AbstractContainerScreen.getGuiLeft()`, `getGuiTop()`, `getXSize()` and `getYSize()` are answered by NeoForge's getters. |
| 77 | Texture atlas, model bake and boss bar events are passed on, and `RegisterEvent.getForgeRegistry()` returns the matching `ForgeRegistries` view. |
| 78 | Forge's key modifier and key conflict classes are renamed to NeoForge's (`ForgeClassRenames`), and model calls with a `ModelData` argument drop it. |
| 79 | Forge on NeoForge is on by default on Minecraft 26.1 to 26.3. On 1.20.1 to 1.21.11 the default stays Forge. Before, it was off unless `-Dplexus.forgeOnNeoForge=on` was set. |
| 80 | 23 entity, player, block, chunk and held item events are passed on from getters alone (`ForgeEventPairs.WORLD_AND_ENTITY`). |
| 81 | Events that need type conversion, or that NeoForge does not have, are written as Java adapters compiled against the patched game (`plexus-forge-on-neoforge-v<id>`). |
| 82 | Two more ways a patch can move an injection are followed: `DROPPED_FLAG`, where Forge's method takes one more trailing `boolean` than NeoForge's, and `SAME_VALUE`, where NeoForge gets the same value from another call. |
| 83 | Messages between Forge mods work: `InterModEnqueueEvent` and `InterModProcessEvent` are posted at NeoForge's stages. They do not reach NeoForge mods. |
| 84 | Forge's capabilities on entities work. The state is an unregistered NeoForge attachment that NeoForge does not save, copy or sync (`EntityCapabilitiesAdapter`). |
| 85 | When Forge's build of MixinExtras is the only jar a mod nests, NeoForge's copy serves it. If NeoForge's copy is older, the mod is left out. |
| 86 | The Mixin check reads `owner.name(arguments)return` targets and more forms of `@ModifyVariable`. |
| 87 | Forge's client registration events are passed on, and `MissingMappingsEvent` reads the registry names MinecraftForge saved in `level.dat`. |
| 88 | Reads of Forge's empty, water and lava fluid types and of client fluid extensions are answered by NeoForge's. Forge's `ForgeMod` never initializes. |
| 89 | Forge's `KeyMapping` constructors with a sort order drop that argument, and `LiquidBlock.getFluid()` is answered by an adapter. |
| 90 | A NeoForge config that a Forge mod registers through Forge Config API Port is registered with NeoForge. |
| 91 | Interfaces that a mod's mixins add to game classes count in the link check, and three more MixinExtras injectors are checked. |
| 92 | The Mixin check follows Mixin's own `require` and `required`: something that Mixin would only skip does not leave a mod out. |
| 93 | Access transformer descriptors written with dots are read as if written with slashes, as both loaders do. |
| 94 | An `@Invoker("<init>")` is checked as a constructor call, whatever the invoker's name. |
| 95 | A mixin that injects into one of Forge's own methods that never run under NeoForge (`FORGE_METHODS_NOT_RUN`) leaves the mod out, because Mixin would report no error and the feature would be missing. Decision 106 makes one such mixin work. |
| 96 | A static `@ModifyVariable` handler of an instance method is accepted, as Mixin accepts it. |
| 97 | Forge's picture-in-picture renderers run on NeoForge's renderer pools (`PictureInPictureAdapter`). |
| 98 | An injection at a call that NeoForge makes with more arguments moves to that call. |
| 99 | An injection into a method whose body NeoForge moved into a form with more arguments moves to that form. |
| 100 | Forge's data generation types may be named. They are used only in a data run, which does not happen here. |
| 101 | Four small uses are supported, among them `FMLJavaModLoadingContext.get()`. |
| 102 | Forge's creative tab contents event is posted from NeoForge's. |
| 103 | Forge's resource conditions run as NeoForge conditions. |
| 104 | Forge's `IItemHandler` may be used as Forge's own class, because NeoForge has no such interface. |
| 105 | Forge's `IContainerFactory` works as NeoForge's. The two differ in the buffer type. |
| 106 | A mixin into Forge's `GameData.postRegisterEvents()` moves to a stand-in that the host runs, because loading `GameData` would build Forge's registries. |
| 110 | More MixinExtras forms are checked, such as `@Local` with a mutable reference, and Forge's data run loader may be named. |
| 111 | Forge's model data classes are renamed to NeoForge's, which have the same public members. |
| 112 | Forge's block model methods that take `ModelData` work on NeoForge. |
| 113 | `BlockState.getAppearance` with Forge's `BlockAndTintGetter` parameter is answered by NeoForge's method, which takes a wider type. |
| 114 | A mixin of `ModelBlockRenderer.tesselateBlock`, which has one more argument on Forge (`ModelData`), works on NeoForge's shorter form. |
| 115 | A mixin before a call that NeoForge swapped for another call moves to the new call. |
| 116 | A mixin of a lambda that has one more argument in NeoForge moves to that lambda. |
| 117 | A model `loader` value that a Forge mod reads in the game's own model deserializer is registered as a NeoForge loader (`CuboidModelLoadersAdapter`). The values are listed one by one. |
| 118 | An `@Accessor` of a field that NeoForge has under another name names NeoForge's field (`RENAMED_FIELD`). |
| 119 | A MixinExtras `@Local` is reported only when it finds its local at none of the injector's points. |
| 121 | Forge's `IdMappingEvent` is posted after NeoForge bakes a registry. |
| 130 | A mixin that captures a local variable which is an argument in NeoForge's method is adapted (`LOCAL_TO_ARGUMENT`). |
| 131 | `@ModifyVariable` at `STORE` is checked the way Mixin finds store points. |
| 132 | A plain method name in a Mixin selector picks only the first method of that name, as Mixin does. |
| 133 | A mixin of a Forge library method that Forge's game calls from one place moves to the matching call on NeoForge (`CALL_SITE`). |
| 134 | Forge's `EffectiveSide.get()` asks the host for the side, because NeoForge's server thread is not in Forge's thread group (`ForgeEffectiveSidePatch`). |
| 135 | A Forge mod's class that implements `BlockStateModel` directly is adapted too. This closes gaps left by decision 112. |
| 136 | An `@Inject` at `HEAD` of a method whose body NeoForge moved into a longer form moves to that form. |
| 137 | On a client, work that Forge mods queue at load complete runs on the render thread. |
| 138 | `ChunkAccess.getWorldForge()` is in the table of decision 50, and the table also applies to calls inside Forge's universal jar. |
| 139 | On NeoForge 26.1, Forge's container screen foreground event comes from NeoForge's own container event. |
| 140 | A mixin of Forge's `ForgeRegistry.add` moves to a stand-in class that is in Forge's registry fields. |
| 141 | Method references to a member in the table of decision 50 are rewritten, as calls are. |
| 142 | A mixin of a `CALL_SITE` target that no rule moved leaves the mod out, even in a configuration with a plugin. |
| 143 | If the host cannot read Mixin's state to see that a moved mixin applied, the launch stops. |
| 144 | The registry names a MinecraftForge world holds in `level.dat` are saved before the world loads. If the save fails, loading stops. |
| 145 | The first Forge names are written to a separate file, so that they survive a failed migration and a restart. |
| 146 | A pending registry migration is bound to its world by the world seed. |
| 147 | If the first attempt to save the names fails, the game stops and tells the player how to back up the world. |
| 151 | Forge names that are missing from an existing record are saved too. This amends decisions 144 and 145. |
| 153 | Names of registered vanilla entries do not count as missing, so they do not force a save on every start. |
| 154 | If a registry lookup fails, all names not yet recorded are saved before loading stops. |
| 155 | The getters of decision 76 also work when called through `InventoryScreen` and `CreativeModeInventoryScreen`. |
| 156 | Fluid overlays have their own adapter for Minecraft 26.3, where both loaders changed the method. |
| 157 | Forge's `GatherComponentsEvent.Item` is posted when the game builds default components. Forge keeps the first answer; here the listener is asked each time. |
| 158 | Forge's `IForgeItem` becomes NeoForge's `IItemExtension`. An override that Forge itself never calls does not leave a mod out. |
| 159 | Forge's config types `COMMON` and `SERVER` map to `LOCAL` and `SYNCED` on FML 12 (`NeoForgeConfigAdapter`). |
| 160 | Adapters for Minecraft 26.1 to 26.1.2 are in their own module, `plexus-forge-on-neoforge-v26_1`. |
| 161 | A static handler in a `CALL_SITE` mixin is supported. |
| 162 | Captured locals at a `JUMP` point are checked. |
| 163 | On 26.1 and 26.1.1, `TagsUpdatedEvent` is passed on by its cause (`OnlyWhen`), because NeoForge has one event for both causes there. |
| 164 | Tags that a Forge condition reads through its context are answered from NeoForge's context. |
| 165 | Reload listeners registered after startup work on 26.1 and 26.1.1, where NeoForge leaves a list that cannot be changed. |
| 166 | The renderer list rule of decision 97 accepts `argsOnly` on the `@ModifyVariable` handler. |
| 167 | The host's class processors run before FML 12's Mixin reads classes, so the renames of decision 72 are in place when Mixin merges methods. |
| 169 | Forge's biome and loot modifiers run as NeoForge's, except biome modifier files of Forge's own types, which the log names. More entity and screen events are passed on. |
| 170 | Forge's capabilities on block entities work, and item, fluid and energy handlers are joined between the two loaders (`BlockEntityCapabilitiesAdapter`). |
| 171 | A `@ModifyArg` on a call that NeoForge makes with more arguments moves to that call. |
| 172 | In a NeoForge transaction, one block entity's Forge handlers agree to one call: one slot, one resource, one direction. Other calls move 0 until the next transaction. This changes decision 170, which could lose or duplicate contents. |
| 173 | When another mod gets in between the agreed calls, a difference is balanced within the same transaction. A handler that throws counts as having moved nothing. |

Five decisions have names instead of numbers.

| Name | Decision |
|---|---|
| M1 | A condition that a Forge mod puts on a vanilla GUI layer wraps NeoForge's layer of that part. If NeoForge has no such layer, the log names it and the condition does not apply. |
| M2 | Warnings that Forge mods add with `ModLoader.addWarning` are shown with NeoForge's loading issues, and `IModInfo.getModProperties` may be used. |
| M3 | Forge's movement input and camera angle events are passed on. NeoForge posts the camera event earlier, so the angles do not include the half turn of the front view. The roll changes its sign. |
| M4 | `@At("TAIL")` and `@At("RETURN")` with `shift = BY` are checked when only instructions lie between the return and the point. Any other move leaves the mod out. |
| M5 | Config events of a NeoForge config that a Forge mod registered (decision 90) are passed to Forge mods as Forge events. Loading events wait until just before common setup. |
