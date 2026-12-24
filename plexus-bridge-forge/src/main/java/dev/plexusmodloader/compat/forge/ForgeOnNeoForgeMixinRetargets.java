package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.compat.bridge.ForeignMixinRetarget;
import dev.plexusmodloader.compat.bridge.ForgeClassRenames;
import java.util.List;

/**
 * Forge on NeoForge (ADR-0051 67): calls NeoForge's patch moved that MinecraftForge mods' mixins inject right after
 * ({@link ForeignMixinRetarget}). Kept apart from {@link NeoForgeInjectionPoints}, which the Fabric bridge reads too:
 * these rules rewrite Forge mods' mixin classes for NeoForge's own Mixin.
 *
 * <p>{@code AbstractContainerScreen.extractSlot} (Highlighter's {@code AbstractContainerScreenMixin}, an {@code @Inject}
 * after {@code itemDecorations} with {@code shift = AFTER}), from {@code javap} on NeoForge {@code 26.2.0.93} and
 * {@code 26.3.0.98}: the patched {@code extractSlot(GuiGraphicsExtractor, Slot, int, int)V} no longer calls {@code
 * GuiGraphicsExtractor.itemDecorations}; its last instruction before {@code return} is {@code invokevirtual
 * AbstractContainerScreen.renderSlotContents(GuiGraphicsExtractor, ItemStack, Slot, String)V}, and {@code
 * renderSlotContents} ends with {@code invokevirtual GuiGraphicsExtractor.itemDecorations(...)V} and then {@code
 * return}. Right after {@code renderSlotContents} in {@code extractSlot} is the point right after {@code itemDecorations}
 * in MinecraftForge's {@code extractSlot}. {@link dev.plexusmodloader.compat.bridge.ForeignMixinRetargets} checks that
 * shape in the patched class before it moves an injection.
 *
 * <p>{@code SoundEngine.play} (Sound Physics Remastered's {@code SoundSystemMixin}, a {@code @ModifyArg} at {@code
 * Multimap.put}), from {@code javap} on NeoForge {@code 26.3.0.98} and {@code 26.3.0.119} (ADR-0051 73): on 26.3.0.98
 * {@code play(SoundInstance)} holds the vanilla body with its {@code Multimap.put}; on 26.3.0.119 it posts NeoForge's
 * sound event ({@code ClientHooks.playSound}), returns {@code NOT_STARTED} when that gives null, and otherwise returns
 * {@code playWithoutEvent(SoundInstance)}, a new private method with the same descriptor that holds the vanilla body,
 * {@code Multimap.put} included (its lambdas are renamed {@code lambda$playWithoutEvent$N}). The rule moves such an
 * injection into {@code playWithoutEvent} only where {@code play} has that shape, so it changes nothing on 26.2 and
 * 26.3.0.98.
 *
 * <p>{@code Block.dropResources} and {@code ExperienceOrb.followNearbyPlayer} (Open Parties and Claims' {@code
 * MixinForgeBlock} and {@code MixinOptionalExperienceOrb}), from {@code javap} on MinecraftForge {@code 26.2-65.1.9} and
 * NeoForge {@code 26.2.0.95} (ADR-0051 82): MinecraftForge's six-argument {@code dropResources} only calls a form with a
 * "drop experience" {@code boolean} that holds the body; NeoForge has only the six-argument form, whose {@code
 * CommonHooks.handleBlockDrops} drops the experience too. NeoForge's {@code followNearbyPlayer} posts {@code
 * XpOrbTargetingEvent} and takes the player from its {@code getFollowingPlayer}, where MinecraftForge's calls {@code
 * Level.getNearestPlayer}.
 *
 * <p>{@code Hud.extractPlayerHealth} (GlitchCore's {@code MixinHud}), from {@code javap} on the same two games
 * (ADR-0051 86): vanilla's and MinecraftForge's body draws hearts, armor, food and air; NeoForge made each a HUD layer
 * of its own, and the food part, {@code getVehicleMaxHearts} included, is {@code extractFoodLevel}. On 26.1 to 26.1.2 (GlitchCore's {@code MixinGui}) the same methods are in
 * {@code Gui} ({@code javap}, NeoForge {@code 26.1.0.19-beta}, ADR-0051 160).
 *
 * <p>{@code GuiRenderer}'s picture-in-picture renderers (Physics Mod's {@code MixinGuiRenderer} and
 * supermartijn642corelib's {@code GuiRendererMixin}), from {@code javap} on the same two games (ADR-0051 97):
 * MinecraftForge's has the field {@code Map pictureInPictureRenderers} and its constructor takes the renderers as {@code
 * List<PictureInPictureRenderer<?>>}; NeoForge's has {@code pictureInPictureRendererPools} instead and its constructor
 * takes {@code List<PictureInPictureRendererRegistration<?>>}, which it hands to {@code
 * PictureInPictureRendererPool.createPools}. Both mixins read the field; Physics Mod's also adds two renderers to the
 * argument. The adapter {@code PictureInPictureAdapter} ({@code plexus-forge-on-neoforge-v26_2}) answers both, with {@code
 * PictureInPictureRenderers} for the field; on 26.1 to 26.1.2, where {@code createPools} also takes the buffer source, it
 * is {@code PictureInPictureBufferAdapter} ({@code plexus-forge-on-neoforge-v26_1}, ADR-0051 160).
 *
 * <p>{@code RecipeManager.prepare} (supermartijn642corelib's {@code RecipeManagerMixin}, an {@code @Inject} after {@code
 * scanDirectory} that reads the recipes it put in the map), from {@code javap} on the same two games (ADR-0051 98):
 * MinecraftForge's calls {@code SimpleJsonResourceReloadListener.scanDirectory(ResourceManager, FileToIdConverter,
 * DynamicOps, Codec, Map)}; NeoForge's calls {@code scanDirectoryWithModifier} with the same arguments and a {@code
 * Consumer} of the read JSON. Like {@code scanDirectory}, it reads each file, parses it with the codec and puts it in the
 * map, and it calls the consumer between reading and parsing. Both return {@code void}.
 *
 * <p>{@code Pack.readPackMetadata} (Fusion's {@code PackMixin}, a {@code @ModifyArg} of the overlay list, argument 3 of the
 * {@code Pack$Metadata} constructor), from {@code javap} on MinecraftForge {@code 26.3-66.1.13} and NeoForge {@code
 * 26.3.0.119} (ADR-0051 171): both games have the constructor of four arguments and the one that also takes {@code
 * isHidden}. MinecraftForge's method calls the shorter one, which calls the longer one with {@code false}; NeoForge's
 * calls the longer one with {@code PackMetadataResources.isHidden()}. The rule leaves that value as NeoForge passes it.
 *
 * <p>{@code ModelManager.discoverModelDependencies} (supermartijn642corelib's {@code ModelManagerMixin}, an {@code
 * @Inject} before {@code ModelDiscovery.missingModel()} with the method's arguments and a {@code @Local ModelDiscovery}),
 * from {@code javap} on the same two games (ADR-0051 99): MinecraftForge's three-argument form holds the body.
 * NeoForge's keeps that form, which only calls a new one with {@code StandaloneModelLoader$LoadedModels} as a fourth
 * argument (null), and that form holds the body; {@code ModelManager}'s own callers call the four-argument form.
 *
 * <p>{@code ModelBlockRenderer.tesselateBlock} (Fusion's {@code ModelBlockRendererMixin}: a {@code @Shadow}, an {@code
 * @Inject} at {@code HEAD} with the method's arguments and a {@code @ModifyExpressionValue} at {@code
 * BlockState.getOffset}), from {@code javap} on the same two games (ADR-0051 114): MinecraftForge's takes the block's
 * {@code ModelData} after the seed; NeoForge 26.2.0.95 has only the nine-argument form, which asks the model for its
 * parts with the level ({@code collectParts} with five arguments) and calls {@code getOffset}. The handler gets the
 * model's data for the block from {@code BlockModelsAdapter.tesselatedModelData}, as the model works it out there.
 *
 * <p>{@code ModelManager}'s block model lambda (Fusion's {@code ModelManagerMixin}, an {@code @Inject} before {@code
 * CuboidModel.fromStream} that captures the model's name), from {@code javap -c -l} on the same two games (ADR-0051
 * 115): both games have {@code lambda$loadBlockModels$2(Map$Entry)Pair} with the same code and local variable table,
 * except that NeoForge's calls {@code UnbakedModelParser.parse(Reader)} where MinecraftForge's calls {@code
 * fromStream(Reader)}. {@code parse} reads the file with {@code CuboidModel.GSON}, whose NeoForge deserializer hands a
 * model without a {@code loader} to {@code CuboidModel$Deserializer}, which Fusion's {@code
 * CuboidModelDeserializerMixin} hooks.
 *
 * <p>{@code SpriteResourceLoader}'s lambda (Fusion's {@code SpriteResourceLoaderMixin}, an interface mixin with an
 * {@code @Inject} before {@code Optional.isPresent} that takes the lambda's arguments and captures four locals), from
 * {@code javap -c -l} on the same two games (ADR-0051 116): MinecraftForge's {@code lambda$create$0} takes {@code (Set,
 * Identifier, Resource)}; NeoForge's has only a form that also takes a {@code SpriteContentsConstructor}. Up to the one
 * {@code isPresent} call both read the same metadata and image into the same locals, one slot later in NeoForge's.
 *
 * <p>{@code ParticleResources.providersByName} (Physics Mod's {@code MixinParticleResourcesAccessor}, an {@code
 * @Accessor}), from {@code javap -c} on the same two games (ADR-0051 118): MinecraftForge's class keeps the providers
 * by numeric id in {@code providers} ({@code Int2ObjectMap}) and by name in {@code providersByName}
 * ({@code Map<Identifier, ParticleProvider>}); NeoForge's has only {@code providers}, a {@code Map<Identifier,
 * ParticleProvider>}. Both games' {@code register(ParticleType, ParticleProvider)} put the provider under {@code
 * BuiltInRegistries.PARTICLE_TYPE.getKey(type)} in that map.
 *
 * <p>{@code ServerPlayerGameMode.removeBlock} (Physics Mod's Fabric API {@code MixinServerPlayerInteractionManager}, an
 * {@code @Inject} before {@code Block.destroy} that captures the block state and the result), from {@code javap -c -l}
 * on the same two games (ADR-0051 130): MinecraftForge's {@code removeBlock(BlockPos pos, boolean canHarvest)} reads
 * {@code state} from the level into local 3, stores {@code onDestroyedByPlayer}'s result in {@code removed} (local 4)
 * and, when true, calls {@code state.getBlock().destroy(level, pos, state)}. NeoForge has only {@code
 * removeBlock(BlockPos pos, BlockState state, boolean canHarvest, ItemStack toolStack)}, which does the same with the
 * state its caller passes and the tool, {@code removed} in local 5. So the map is {@code pos}, {@code canHarvest},
 * {@code state}, {@code removed} to the host's 0, 2, 1 and its first local.
 *
 * <p>{@code ForgeLayerInstance.drawScreen} (JourneyMap's {@code ClientHooksMixin}, an {@code @Inject} at {@code HEAD} of
 * this method of Forge's own library and a {@code @Shadow} of {@code screen()}), from {@code javap -c -l} on
 * MinecraftForge {@code 26.2-65.1.9} and {@code 26.3-66.1.12} and NeoForge {@code 26.2.0.95} and {@code 26.3.0.119}
 * (ADR-0051 133): MinecraftForge's {@code Gui} extends {@code ForgeLayerInstance}, and its {@code
 * extractRenderState(DeltaTracker, boolean, boolean)} is the one caller ({@code drawScreen(graphics, xMouse, yMouse,
 * realtime delta)}). At that place NeoForge's calls {@code ClientHooks.extractScreen(screen, screenLayers, graphics,
 * xMouse, yMouse, game time delta)} once, and its {@code Gui} declares {@code screen()}. The handler does not read the
 * partial tick, the only value that differs. On 26.1 to 26.1.2 JourneyMap's static
 * handler is at {@code HEAD} of {@code ForgeHooksClient.drawScreen(screen, graphics, mouseX, mouseY, partialTick)}
 * instead. NeoForge's {@code GameRenderer.extractGui} calls its own {@code ClientHooks.drawScreen} with the same
 * arguments once ({@code javap}, NeoForge {@code 26.1.0.19-beta}, ADR-0051 161).
 *
 * <p>{@code ModelManager.loadModels} (Fusion's {@code ModelManagerMixin}, an {@code @Inject} at {@code HEAD} of {@code
 * "loadModels"} that takes the method's seven arguments and keeps the block and item atlases for its models), from
 * {@code javap -c} on MinecraftForge {@code 26.2-65.1.9} and {@code 26.3-66.1.12} and NeoForge {@code 26.2.0.95} and
 * {@code 26.3.0.119} (ADR-0051 136): MinecraftForge has only the seven-argument form, which holds the body. NeoForge's
 * seven-argument form only calls a form with {@code AnimationLoader$PendingAnimations} as an eighth argument ({@code
 * PendingAnimations.EMPTY}), which holds the body, and {@code reload} calls the eight-argument form itself. Mixin picks
 * the first {@code loadModels} for a selector without a descriptor, the seven-argument one, so the handler never ran and
 * every model Fusion baked found no atlas (a client window on 26.2, 2026-12-19).
 *
 * <p>Forge's {@code GameData.postRegisterEvents()} (supermartijn642corelib's {@code GameDataMixin}, a {@code
 * @ModifyVariable} that keeps the registry event Forge stores in a local, and an {@code @Inject} after Forge applies its
 * object holders), from {@code javap} on MinecraftForge {@code 26.2-65.1.9} (ADR-0051 106): that method never runs next
 * to NeoForge, and its class makes Forge's registries when it loads. The mixin moves whole ({@code STAND_IN}) to the
 * adapter {@code ForgeGameData} ({@code plexus-forge-on-neoforge-v26_2}), which Forge on NeoForge calls once per registry
 * after every Forge mod got the registry's event.
 *
 * <p>Forge's {@code ForgeRegistry.add(int, Identifier, Object, String)} (Physics Mod's {@code MixinForgeRegistry}, an
 * instance {@code @Inject} at {@code TAIL} that compares {@code this} with Forge's {@code ForgeRegistries.BLOCKS}, {@code
 * PARTICLE_TYPES} and {@code SOUND_EVENTS} and records the added block, particle or sound), from {@code javap} on
 * MinecraftForge {@code 26.2-65.1.9} (ADR-0051 140): the package-private method adds each entry of a Forge registry, the
 * game's own included ({@code NamespacedWrapper.register} calls it), and runs the registry's add callbacks ({@code
 * IForgeRegistry$AddCallback.onAdd}) before its last return. No {@code ForgeRegistry} exists next to NeoForge. The mixin
 * moves whole ({@code STAND_IN}) to the adapter {@code ForgeRegistryStandIn}, which is in each field of {@code
 * ForgeRegistries} and whose {@code add} Forge on NeoForge calls for each entry of the game's registry.
 */
final class ForgeOnNeoForgeMixinRetargets {

    private static final String CONTAINER_SCREEN = "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen";
    private static final String SOUND_ENGINE = "net/minecraft/client/sounds/SoundEngine";
    private static final String GUI_RENDERER = "net/minecraft/client/gui/render/GuiRenderer";
    private static final String PICTURE_IN_PICTURE = "Ldev/plexusmodloader/compat/forge/adapter/PictureInPicture";

    private static final String PLAYER = "Lnet/minecraft/world/entity/player/Player;";
    private static final String DROP_RESOURCES =
            "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;"
                    + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;";

    private static final String TESSELATE_ARGUMENTS = "Lnet/minecraft/client/renderer/block/BlockQuadOutput;FFF"
            + "Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;J";
    private static final String BLOCK_MODELS = "dev/plexusmodloader/compat/forge/adapter/BlockModelsAdapter";

    private static final String JSON_LISTENER = "net/minecraft/server/packs/resources/SimpleJsonResourceReloadListener";
    private static final String SCAN_ARGUMENTS =
            "Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/resources/FileToIdConverter;"
                    + "Lcom/mojang/serialization/DynamicOps;Lcom/mojang/serialization/Codec;Ljava/util/Map;";
    /** The {@code Pack$Metadata} constructor up to the arguments both games pass. */
    private static final String PACK_METADATA = "Lnet/minecraft/server/packs/repository/Pack$Metadata;<init>("
            + "Lnet/minecraft/network/chat/Component;"
            + "Lnet/minecraft/server/packs/repository/PackCompatibility;"
            + "Lnet/minecraft/world/flag/FeatureFlagSet;Ljava/util/List;";

    private static final String DISCOVER = "discoverModelDependencies(Ljava/util/Map;"
            + "Lnet/minecraft/client/resources/model/BlockStateModelLoader$LoadedModels;"
            + "Lnet/minecraft/client/resources/model/ClientItemInfoLoader$LoadedClientInfos;";
    private static final String RESOLVED = "Lnet/minecraft/client/resources/model/ModelManager$ResolvedModels;";
    private static final String SPRITE_LAMBDA = "lambda$create$0(Ljava/util/Set;Lnet/minecraft/resources/Identifier;"
            + "Lnet/minecraft/server/packs/resources/Resource;";
    private static final String SPRITE_CONTENTS = "Lnet/minecraft/client/renderer/texture/SpriteContents;";
    private static final String GRAPHICS = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;";
    private static final String LOAD_MODELS =
            "loadModels(Lnet/minecraft/client/renderer/texture/SpriteLoader$Preparations;"
                    + "Lnet/minecraft/client/renderer/texture/SpriteLoader$Preparations;"
                    + "Lnet/minecraft/client/resources/model/ModelBakery;"
                    + "Lnet/minecraft/client/renderer/block/LoadedBlockModels;"
                    + "Lit/unimi/dsi/fastutil/objects/Object2IntMap;Lnet/minecraft/client/model/geom/EntityModelSet;"
                    + "Ljava/util/concurrent/Executor;";
    private static final String RELOAD_STATE = "Ljava/util/concurrent/CompletableFuture;";

    /** Forge's {@code GameData}, whose {@code postRegisterEvents()} never runs next to NeoForge (ADR-0051 106). */
    static final String FORGE_GAME_DATA = "net/minecraftforge/registries/GameData";

    /** The hook both loaders have on 26.1 to 26.1.2, in {@code ForgeHooksClient} and {@code ClientHooks}. */
    private static final String DRAW_SCREEN = "drawScreen(Lnet/minecraft/client/gui/screens/Screen;"
            + "Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V";

    /** The adapter that stands in for it, in its own package ({@link #STAND_IN_PACKAGE}). */
    static final String STAND_IN_GAME_DATA = "dev/plexusmodloader/compat/forge/adapter/standin/ForgeGameData";

    /** Forge's {@code ForgeRegistry}, whose objects Forge on NeoForge never makes (ADR-0051 140). */
    static final String FORGE_REGISTRY = "net/minecraftforge/registries/ForgeRegistry";

    /** The adapter that stands in for it, an object of which is in each field of Forge's {@code ForgeRegistries}. */
    static final String STAND_IN_REGISTRY = "dev/plexusmodloader/compat/forge/adapter/standin/ForgeRegistryStandIn";

    /**
     * The package of the stand-ins (ADR-0051 106), the only adapter classes that go through the transformers and FML's
     * processors, so that NeoForge's Mixin applies the moved mixins to them.
     */
    static final String STAND_IN_PACKAGE = "dev.plexusmodloader.compat.forge.adapter.standin";

    private ForgeOnNeoForgeMixinRetargets() {}

    static List<ForeignMixinRetarget> all() {
        return List.of(
                new ForeignMixinRetarget(
                        CONTAINER_SCREEN,
                        "extractSlot",
                        "Lnet/minecraft/client/gui/GuiGraphicsExtractor;itemDecorations(Lnet/minecraft/client/gui/Font;"
                                + "Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
                        "L" + CONTAINER_SCREEN + ";renderSlotContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;"
                                + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/inventory/Slot;Ljava/lang/String;)V"),
                new ForeignMixinRetarget(
                        SOUND_ENGINE,
                        "play",
                        "Lcom/google/common/collect/Multimap;put(Ljava/lang/Object;Ljava/lang/Object;)Z",
                        "playWithoutEvent(Lnet/minecraft/client/resources/sounds/SoundInstance;)"
                                + "Lnet/minecraft/client/sounds/SoundEngine$PlayResult;",
                        ForeignMixinRetarget.Kind.MOVED_BODY),
                new ForeignMixinRetarget(
                        "net/minecraft/client/gui/Hud",
                        "extractPlayerHealth",
                        "Lnet/minecraft/client/gui/Hud;getVehicleMaxHearts(Lnet/minecraft/world/entity/LivingEntity;)I",
                        "extractFoodLevel(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
                        ForeignMixinRetarget.Kind.MOVED_BODY),
                new ForeignMixinRetarget(
                        "net/minecraft/client/gui/Gui",
                        "extractPlayerHealth",
                        "Lnet/minecraft/client/gui/Gui;getVehicleMaxHearts(Lnet/minecraft/world/entity/LivingEntity;)I",
                        "extractFoodLevel(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
                        ForeignMixinRetarget.Kind.MOVED_BODY),
                new ForeignMixinRetarget(
                        "net/minecraft/world/level/block/Block",
                        "dropResources",
                        DROP_RESOURCES + "Z)V",
                        DROP_RESOURCES + ")V",
                        ForeignMixinRetarget.Kind.DROPPED_FLAG),
                new ForeignMixinRetarget(
                        "net/minecraft/client/renderer/block/ModelBlockRenderer",
                        "tesselateBlock",
                        "tesselateBlock(" + TESSELATE_ARGUMENTS + "L" + ForgeClassRenames.MODEL_DATA + ";)V",
                        "tesselateBlock(" + TESSELATE_ARGUMENTS + ")V#L" + BLOCK_MODELS + ";tesselatedModelData("
                                + TESSELATE_ARGUMENTS + ")L" + ForgeClassRenames.MODEL_DATA + ";",
                        ForeignMixinRetarget.Kind.DROPPED_ARGUMENT),
                new ForeignMixinRetarget(
                        "net/minecraft/world/entity/ExperienceOrb",
                        "followNearbyPlayer",
                        "Lnet/minecraft/world/level/Level;getNearestPlayer(Lnet/minecraft/world/entity/Entity;D)"
                                + PLAYER,
                        "Lnet/neoforged/neoforge/entity/XpOrbTargetingEvent;getFollowingPlayer()" + PLAYER,
                        ForeignMixinRetarget.Kind.SAME_VALUE),
                new ForeignMixinRetarget(
                        GUI_RENDERER,
                        "pictureInPictureRenderers",
                        "Ljava/util/Map;",
                        PICTURE_IN_PICTURE + "Renderers;renderers(Ljava/lang/Object;)Ljava/util/Map;",
                        ForeignMixinRetarget.Kind.MISSING_FIELD),
                new ForeignMixinRetarget(
                        GUI_RENDERER,
                        "<init>",
                        "Lnet/neoforged/neoforge/client/gui/PictureInPictureRendererPool;createPools(Ljava/util/List;)"
                                + "Ljava/util/Map;",
                        PICTURE_IN_PICTURE + "Adapter;withRenderers(Ljava/util/List;Ljava/util/List;)Ljava/util/List;",
                        ForeignMixinRetarget.Kind.CONVERTED_LIST),
                new ForeignMixinRetarget(
                        GUI_RENDERER,
                        "<init>",
                        "Lnet/neoforged/neoforge/client/gui/PictureInPictureRendererPool;createPools("
                                + "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Ljava/util/List;)"
                                + "Ljava/util/Map;",
                        PICTURE_IN_PICTURE
                                + "BufferAdapter;withRenderers(Ljava/util/List;Ljava/util/List;)Ljava/util/List;",
                        ForeignMixinRetarget.Kind.CONVERTED_LIST),
                new ForeignMixinRetarget(
                        "net/minecraft/world/item/crafting/RecipeManager",
                        "prepare",
                        "L" + JSON_LISTENER + ";scanDirectory(" + SCAN_ARGUMENTS + ")V",
                        "L" + JSON_LISTENER + ";scanDirectoryWithModifier(" + SCAN_ARGUMENTS
                                + "Ljava/util/function/Consumer;)V",
                        ForeignMixinRetarget.Kind.LONGER_CALL),
                new ForeignMixinRetarget(
                        "net/minecraft/server/packs/repository/Pack",
                        "readPackMetadata",
                        PACK_METADATA + ")V",
                        PACK_METADATA + "Z)V",
                        ForeignMixinRetarget.Kind.LONGER_CALL),
                new ForeignMixinRetarget(
                        "net/minecraft/client/resources/model/ModelManager",
                        "discoverModelDependencies",
                        DISCOVER + ")" + RESOLVED,
                        DISCOVER
                                + "Lnet/neoforged/neoforge/client/model/standalone/StandaloneModelLoader$LoadedModels;)"
                                + RESOLVED,
                        ForeignMixinRetarget.Kind.LONGER_BODY),
                new ForeignMixinRetarget(
                        "net/minecraft/client/resources/model/ModelManager",
                        "loadModels",
                        LOAD_MODELS + ")" + RELOAD_STATE,
                        LOAD_MODELS
                                + "Lnet/neoforged/neoforge/client/entity/animation/json/AnimationLoader$PendingAnimations;)"
                                + RELOAD_STATE,
                        ForeignMixinRetarget.Kind.LONGER_BODY),
                new ForeignMixinRetarget(
                        "net/minecraft/client/resources/model/ModelManager",
                        "lambda$loadBlockModels$2",
                        "Lnet/minecraft/client/resources/model/cuboid/CuboidModel;fromStream(Ljava/io/Reader;)"
                                + "Lnet/minecraft/client/resources/model/cuboid/CuboidModel;",
                        "Lnet/neoforged/neoforge/client/model/UnbakedModelParser;parse(Ljava/io/Reader;)"
                                + "Lnet/minecraft/client/resources/model/UnbakedModel;",
                        ForeignMixinRetarget.Kind.SWAPPED_CALL),
                new ForeignMixinRetarget(
                        "net/minecraft/client/renderer/texture/atlas/SpriteResourceLoader",
                        "lambda$create$0",
                        SPRITE_LAMBDA + ")" + SPRITE_CONTENTS,
                        SPRITE_LAMBDA + "Lnet/neoforged/neoforge/client/textures/SpriteContentsConstructor;)"
                                + SPRITE_CONTENTS,
                        ForeignMixinRetarget.Kind.ADDED_ARGUMENT),
                new ForeignMixinRetarget(
                        "net/minecraft/client/particle/ParticleResources",
                        "providersByName",
                        "Ljava/util/Map;",
                        "providers",
                        ForeignMixinRetarget.Kind.RENAMED_FIELD),
                new ForeignMixinRetarget(
                        "net/minecraft/server/level/ServerPlayerGameMode",
                        "removeBlock",
                        "removeBlock(Lnet/minecraft/core/BlockPos;Z)Z",
                        "removeBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z"
                                + "Lnet/minecraft/world/item/ItemStack;)Z#0,2,1,4",
                        ForeignMixinRetarget.Kind.LOCAL_TO_ARGUMENT),
                new ForeignMixinRetarget(
                        "net/minecraftforge/client/gui/overlay/ForgeLayerInstance",
                        "drawScreen",
                        "drawScreen(" + GRAPHICS + "IIF)V",
                        "Lnet/minecraft/client/gui/Gui;extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V"
                                + "#Lnet/neoforged/neoforge/client/ClientHooks;extractScreen("
                                + "Lnet/minecraft/client/gui/screens/Screen;Ljava/util/Stack;" + GRAPHICS + "IIF)V"
                                + "#2,3,4,5",
                        ForeignMixinRetarget.Kind.CALL_SITE),
                new ForeignMixinRetarget(
                        "net/minecraftforge/client/ForgeHooksClient",
                        "drawScreen",
                        DRAW_SCREEN,
                        "Lnet/minecraft/client/renderer/GameRenderer;extractGui(Lnet/minecraft/client/DeltaTracker;ZZ)V"
                                + "#Lnet/neoforged/neoforge/client/ClientHooks;" + DRAW_SCREEN + "#0,1,2,3,4",
                        ForeignMixinRetarget.Kind.CALL_SITE),
                new ForeignMixinRetarget(
                        FORGE_GAME_DATA,
                        "postRegisterEvents",
                        "Lnet/minecraftforge/registries/ObjectHolderRegistry;applyObjectHolders("
                                + "Lnet/minecraft/resources/Identifier;)V",
                        "L" + STAND_IN_GAME_DATA
                                + ";objectHoldersApplied(Lnet/minecraftforge/registries/RegisterEvent;)V",
                        ForeignMixinRetarget.Kind.STAND_IN),
                new ForeignMixinRetarget(
                        FORGE_REGISTRY,
                        "add",
                        "Lnet/minecraftforge/registries/IForgeRegistry$AddCallback;onAdd("
                                + "Lnet/minecraftforge/registries/IForgeRegistryInternal;"
                                + "Lnet/minecraftforge/registries/RegistryManager;I"
                                + "Lnet/minecraft/resources/ResourceKey;Ljava/lang/Object;Ljava/lang/Object;)V",
                        "L" + STAND_IN_REGISTRY + ";added()V",
                        ForeignMixinRetarget.Kind.STAND_IN));
    }
}
