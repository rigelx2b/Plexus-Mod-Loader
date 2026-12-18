package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.compat.bridge.ForeignMixinRetarget;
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
 * of its own, and the food part, {@code getVehicleMaxHearts} included, is {@code extractFoodLevel}.
 *
 * <p>{@code GuiRenderer}'s picture-in-picture renderers (Physics Mod's {@code MixinGuiRenderer} and
 * supermartijn642corelib's {@code GuiRendererMixin}), from {@code javap} on the same two games (ADR-0051 97):
 * MinecraftForge's has the field {@code Map pictureInPictureRenderers} and its constructor takes the renderers as {@code
 * List<PictureInPictureRenderer<?>>}; NeoForge's has {@code pictureInPictureRendererPools} instead and its constructor
 * takes {@code List<PictureInPictureRendererRegistration<?>>}, which it hands to {@code
 * PictureInPictureRendererPool.createPools}. Both mixins read the field; Physics Mod's also adds two renderers to the
 * argument. The adapter {@code PictureInPictureAdapter} ({@code plexus-forge-on-neoforge-v26_2}) answers both.
 *
 * <p>{@code RecipeManager.prepare} (supermartijn642corelib's {@code RecipeManagerMixin}, an {@code @Inject} after {@code
 * scanDirectory} that reads the recipes it put in the map), from {@code javap} on the same two games (ADR-0051 98):
 * MinecraftForge's calls {@code SimpleJsonResourceReloadListener.scanDirectory(ResourceManager, FileToIdConverter,
 * DynamicOps, Codec, Map)}; NeoForge's calls {@code scanDirectoryWithModifier} with the same arguments and a {@code
 * Consumer} of the read JSON. Like {@code scanDirectory}, it reads each file, parses it with the codec and puts it in the
 * map, and it calls the consumer between reading and parsing. Both return {@code void}.
 *
 * <p>{@code ModelManager.discoverModelDependencies} (supermartijn642corelib's {@code ModelManagerMixin}, an {@code
 * @Inject} before {@code ModelDiscovery.missingModel()} with the method's arguments and a {@code @Local ModelDiscovery}),
 * from {@code javap} on the same two games (ADR-0051 99): MinecraftForge's three-argument form holds the body.
 * NeoForge's keeps that form, which only calls a new one with {@code StandaloneModelLoader$LoadedModels} as a fourth
 * argument (null), and that form holds the body; {@code ModelManager}'s own callers call the four-argument form.
 *
 * <p>Forge's {@code GameData.postRegisterEvents()} (supermartijn642corelib's {@code GameDataMixin}, a {@code
 * @ModifyVariable} that keeps the registry event Forge stores in a local, and an {@code @Inject} after Forge applies its
 * object holders), from {@code javap} on MinecraftForge {@code 26.2-65.1.9} (ADR-0051 106): that method never runs next
 * to NeoForge, and its class makes Forge's registries when it loads. The mixin moves whole ({@code STAND_IN}) to the
 * adapter {@code ForgeGameData} ({@code plexus-forge-on-neoforge-v26_2}), which Forge on NeoForge calls once per registry
 * after every Forge mod got the registry's event.
 */
final class ForgeOnNeoForgeMixinRetargets {

    private static final String CONTAINER_SCREEN = "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen";
    private static final String SOUND_ENGINE = "net/minecraft/client/sounds/SoundEngine";
    private static final String GUI_RENDERER = "net/minecraft/client/gui/render/GuiRenderer";
    private static final String PICTURE_IN_PICTURE =
            "Ldev/plexusmodloader/compat/forge/adapter/PictureInPictureAdapter;";

    private static final String PLAYER = "Lnet/minecraft/world/entity/player/Player;";
    private static final String DROP_RESOURCES =
            "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;"
                    + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;";

    private static final String JSON_LISTENER = "net/minecraft/server/packs/resources/SimpleJsonResourceReloadListener";
    private static final String SCAN_ARGUMENTS =
            "Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/resources/FileToIdConverter;"
                    + "Lcom/mojang/serialization/DynamicOps;Lcom/mojang/serialization/Codec;Ljava/util/Map;";

    private static final String DISCOVER = "discoverModelDependencies(Ljava/util/Map;"
            + "Lnet/minecraft/client/resources/model/BlockStateModelLoader$LoadedModels;"
            + "Lnet/minecraft/client/resources/model/ClientItemInfoLoader$LoadedClientInfos;";
    private static final String RESOLVED = "Lnet/minecraft/client/resources/model/ModelManager$ResolvedModels;";

    /** Forge's {@code GameData}, whose {@code postRegisterEvents()} never runs next to NeoForge (ADR-0051 106). */
    static final String FORGE_GAME_DATA = "net/minecraftforge/registries/GameData";

    /** The adapter that stands in for it, in its own package ({@link #STAND_IN_PACKAGE}). */
    static final String STAND_IN_GAME_DATA = "dev/plexusmodloader/compat/forge/adapter/standin/ForgeGameData";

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
                        "net/minecraft/world/level/block/Block",
                        "dropResources",
                        DROP_RESOURCES + "Z)V",
                        DROP_RESOURCES + ")V",
                        ForeignMixinRetarget.Kind.DROPPED_FLAG),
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
                        PICTURE_IN_PICTURE + "renderers(Ljava/lang/Object;)Ljava/util/Map;",
                        ForeignMixinRetarget.Kind.MISSING_FIELD),
                new ForeignMixinRetarget(
                        GUI_RENDERER,
                        "<init>",
                        "Lnet/neoforged/neoforge/client/gui/PictureInPictureRendererPool;createPools(Ljava/util/List;)"
                                + "Ljava/util/Map;",
                        PICTURE_IN_PICTURE + "withRenderers(Ljava/util/List;Ljava/util/List;)Ljava/util/List;",
                        ForeignMixinRetarget.Kind.CONVERTED_LIST),
                new ForeignMixinRetarget(
                        "net/minecraft/world/item/crafting/RecipeManager",
                        "prepare",
                        "L" + JSON_LISTENER + ";scanDirectory(" + SCAN_ARGUMENTS + ")V",
                        "L" + JSON_LISTENER + ";scanDirectoryWithModifier(" + SCAN_ARGUMENTS
                                + "Ljava/util/function/Consumer;)V",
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
                        FORGE_GAME_DATA,
                        "postRegisterEvents",
                        "Lnet/minecraftforge/registries/ObjectHolderRegistry;applyObjectHolders("
                                + "Lnet/minecraft/resources/Identifier;)V",
                        "L" + STAND_IN_GAME_DATA
                                + ";objectHoldersApplied(Lnet/minecraftforge/registries/RegisterEvent;)V",
                        ForeignMixinRetarget.Kind.STAND_IN));
    }
}
