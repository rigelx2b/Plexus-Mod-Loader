package dev.plexusmodloader.runtime.compat;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.AttributedElement;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.constantpool.StringEntry;
import java.lang.classfile.constantpool.Utf8Entry;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Forge on NeoForge, F-N2 and F-N3 ({@code docs/plans/FORGE_ON_NEOFORGE.md}, ADR-0051): whether a MinecraftForge mod uses
 * only the Forge API that runs when NeoForge hosts the game. Such a mod is handed to NeoForge's FML, which constructs it
 * with Forge's own {@code FMLModContainer}, gives it Forge's setup and load complete events and the Forge game events
 * NeoForge's are passed on as ({@code ForgeEventPairs} in the Forge bridge); any other mod stays left out ({@code
 * PLEXUS-COMPAT-229}) with what it uses beyond that, so that no mod runs with listeners that are never called.
 *
 * <p>The check reads every class of the jar (not of the jars nested in it) and collects each {@code net/minecraftforge/}
 * class its constant pool names, in class entries, descriptors, signatures and annotations alike.
 *
 * <p>Thread: stateless.
 */
public final class ForgeOnNeoForgeScope {

    /** Forge's tooltip render event, named by the nested {@code GatherComponents} as its outer class (ADR-0051 66). */
    static final String RENDER_TOOLTIP_EVENT = "net/minecraftforge/client/event/RenderTooltipEvent";

    /**
     * Forge's client item extensions (ADR-0051 66). On a client a mod may look them up and read their font, which the
     * host answers from NeoForge's; a class of the mod that implements them is named, as on a client nothing reads a
     * Forge item's own extensions (its {@code initializeClient} is not called).
     */
    static final String ITEM_EXTENSIONS = "net/minecraftforge/client/extensions/common/IClientItemExtensions";

    /** Forge's client event factory, of which a mod may call the container screen events' (ADR-0051 101). */
    static final String FORGE_EVENT_FACTORY_CLIENT = "net/minecraftforge/client/event/ForgeEventFactoryClient";

    /**
     * The Forge classes that run: the mod annotation and loading context (F-N2), the lifecycle events passed on (F-N2,
     * F-N3; {@code FMLConstructModEvent} F-N6), the game events of the Forge bridge's {@code ForgeEventPairs.GAME_EVENTS} with the interfaces and types
     * their members use (F-N3), and registration with a registry key (F-N4: {@code DeferredRegister}, its {@code
     * RegistryObject}s, Forge's {@code RegisterEvent}, which NeoForge's is passed on as, and the keys of {@code
     * ForgeRegistries.Keys}; F-N4 lookups: {@code ForgeRegistries} and {@code IForgeRegistry}, of which only some
     * members, see {@link #ONLY_MEMBERS}). The {@code RegisterEvent} helper (which needs Forge's {@code
     * ModLoadingContext}) is not here: its name in a mod's descriptors leaves it out. Also Forge's own game event bus ({@code
     * MinecraftForge.EVENT_BUS}, an {@code EventBusMigrationHelper} that registers a mod's listeners on the static
     * buses of the events passed on) and Forge's paths ({@code FMLPaths}, from Forge's {@code fmlloader} jar, which the
     * host sets to the game's paths), and the side and game directory the mod runs with: Forge's {@code Dist} (from
     * Forge's {@code mergetool-api} jar) and the members of {@link #ONLY_MEMBERS}. Forge's {@code OnlyIn} and {@code
     * OnlyIns} too (ADR-0051 37, 45): the host offers the Forge mods' classes to Forge's own dist cleaner, which takes
     * the ones it would take on a player's Forge.
     */
    private static final Set<String> CLASSES = Set.of(
            // ADR-0051 81: what the adapters of plexus-forge-on-neoforge-v26_2 make work; the host leaves out the mods
            // naming a class whose adapter does not link on the release.
            "net/minecraftforge/common/ToolAction",
            "net/minecraftforge/common/ToolActions",
            "net/minecraftforge/common/capabilities/AutoRegisterCapability",
            "net/minecraftforge/common/capabilities/Capability",
            "net/minecraftforge/common/capabilities/CapabilityManager",
            "net/minecraftforge/common/capabilities/CapabilityToken",
            "net/minecraftforge/common/capabilities/ICapabilityProvider",
            "net/minecraftforge/common/capabilities/ICapabilitySerializable",
            "net/minecraftforge/common/util/INBTSerializable",
            "net/minecraftforge/common/util/LazyOptional",
            "net/minecraftforge/common/util/NonNullSupplier",
            "net/minecraftforge/common/util/NonNullConsumer",
            "net/minecraftforge/common/util/NonNullFunction",
            "net/minecraftforge/common/util/NonNullPredicate",
            // ADR-0051 87: adapters.
            "net/minecraftforge/client/event/EntityRenderersEvent",
            "net/minecraftforge/client/event/EntityRenderersEvent$RegisterRenderers",
            "net/minecraftforge/client/event/EntityRenderersEvent$RegisterLayerDefinitions",
            "net/minecraftforge/client/event/RegisterColorHandlersEvent",
            "net/minecraftforge/client/event/RegisterColorHandlersEvent$Block",
            "net/minecraftforge/client/event/RegisterParticleProvidersEvent",
            "net/minecraftforge/registries/MissingMappingsEvent",
            "net/minecraftforge/registries/MissingMappingsEvent$Mapping",
            // ADR-0051 121: a registry's IDs may have changed (IdMappingAdapter; see ONLY_MEMBERS). Not IdRemapping,
            // which only the event's constructor takes.
            "net/minecraftforge/registries/IdMappingEvent",
            "net/minecraftforge/registries/IdMappingEvent$ModRemapping",
            // ADR-0051 88: Forge's fluid type registry, read through FluidTypesAdapter, and the client extensions of
            // fluid
            // types, which FluidExtensionsAdapter hands to NeoForge.
            "net/minecraftforge/registries/DeferredRegister$RegistryHolder",
            "net/minecraftforge/client/extensions/common/IClientFluidTypeExtensions",
            // Of ForgeMod only the fluid types (ONLY_MEMBERS).
            "net/minecraftforge/common/ForgeMod",
            // ADR-0051 97: Forge's picture-in-picture renderers, handed to NeoForge's pools (PictureInPictureAdapter).
            "net/minecraftforge/client/event/RegisterPictureInPictureRendererEvent",
            // ADR-0051 102: a creative tab's contents (CreativeTabContentsAdapter; see ONLY_MEMBERS).
            "net/minecraftforge/event/BuildCreativeModeTabContentsEvent",
            // ADR-0051 157: posted by ItemComponentsAdapter as NeoForge builds the default components of items.
            "net/minecraftforge/event/GatherComponentsEvent",
            "net/minecraftforge/event/GatherComponentsEvent$Item",
            // ADR-0051 103: the context of NeoForge's ops (ConditionsAdapter; see ONLY_MEMBERS). Forge's ICondition and
            // its IContext are renamed to NeoForge's (ForgeClassRenames).
            "net/minecraftforge/common/crafting/conditions/ConditionCodec",
            // ADR-0051 164: a tag key both loaders give the same c: name (see ONLY_MEMBERS).
            "net/minecraftforge/common/Tags",
            "net/minecraftforge/common/Tags$EntityTypes",
            // ADR-0051 104: Forge's item handler, an interface of vanilla types only with no default method, which a
            // mod implements or calls on an object another mod gave it. Forge's own class runs; NeoForge has no such
            // interface, and the capability that hands one out stays left out.
            "net/minecraftforge/items/IItemHandler",
            // ADR-0051 100: data generation, as types and the members ONLY_MEMBERS lists. On MinecraftForge only
            // DatagenModLoader, in a data run, makes GatherDataEvent and ExistingFileHelper, so a listener or a
            // provider
            // never runs in a client or server game there either.
            "net/minecraftforge/data/event/GatherDataEvent",
            "net/minecraftforge/data/event/GatherDataEvent$DataGeneratorConfig",
            "net/minecraftforge/data/loading/DatagenModLoader",
            "net/minecraftforge/common/data/ExistingFileHelper",
            "net/minecraftforge/event/AttachCapabilitiesEvent",
            "net/minecraftforge/event/AttachCapabilitiesEvent$Entities",
            "net/minecraftforge/common/util/BlockSnapshot",
            "net/minecraftforge/event/entity/EntityMobGriefingEvent",
            "net/minecraftforge/event/entity/ProjectileImpactEvent",
            "net/minecraftforge/event/entity/ProjectileImpactEvent$ImpactResult",
            "net/minecraftforge/event/entity/living/LivingAttackEvent",
            "net/minecraftforge/event/entity/living/MobSpawnEvent",
            "net/minecraftforge/event/entity/living/MobSpawnEvent$FinalizeSpawn",
            "net/minecraftforge/event/entity/player/EntityItemPickupEvent",
            "net/minecraftforge/event/entity/player/FillBucketEvent",
            "net/minecraftforge/event/entity/player/PlayerEvent$BreakSpeed",
            "net/minecraftforge/event/entity/player/PlayerInteractEvent$EntityInteractSpecific",
            "net/minecraftforge/event/entity/player/PlayerInteractEvent$LeftClickBlock",
            "net/minecraftforge/event/entity/player/PlayerInteractEvent$LeftClickBlock$Action",
            "net/minecraftforge/event/level/BlockEvent$BlockToolModificationEvent",
            "net/minecraftforge/event/level/BlockEvent$BreakEvent",
            "net/minecraftforge/event/level/BlockEvent$CropGrowEvent",
            "net/minecraftforge/event/level/BlockEvent$CropGrowEvent$Post",
            "net/minecraftforge/event/level/BlockEvent$CropGrowEvent$Pre",
            "net/minecraftforge/event/level/BlockEvent$EntityMultiPlaceEvent",
            "net/minecraftforge/event/level/BlockEvent$EntityPlaceEvent",
            "net/minecraftforge/event/level/NoteBlockEvent",
            "net/minecraftforge/event/level/NoteBlockEvent$Change",
            "net/minecraftforge/event/level/NoteBlockEvent$Note",
            "net/minecraftforge/event/level/NoteBlockEvent$Octave",
            "net/minecraftforge/event/level/NoteBlockEvent$Play",
            "net/minecraftforge/server/ServerLifecycleHooks",
            "net/minecraftforge/fml/common/Mod",
            // F-N6: Forge's FMLModContainer registers these with the scan data the host gives it.
            "net/minecraftforge/fml/common/Mod$EventBusSubscriber",
            "net/minecraftforge/fml/common/Mod$EventBusSubscriber$Bus",
            "net/minecraftforge/fml/javafmlmod/FMLJavaModLoadingContext",
            "net/minecraftforge/fml/event/lifecycle/FMLConstructModEvent",
            "net/minecraftforge/fml/event/lifecycle/FMLCommonSetupEvent",
            "net/minecraftforge/fml/event/lifecycle/FMLClientSetupEvent",
            "net/minecraftforge/fml/event/lifecycle/FMLDedicatedServerSetupEvent",
            "net/minecraftforge/fml/event/lifecycle/FMLLoadCompleteEvent",
            // ADR-0051 83: messages between Forge mods; a NeoForge mod is not in Forge's mod list, so sendTo answers
            // false.
            "net/minecraftforge/fml/event/lifecycle/InterModEnqueueEvent",
            "net/minecraftforge/fml/event/lifecycle/InterModProcessEvent",
            "net/minecraftforge/fml/InterModComms",
            "net/minecraftforge/fml/InterModComms$IMCMessage",
            "net/minecraftforge/fml/LogicalSide",
            "net/minecraftforge/event/TickEvent",
            "net/minecraftforge/event/TickEvent$ServerTickEvent",
            "net/minecraftforge/event/TickEvent$ServerTickEvent$Pre",
            "net/minecraftforge/event/TickEvent$ServerTickEvent$Post",
            "net/minecraftforge/event/TickEvent$LevelTickEvent",
            "net/minecraftforge/event/TickEvent$LevelTickEvent$Pre",
            "net/minecraftforge/event/TickEvent$LevelTickEvent$Post",
            "net/minecraftforge/event/TickEvent$PlayerTickEvent",
            "net/minecraftforge/event/TickEvent$PlayerTickEvent$Pre",
            "net/minecraftforge/event/TickEvent$PlayerTickEvent$Post",
            "net/minecraftforge/event/TickEvent$ClientTickEvent",
            "net/minecraftforge/event/TickEvent$ClientTickEvent$Pre",
            "net/minecraftforge/event/TickEvent$ClientTickEvent$Post",
            "net/minecraftforge/event/TickEvent$RenderTickEvent",
            "net/minecraftforge/event/TickEvent$RenderTickEvent$Pre",
            "net/minecraftforge/event/TickEvent$RenderTickEvent$Post",
            "net/minecraftforge/event/entity/living/LivingEvent",
            "net/minecraftforge/event/entity/player/PlayerEvent",
            "net/minecraftforge/event/entity/player/PlayerEvent$PlayerLoggedInEvent",
            "net/minecraftforge/event/entity/player/PlayerEvent$PlayerLoggedOutEvent",
            "net/minecraftforge/event/entity/player/PlayerEvent$PlayerRespawnEvent",
            "net/minecraftforge/event/entity/player/PlayerEvent$PlayerChangedDimensionEvent",
            "net/minecraftforge/event/RegisterCommandsEvent",
            "net/minecraftforge/event/AddReloadListenerEvent",
            "net/minecraftforge/client/event/RegisterKeyMappingsEvent",
            "net/minecraftforge/client/event/ClientPlayerNetworkEvent",
            "net/minecraftforge/client/event/ClientPlayerNetworkEvent$LoggingIn",
            "net/minecraftforge/client/event/ClientPlayerNetworkEvent$LoggingOut",
            "net/minecraftforge/client/event/ClientPlayerNetworkEvent$Clone",
            "net/minecraftforge/event/server/ServerLifecycleEvent",
            "net/minecraftforge/event/server/ServerAboutToStartEvent",
            "net/minecraftforge/event/level/LevelEvent",
            "net/minecraftforge/event/level/LevelEvent$Load",
            "net/minecraftforge/event/level/LevelEvent$Unload",
            "net/minecraftforge/event/entity/player/PlayerEvent$Clone",
            // Passed on from NeoForge's (ForgeEventPairs.GAME_EVENTS), with its interface.
            "net/minecraftforge/event/entity/item/ItemTossEvent",
            "net/minecraftforge/event/entity/item/ItemEvent",
            // ADR-0051 61: passed on with what Forge's listeners set written back, and its superclass, but not that
            // superclass's BUS (MEMBERS), whose listeners would get the other player interaction events too.
            "net/minecraftforge/event/entity/player/PlayerInteractEvent$RightClickBlock",
            "net/minecraftforge/event/entity/player/PlayerInteractEvent",
            // ADR-0051 25: passed on with the shape of the release; where no shape holds the host leaves out the mods
            // that name it (ForgeEventPairs.RELEASE_EVENTS in the Forge bridge).
            "net/minecraftforge/event/entity/player/ItemTooltipEvent",
            // ADR-0051 62: passed on in a client game from NeoForge's ClientPacketReceived, where the release has it.
            "net/minecraftforge/event/TagsUpdatedEvent",
            "net/minecraftforge/event/TagsUpdatedEvent$UpdateCause",
            // ADR-0051 29: the screen and input events passed on in a client game (ForgeEventPairs.RELEASE_EVENTS), and
            // the interfaces they implement. Not ScreenEvent's CharacterTyped and BackgroundRendered.
            "net/minecraftforge/client/event/ScreenEvent",
            // ADR-0051 65: Opening with the new screen written back, Init with the screen's add and remove callbacks.
            "net/minecraftforge/client/event/ScreenEvent$Opening",
            "net/minecraftforge/client/event/ScreenEvent$Init",
            "net/minecraftforge/client/event/ScreenEvent$Init$Pre",
            "net/minecraftforge/client/event/ScreenEvent$Init$Post",
            "net/minecraftforge/client/event/ScreenEvent$MouseInput",
            "net/minecraftforge/client/event/ScreenEvent$MouseButtonPressed",
            "net/minecraftforge/client/event/ScreenEvent$MouseButtonPressed$Pre",
            "net/minecraftforge/client/event/ScreenEvent$MouseButtonReleased",
            "net/minecraftforge/client/event/ScreenEvent$MouseButtonReleased$Pre",
            // ADR-0051 31: with the result Forge's listeners set, written back to NeoForge's event.
            "net/minecraftforge/client/event/ScreenEvent$MouseButtonPressed$Post",
            "net/minecraftforge/client/event/ScreenEvent$MouseButtonReleased$Post",
            "net/minecraftforge/common/util/Result",
            "net/minecraftforge/common/util/Result$Holder",
            "net/minecraftforge/common/util/HasResult",
            "net/minecraftforge/common/util/HasResult$Record",
            "net/minecraftforge/client/event/ScreenEvent$MouseDragged",
            "net/minecraftforge/client/event/ScreenEvent$MouseDragged$Pre",
            "net/minecraftforge/client/event/ScreenEvent$MouseScrolled",
            "net/minecraftforge/client/event/ScreenEvent$MouseScrolled$Pre",
            "net/minecraftforge/client/event/ScreenEvent$MouseScrolled$Post",
            "net/minecraftforge/client/event/ScreenEvent$KeyInput",
            "net/minecraftforge/client/event/ScreenEvent$KeyPressed",
            "net/minecraftforge/client/event/ScreenEvent$KeyPressed$Pre",
            "net/minecraftforge/client/event/ScreenEvent$KeyPressed$Post",
            "net/minecraftforge/client/event/ScreenEvent$KeyReleased",
            "net/minecraftforge/client/event/ScreenEvent$KeyReleased$Pre",
            "net/minecraftforge/client/event/ScreenEvent$KeyReleased$Post",
            "net/minecraftforge/client/event/ScreenEvent$Closing",
            "net/minecraftforge/client/event/InputEvent",
            "net/minecraftforge/client/event/InputEvent$Key",
            "net/minecraftforge/client/event/InputEvent$MouseButton",
            "net/minecraftforge/client/event/InputEvent$MouseButton$Pre",
            "net/minecraftforge/client/event/InputEvent$MouseButton$Post",
            "net/minecraftforge/client/event/InputEvent$MouseScrollingEvent",
            // ADR-0051 49: client command registration (ForgeEventPairs.RELEASE_EVENTS) and client reload listeners
            // (ForgeClientReloadListeners in the Forge bridge's host), passed on in a client game; Forge's own client
            // command source, and of Forge's client command handler only getSource (see ONLY_MEMBERS).
            "net/minecraftforge/client/event/RegisterClientCommandsEvent",
            "net/minecraftforge/client/event/RegisterClientReloadListenersEvent",
            "net/minecraftforge/client/ClientCommandSourceStack",
            "net/minecraftforge/client/ClientCommandHandler",
            // ADR-0051 52: Forge's GUI overlay layers, added to a mirror of Forge's vanilla tree and drawn by
            // NeoForge's
            // GUI layers (ForgeGuiLayers), and Forge's name tag event (ForgeNameTags); only some members, see
            // ONLY_MEMBERS.
            "net/minecraftforge/client/event/AddGuiOverlayLayersEvent",
            // ADR-0051 M2, M3: loading warnings, and the movement input and camera angle events (ForgeEventPairs).
            "net/minecraftforge/fml/ModLoader",
            "net/minecraftforge/fml/ModLoadingWarning",
            "net/minecraftforge/client/event/MovementInputUpdateEvent",
            "net/minecraftforge/client/event/ViewportEvent",
            "net/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles",
            "net/minecraftforge/client/gui/overlay/ForgeLayer",
            "net/minecraftforge/client/gui/overlay/ForgeLayeredDraw",
            "net/minecraftforge/client/gui/overlay/ForgeLayeredDraw$LayerOffset",
            "net/minecraftforge/client/event/RenderNameTagEvent",
            // ADR-0051 66: the tooltip's elements (ForgeEventPairs) and the tooltip component factories
            // (ForgeTooltipComponentFactories), passed on in a client game; Forge's client item extensions answered
            // from
            // NeoForge's, of which only some members, see ONLY_MEMBERS and ITEM_EXTENSIONS. RenderTooltipEvent itself
            // only as the outer class of GatherComponents (MEMBER_ONLY_CLASSES).
            "net/minecraftforge/client/event/RenderTooltipEvent$GatherComponents",
            "net/minecraftforge/client/event/RegisterClientTooltipComponentFactoriesEvent",
            ITEM_EXTENSIONS,
            ITEM_EXTENSIONS + "$FontContext",
            // ADR-0051 74: screen drawing, crafting and chat events (ForgeEventPairs.RELEASE_EVENTS), and a container
            // screen's background and foreground (ForgeContainerScreenEvents in the Forge bridge's host).
            "net/minecraftforge/client/event/ScreenEvent$Render",
            "net/minecraftforge/client/event/ScreenEvent$Render$Pre",
            "net/minecraftforge/client/event/ScreenEvent$Render$Post",
            "net/minecraftforge/event/entity/player/PlayerEvent$ItemCraftedEvent",
            "net/minecraftforge/client/event/ClientChatReceivedEvent",
            "net/minecraftforge/client/event/ClientChatReceivedEvent$Player",
            "net/minecraftforge/client/event/SystemMessageReceivedEvent",
            "net/minecraftforge/client/event/ClientChatEvent",
            "net/minecraftforge/client/event/ContainerScreenEvent",
            "net/minecraftforge/client/event/ContainerScreenEvent$Render",
            "net/minecraftforge/client/event/ContainerScreenEvent$Render$Background",
            "net/minecraftforge/client/event/ContainerScreenEvent$Render$Foreground",
            // ADR-0051 77: the finished atlas and model bake and the boss bars (ForgeEventPairs.RELEASE_EVENTS), and a
            // loading stage's work queue, which the host runs for the stages it passes on (see ONLY_MEMBERS).
            "net/minecraftforge/client/event/TextureStitchEvent",
            "net/minecraftforge/client/event/TextureStitchEvent$Post",
            "net/minecraftforge/client/event/ModelEvent",
            "net/minecraftforge/client/event/ModelEvent$BakingCompleted",
            "net/minecraftforge/client/event/CustomizeGuiOverlayEvent",
            "net/minecraftforge/client/event/CustomizeGuiOverlayEvent$BossEventProgress",
            "net/minecraftforge/fml/DeferredWorkQueue",
            "net/minecraftforge/fml/ModLoadingStage",
            // ADR-0051 78: what xaerolib uses; the empty model data goes to the vanilla model methods
            // (ForgeClassRenames), and the reflection helper finds members by the names it is given.
            "net/minecraftforge/network/NetworkDirection",
            "net/minecraftforge/event/entity/player/PermissionsChangedEvent",
            // ADR-0051 169, 170: more events, block entity capabilities and hooks (see ONLY_MEMBERS for the last).
            "net/minecraftforge/client/event/ComputeFovModifierEvent",
            "net/minecraftforge/client/event/ScreenEvent$BackgroundRendered",
            "net/minecraftforge/client/event/ScreenEvent$MouseDragged$Post",
            "net/minecraftforge/event/CommandEvent",
            "net/minecraftforge/event/entity/EntityTravelToDimensionEvent",
            "net/minecraftforge/event/entity/living/LivingHealEvent",
            "net/minecraftforge/event/entity/living/MobEffectEvent",
            "net/minecraftforge/event/entity/living/MobEffectEvent$Added",
            "net/minecraftforge/event/entity/living/MobEffectEvent$Expired",
            "net/minecraftforge/event/entity/player/PlayerContainerEvent",
            "net/minecraftforge/event/entity/player/PlayerContainerEvent$Open",
            "net/minecraftforge/event/furnace/FurnaceFuelBurnTimeEvent",
            "net/minecraftforge/event/level/ChunkWatchEvent$UnWatch",
            "net/minecraftforge/client/event/InputEvent$InteractionKeyMappingTriggered",
            "net/minecraftforge/client/event/InputEvent$InteractionKeyMappingTriggered$Attack",
            "net/minecraftforge/client/event/InputEvent$InteractionKeyMappingTriggered$UseItem",
            "net/minecraftforge/client/event/InputEvent$InteractionKeyMappingTriggered$PickBlock",
            "net/minecraftforge/client/event/ModelEvent$RegisterModelStateDefinitions",
            "net/minecraftforge/common/capabilities/ForgeCapabilities",
            "net/minecraftforge/energy/IEnergyStorage",
            "net/minecraftforge/event/AttachCapabilitiesEvent$BlockEntities",
            "net/minecraftforge/items/wrapper/InvWrapper",
            "net/minecraftforge/event/ForgeEventFactory",
            "net/minecraftforge/fluids/FluidUtil",
            "net/minecraftforge/event/entity/EntityAttributeCreationEvent",
            "net/minecraftforge/event/entity/SpawnPlacementRegisterEvent",
            "net/minecraftforge/event/entity/SpawnPlacementRegisterEvent$Operation",
            "net/minecraftforge/event/entity/living/LivingDamageEvent",
            "net/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent",
            "net/minecraftforge/event/entity/living/MobEffectEvent$Applicable",
            "net/minecraftforge/event/entity/living/MobEffectEvent$Remove",
            "net/minecraftforge/event/level/BlockFeatureGrowEvent",
            // ADR-0051 80: events built from NeoForge's getters alone (ForgeEventPairs.WORLD_AND_ENTITY).
            "net/minecraftforge/client/event/RenderHandEvent",
            "net/minecraftforge/event/OnDatapackSyncEvent",
            "net/minecraftforge/event/entity/EntityEvent$EnteringSection",
            "net/minecraftforge/event/entity/EntityLeaveLevelEvent",
            "net/minecraftforge/event/entity/EntityTeleportEvent",
            "net/minecraftforge/event/entity/EntityTeleportEvent$ChorusFruit",
            "net/minecraftforge/event/entity/EntityTeleportEvent$EnderEntity",
            "net/minecraftforge/event/entity/EntityTeleportEvent$EnderPearl",
            "net/minecraftforge/event/entity/EntityTeleportEvent$SpreadPlayersCommand",
            "net/minecraftforge/event/entity/EntityTeleportEvent$TeleportCommand",
            "net/minecraftforge/event/entity/living/LivingDeathEvent",
            "net/minecraftforge/event/entity/living/LivingEntityUseItemEvent",
            "net/minecraftforge/event/entity/living/LivingEntityUseItemEvent$Stop",
            "net/minecraftforge/event/entity/living/LivingEntityUseItemEvent$Tick",
            "net/minecraftforge/event/entity/player/AttackEntityEvent",
            "net/minecraftforge/event/entity/player/PlayerEvent$StartTracking",
            "net/minecraftforge/event/entity/player/PlayerInteractEvent$RightClickItem",
            "net/minecraftforge/event/level/BlockEvent",
            "net/minecraftforge/event/level/BlockEvent$FarmlandTrampleEvent",
            "net/minecraftforge/event/level/BlockEvent$FluidPlaceBlockEvent",
            "net/minecraftforge/event/level/BlockEvent$NeighborNotifyEvent",
            "net/minecraftforge/event/level/BlockEvent$PortalSpawnEvent",
            "net/minecraftforge/event/level/ChunkEvent",
            "net/minecraftforge/event/level/ChunkEvent$Load",
            "net/minecraftforge/event/level/ChunkEvent$Unload",
            "net/minecraftforge/event/level/ChunkWatchEvent",
            "net/minecraftforge/event/level/ChunkWatchEvent$Watch",
            "net/minecraftforge/event/level/ExplosionEvent",
            "net/minecraftforge/event/level/ExplosionEvent$Detonate",
            "net/minecraftforge/fml/util/ObfuscationReflectionHelper",
            "net/minecraftforge/fml/util/ObfuscationReflectionHelper$UnableToFindFieldException",
            "net/minecraftforge/fml/util/ObfuscationReflectionHelper$UnableToFindMethodException",
            "net/minecraftforge/fml/util/ObfuscationReflectionHelper$UnableToAccessFieldException",
            "net/minecraftforge/event/server/ServerStartingEvent",
            "net/minecraftforge/event/server/ServerStartedEvent",
            "net/minecraftforge/event/server/ServerStoppingEvent",
            "net/minecraftforge/event/server/ServerStoppedEvent",
            "net/minecraftforge/event/entity/EntityEvent",
            "net/minecraftforge/event/entity/EntityJoinLevelEvent",
            "net/minecraftforge/registries/DeferredRegister",
            "net/minecraftforge/registries/RegistryObject",
            "net/minecraftforge/registries/RegisterEvent",
            "net/minecraftforge/registries/ForgeRegistries",
            "net/minecraftforge/registries/ForgeRegistries$Keys",
            "net/minecraftforge/registries/IForgeRegistry",
            // ADR-0051 57: the new registry events, posted once from NeoForge's; of their members only the bus and
            // dataPackRegistry (see ONLY_MEMBERS). Not NewRegistryEvent.create or RegistryBuilder, which need Forge's
            // registries.
            "net/minecraftforge/registries/NewRegistryEvent",
            "net/minecraftforge/registries/DataPackRegistryEvent",
            "net/minecraftforge/registries/DataPackRegistryEvent$NewRegistry",
            "net/minecraftforge/common/MinecraftForge",
            "net/minecraftforge/common/EventBusMigrationHelper",
            "net/minecraftforge/fml/loading/FMLPaths",
            // ADR-0051 60: the folder of default config files (defaultConfigPath only, see ONLY_MEMBERS), which the
            // host's patch of Forge's fmlloader answers with NeoForge's setting.
            "net/minecraftforge/fml/loading/FMLConfig",
            // ADR-0051 134: the side of the current thread (get only, see ONLY_MEMBERS), which the host's patch of
            // Forge's fmlcore answers with NeoForge's.
            "net/minecraftforge/fml/util/thread/EffectiveSide",
            "net/minecraftforge/api/distmarker/Dist",
            "net/minecraftforge/api/distmarker/OnlyIn",
            "net/minecraftforge/api/distmarker/OnlyIns",
            "net/minecraftforge/fml/loading/FMLEnvironment",
            "net/minecraftforge/fml/loading/FMLLoader",
            "net/minecraftforge/fml/IExtensionPoint",
            "net/minecraftforge/fml/IExtensionPoint$DisplayTest",
            "net/minecraftforge/fml/ModList",
            "net/minecraftforge/fml/ModLoadingContext",
            "net/minecraftforge/fml/ModContainer",
            "net/minecraftforge/forgespi/language/IModInfo",
            // ADR-0051 38: Forge's own records of the Forge mods' files, which the host builds with Forge's parser and
            // scan (ForgeModFiles in the Forge bridge's host) and gives Forge's loading mod list.
            "net/minecraftforge/fml/loading/LoadingModList",
            "net/minecraftforge/fml/loading/moddiscovery/ModFile",
            "net/minecraftforge/fml/loading/moddiscovery/ModFileInfo",
            "net/minecraftforge/fml/loading/moddiscovery/ModInfo",
            "net/minecraftforge/forgespi/locating/IModFile",
            "net/minecraftforge/forgespi/language/IModFileInfo",
            "net/minecraftforge/forgespi/language/IModInfo$ModVersion",
            "net/minecraftforge/forgespi/language/IModInfo$Ordering",
            "net/minecraftforge/forgespi/language/IModInfo$DependencySide",
            "net/minecraftforge/forgespi/language/ModFileScanData",
            "net/minecraftforge/forgespi/language/ModFileScanData$AnnotationData",
            "net/minecraftforge/forgespi/language/ModFileScanData$ClassData",
            "net/minecraftforge/forgespi/language/ModFileScanData$EnumData",
            // ADR-0051 43: Forge's permission API, answered by NeoForge's (ForgePermissions in the Forge bridge's
            // host);
            // not Forge's handler choice (PermissionGatherEvent.Handler and the handler interfaces), which NeoForge's
            // setting makes.
            "net/minecraftforge/server/permission/PermissionAPI",
            "net/minecraftforge/server/permission/events/PermissionGatherEvent",
            "net/minecraftforge/server/permission/events/PermissionGatherEvent$Nodes",
            "net/minecraftforge/server/permission/nodes/PermissionDynamicContext",
            "net/minecraftforge/server/permission/nodes/PermissionDynamicContextKey",
            "net/minecraftforge/server/permission/nodes/PermissionNode",
            "net/minecraftforge/server/permission/nodes/PermissionNode$PermissionResolver",
            "net/minecraftforge/server/permission/nodes/PermissionType",
            "net/minecraftforge/server/permission/nodes/PermissionTypes",
            // ADR-0051 41: Forge's version classes, which read the versions of their packages in Forge's universal jar.
            "net/minecraftforge/versions/forge/ForgeVersion",
            "net/minecraftforge/versions/mcp/MCPVersion",
            // F-N6: configs, kept and loaded by Forge's own config tracker (ForgeConfigs in the Forge bridge's host).
            "net/minecraftforge/common/ForgeConfigSpec",
            "net/minecraftforge/common/ForgeConfigSpec$Builder",
            "net/minecraftforge/common/ForgeConfigSpec$Builder$BuilderConsumer",
            "net/minecraftforge/common/ForgeConfigSpec$BuilderContext",
            "net/minecraftforge/common/ForgeConfigSpec$ConfigValue",
            "net/minecraftforge/common/ForgeConfigSpec$BooleanValue",
            "net/minecraftforge/common/ForgeConfigSpec$ByteValue",
            "net/minecraftforge/common/ForgeConfigSpec$ShortValue",
            "net/minecraftforge/common/ForgeConfigSpec$IntValue",
            "net/minecraftforge/common/ForgeConfigSpec$LongValue",
            "net/minecraftforge/common/ForgeConfigSpec$FloatValue",
            "net/minecraftforge/common/ForgeConfigSpec$DoubleValue",
            "net/minecraftforge/common/ForgeConfigSpec$EnumValue",
            "net/minecraftforge/common/ForgeConfigSpec$ValueSpec",
            "net/minecraftforge/common/ForgeConfigSpec$Range",
            "net/minecraftforge/fml/config/IConfigSpec",
            "net/minecraftforge/fml/config/IConfigEvent",
            "net/minecraftforge/fml/config/ModConfig",
            "net/minecraftforge/fml/config/ModConfig$Type",
            "net/minecraftforge/fml/config/ConfigTracker",
            // ADR-0051 36: Forge's log markers (static Marker constants), and Forge's own mod container, which the
            // host constructs for each Forge mod (its members as ModContainer's below).
            "net/minecraftforge/fml/Logging",
            "net/minecraftforge/fml/javafmlmod/FMLModContainer",
            "net/minecraftforge/fml/event/config/ModConfigEvent",
            "net/minecraftforge/fml/event/config/ModConfigEvent$Loading",
            "net/minecraftforge/fml/event/config/ModConfigEvent$Reloading",
            "net/minecraftforge/fml/event/config/ModConfigEvent$Unloading",
            // F-N6: a config screen registered on the mod's container, which NeoForge's mod list gets from the host's
            // container (ForgeConfigScreens in the Forge bridge's host); MinecraftForge.registerConfigScreen registers
            // it
            // on the active container, which the host sets while the mod is constructed and gets a lifecycle event.
            "net/minecraftforge/client/ConfigScreenHandler",
            "net/minecraftforge/client/ConfigScreenHandler$ConfigScreenFactory",
            // F-N6 networking (ADR-0051 22): play-phase SimpleChannel messages, carried over NeoForge's payloads by the
            // host (ForgeNetworking) and Forge's own channel classes, with ForgeNetworkRules' redirects.
            // Of NetworkDirection only the play phase's (ADR-0051 78, see ONLY_MEMBERS).
            "net/minecraftforge/network/ChannelBuilder",
            "net/minecraftforge/network/Channel",
            "net/minecraftforge/network/Channel$VersionTest",
            // A version test's lambda names the status it is asked about; the host does not ask it (ADR-0051 22).
            "net/minecraftforge/network/Channel$VersionTest$Status",
            "net/minecraftforge/network/SimpleChannel",
            "net/minecraftforge/network/SimpleChannel$MessageBuilder",
            // ADR-0051 32: event channels, whose payloads reach their listeners through Forge's NetworkInstance as the
            // SimpleChannel's do.
            "net/minecraftforge/network/EventNetworkChannel",
            "net/minecraftforge/network/PacketDistributor",
            "net/minecraftforge/network/PacketDistributor$PacketTarget",
            // ADR-0051 71: the NEAR target's point, and payload channels, whose message types the host registers with
            // NeoForge too. Of NetworkProtocol only PLAY and buildPacket (see ONLY_MEMBERS).
            "net/minecraftforge/network/PacketDistributor$TargetPoint",
            "net/minecraftforge/network/NetworkProtocol",
            "net/minecraftforge/network/payload/PayloadConnection",
            "net/minecraftforge/network/payload/PayloadProtocol",
            "net/minecraftforge/network/payload/PayloadFlow",
            "net/minecraftforge/event/network/CustomPayloadEvent",
            "net/minecraftforge/event/network/CustomPayloadEvent$Context");

    /** The members of a Forge mod container that Forge's own {@code FMLModContainer} answers as on Forge. */
    private static final Set<String> CONTAINER_MEMBERS = Set.of(
            "getModId",
            "getNamespace",
            "getModInfo",
            "getMod",
            "matches",
            "getCustomExtension",
            "registerExtensionPoint",
            "registerDisplayTest",
            "getModBusGroup",
            "addConfig");

    /** What a Forge mod may use of Forge's {@code ForgeLayeredDraw} (ADR-0051 52): its vanilla names and layer moves. */
    private static final Set<String> LAYERED_DRAW_MEMBERS = Set.of(
            "add",
            "addAbove",
            "addBelow",
            "addWithCondition",
            // ADR-0051 M1
            "addConditionTo",
            "getChild",
            "locateStack",
            "putAbove",
            "putBelow",
            "move",
            "getName",
            "VANILLA_ROOT",
            "PRE_SLEEP_STACK",
            "POST_SLEEP_STACK",
            "SLEEP_OVERLAY",
            "CAMERA_OVERLAY",
            "CROSSHAIR",
            "CHANGE_STRATUM",
            "HOTBAR_AND_DECOS",
            "ITEM_HOTBAR",
            "SPECTATOR_HOTBAR",
            "HEALTH_BAR",
            "VEHICLE_HEALTH",
            "BACKGROUND",
            "EXPERIENCE_LEVEL",
            "CONTEXTUAL_INFO",
            "SELECTED_ITEM_NAME",
            "SPECTATOR_ACTION",
            "POTION_EFFECTS",
            "BOSS_OVERLAY",
            "DEMO_OVERLAY",
            "DEBUG_OVERLAY",
            "SCOREBOARD",
            "HOTBAR_MESSAGE",
            "TITLE_OVERLAY",
            "CHAT_OVERLAY",
            "TAB_LIST",
            "SUBTITLE_OVERLAY");

    /** What a Forge mod may use of a mod's information: from its {@code mods.toml} and Forge's own records of its file. */
    private static final Set<String> MOD_INFO_MEMBERS = Set.of(
            "getModId",
            "getDisplayName",
            "getDescription",
            "getVersion",
            "getNamespace",
            // ADR-0051 38
            "getOwningFile",
            "getDependencies",
            // ADR-0051 M2
            "getModProperties");

    /** What a Forge mod may use of Forge's own record of a Forge mod's file (ADR-0051 38). */
    private static final Set<String> MOD_FILE_MEMBERS = Set.of(
            "getFilePath",
            "getFileName",
            "findResource",
            "getModInfos",
            "getModFileInfo",
            "getScanResult",
            "getType",
            "getSubstitutionMap");

    /** What a Forge mod may use of the information Forge's parser read from a Forge mod's {@code mods.toml} (ADR-0051 38). */
    private static final Set<String> MOD_FILE_INFO_MEMBERS =
            Set.of("getMods", "getFile", "versionString", "getLicense", "getConfig", "getFileProperties");

    /**
     * Allowed classes of which only some members may be used: Forge's {@code FMLEnvironment} and {@code FMLLoader} keep
     * the state of Forge's launch, which does not run; the host sets the side and the game directory from NeoForge's
     * before FML starts ({@code ForgeEnvironment} in the Forge bridge), and every other member stays unset. Of the mod's
     * {@code FMLJavaModLoadingContext}: its mod bus group (F-N2) and its extension points, which Forge's own {@code
     * FMLModContainer} keeps (with Forge's {@code IExtensionPoint.DisplayTest}, the only extension point class allowed;
     * nothing on NeoForge reads them), its configs, and the container itself ({@code getContainer()}, ADR-0051 36), of
     * which only what a {@code ModContainer} may use is allowed. {@code get()} (ADR-0051 101) reads the context of the
     * container active in Forge's {@code ModLoadingContext}, which the host sets as Forge's loading does: while the mod
     * is constructed, gets a lifecycle event, and gets a registry event; elsewhere it fails as it does on Forge. Its
     * other members need more of Forge's {@code ModLoadingContext} state ({@code getActiveNamespace()}).
     *
     * <p>Forge's {@code ModList} holds the containers of the Forge mods the host runs ({@code ForgeModList} in the Forge
     * bridge): its members that read those containers, and {@code getMods()}, which the host answers with their mod
     * infos (ADR-0051 24). Its mod file members, and Forge's loading mod list, read Forge's own records of the Forge mods'
     * files (ADR-0051 38): Forge's {@code ModFile}, {@code ModFileInfo} and {@code ModInfo}, made by Forge's parser, and
     * Forge's scan of each file. Of those, the members that read the jar or what its {@code mods.toml} declares; not the
     * jar's signature data, its language providers, locator, access transformers or module name, which Forge's launch
     * sets and the host does not, and not the loading errors and broken files. Forge's {@code ModLoadingContext} has the
     * mod's container as the active one while the mod is constructed and while it gets a lifecycle event; its config
     * ({@code registerConfig}, F-N6) is not set, and its language extension ({@code extension}) is the
     * active container's {@code FMLJavaModLoadingContext}. Of a Forge mod container and
     * its {@code IModInfo}, what Forge's own {@code FMLModContainer} and the host's view of the mod's {@code mods.toml}
     * answer, the mod's file and dependencies from Forge's own {@code ModInfo}; not its configs.
     *
     * <p>Forge's {@code ForgeRegistries} (F-N4): its {@code IForgeRegistry} fields of registries the game has among its
     * built-in ones, which the host makes views of those registries ({@code ForgeRegistriesPatch} in the Forge bridge);
     * not {@code PAINTING_VARIANTS} and {@code BIOMES} (data pack registries) nor the fields of Forge's own registries,
     * except {@code FLUID_TYPES}, which mods read through an adapter as NeoForge's fluid types (ADR-0051 88).
     * Of {@code IForgeRegistry}, the members that view answers ({@code ForgeRegistriesPatch.VIEW_METHODS}, and {@code
     * Iterable}'s); not {@code tags}, {@code getSlaveMap}, {@code getCodec}, {@code getDelegate} and
     * {@code getDelegateOrThrow}.
     */
    private static final Map<String, Set<String>> ONLY_MEMBERS = Map.ofEntries(
            // ADR-0051 100: no member of the data run's event and loader; of its generator config and
            // ExistingFileHelper
            // only what reads an instance, which only a data run makes (not their constructors).
            Map.entry("net/minecraftforge/data/event/GatherDataEvent", Set.of()),
            Map.entry("net/minecraftforge/data/event/GatherDataEvent$DataGeneratorConfig", Set.of("getMods")),
            Map.entry("net/minecraftforge/data/loading/DatagenModLoader", Set.of()),
            Map.entry(
                    "net/minecraftforge/common/data/ExistingFileHelper",
                    Set.of("exists", "getResource", "trackGenerated")),
            // ADR-0051 35: the host runs Forge's own config tracker (decision 19), so a mod reading its configs or
            // unloading the SERVER ones reaches the same tracker it would under Forge.
            Map.entry("net/minecraftforge/fml/config/ConfigTracker", Set.of("fileMap", "unloadConfigs")),
            Map.entry("net/minecraftforge/fml/loading/FMLEnvironment", Set.of("dist", "production")),
            Map.entry("net/minecraftforge/fml/loading/FMLLoader", Set.of("getDist", "getGamePath", "isProduction")),
            Map.entry("net/minecraftforge/fml/loading/FMLConfig", Set.of("defaultConfigPath")),
            Map.entry("net/minecraftforge/fml/util/thread/EffectiveSide", Set.of("get")),
            Map.entry(
                    "net/minecraftforge/fml/javafmlmod/FMLJavaModLoadingContext",
                    Set.of(
                            "getModBusGroup",
                            "registerExtensionPoint",
                            "registerDisplayTest",
                            "registerConfig",
                            // ADR-0051 36: the mod's own container, Forge's FMLModContainer that the host constructed.
                            "getContainer",
                            // ADR-0051 101: the context of the container the host makes active, as Forge's loading
                            // does.
                            "get")),
            Map.entry(
                    "net/minecraftforge/fml/ModList",
                    Set.of(
                            "isLoaded",
                            "getModContainerById",
                            "getModObjectById",
                            "getModContainerByObject",
                            "getLoadedMods",
                            "forEachModContainer",
                            "forEachModInOrder",
                            "applyForEachModContainer",
                            "size",
                            // ADR-0051 24: the mod infos of those containers (ForgeModInfosPatch in the Forge bridge).
                            "getMods",
                            // ADR-0051 38: Forge's own files of the Forge mods, and Forge's scans of them.
                            "getModFiles",
                            "getModFileById",
                            "getAllScanData",
                            "forEachModFile",
                            "applyForEachModFile")),
            Map.entry(
                    "net/minecraftforge/fml/loading/LoadingModList",
                    Set.of("getModFileById", "getModFiles", "getMods", "findResource")),
            Map.entry("net/minecraftforge/forgespi/locating/IModFile", MOD_FILE_MEMBERS),
            Map.entry("net/minecraftforge/fml/loading/moddiscovery/ModFile", MOD_FILE_MEMBERS),
            Map.entry("net/minecraftforge/forgespi/language/IModFileInfo", MOD_FILE_INFO_MEMBERS),
            Map.entry("net/minecraftforge/fml/loading/moddiscovery/ModFileInfo", MOD_FILE_INFO_MEMBERS),
            Map.entry("net/minecraftforge/fml/loading/moddiscovery/ModInfo", MOD_INFO_MEMBERS),
            Map.entry(
                    "net/minecraftforge/forgespi/language/ModFileScanData",
                    Set.of("getAnnotations", "getClasses", "getIModInfoData")),
            Map.entry(
                    "net/minecraftforge/fml/ModLoadingContext",
                    Set.of(
                            "get",
                            "getContainer",
                            "getActiveNamespace",
                            "registerExtensionPoint",
                            "registerDisplayTest",
                            "registerConfig")),
            Map.entry("net/minecraftforge/fml/ModContainer", CONTAINER_MEMBERS),
            // ADR-0051 77: the stages whose queue the host runs (ForgeModContainer.post), and adding work to one.
            Map.entry(
                    "net/minecraftforge/fml/ModLoadingStage",
                    Set.of("CONSTRUCT", "COMMON_SETUP", "SIDED_SETUP", "COMPLETE", "VALIDATE", "getDeferredWorkQueue")),
            Map.entry("net/minecraftforge/fml/ModLoader", Set.of("addWarning")),
            Map.entry("net/minecraftforge/fml/DeferredWorkQueue", Set.of("enqueueWork")),
            // ADR-0051 78
            Map.entry("net/minecraftforge/network/NetworkDirection", Set.of("PLAY_TO_CLIENT", "PLAY_TO_SERVER")),
            // ADR-0051 89: the lookups of a block's data, which find none (ModelDataManagerAdapter). The manager and
            // the
            // model data classes are renamed to NeoForge's (ADR-0051 111, ForgeClassRenames), so allowed as classes.
            Map.entry("net/minecraftforge/client/model/data/ModelDataManager", Set.of("getAt", "getAtOrEmpty")),
            Map.entry(
                    "net/minecraftforge/fml/util/ObfuscationReflectionHelper",
                    Set.of("findField", "findMethod", "findConstructor", "getPrivateValue", "setPrivateValue")),
            // ADR-0051 49: a client command source for the local player, built from the game alone. Not getDispatcher,
            // runCommand or mergeServerCommands, which read or fill Forge's own client dispatcher; nothing fills it
            // here, as NeoForge's handler keeps the client commands.
            Map.entry("net/minecraftforge/client/ClientCommandHandler", Set.of("getSource")),
            // ADR-0051 63: an entity model layer definition, which the host puts in NeoForge's map of the same kind.
            // Only as a call (MEMBER_ONLY_CLASSES): Forge's other hooks are called from MinecraftForge's patched game,
            // which does not run here, so a Mixin into them or a reflective use would do nothing.
            Map.entry("net/minecraftforge/client/ForgeHooksClient", Set.of("registerLayerDefinition")),
            // ADR-0051 102: a creative tab's contents, passed on from NeoForge's event (CreativeTabContentsAdapter),
            // which takes the stacks Forge mods add; not the event's map (getEntries), nor its constructor.
            Map.entry(
                    "net/minecraftforge/event/BuildCreativeModeTabContentsEvent",
                    Set.of(
                            "BUS",
                            "getTab",
                            "getTabKey",
                            "getParameters",
                            "getFlags",
                            "hasPermissions",
                            "accept",
                            "acceptAll",
                            "toString",
                            "hashCode",
                            "equals")),
            // ADR-0051 121: the event IdMappingAdapter posts after NeoForge bakes a registry; not its constructor, as
            // only Forge's registries post it.
            Map.entry(
                    "net/minecraftforge/registries/IdMappingEvent",
                    Set.of("BUS", "getRegistries", "getRemaps", "isFrozen")),
            // ADR-0051 101: a container screen's background and foreground events, which Forge's own methods post on
            // the events' static buses, as the host does for the game's screens (decision 74). Only as calls
            // (MEMBER_ONLY_CLASSES); its other methods are called from MinecraftForge's patched game.
            Map.entry(FORGE_EVENT_FACTORY_CLIENT, Set.of("onContainerRenderBackground", "onContainerRenderForeground")),
            // ADR-0051 66: no member; the name only as the outer class of GatherComponents (MEMBER_ONLY_CLASSES). Its
            // BUS and Pre are not passed on.
            Map.entry(RENDER_TOOLTIP_EVENT, Set.of()),
            // ADR-0051 66: a Forge item's client extensions looked up and their font read, answered from NeoForge's
            // (ForgeItemExtensions in the Forge bridge's host). Its other members are read by MinecraftForge's patched
            // game only. ADR-0051 91: GeckoLib asks the extensions for an armor model; the view and Forge's default
            // give back the model they are handed, as MinecraftForge's default does (NeoForge's own armor model hook
            // takes a layer type Forge's call does not have).
            Map.entry(ITEM_EXTENSIONS, Set.of("of", "getFont", "DEFAULT", "getGenericArmorModel")),
            // ADR-0051 52: the vanilla names and the members that add a mod's layers or move them; not replace,
            // addConditionTo, getChild, getLayer, resolveLayers, extract, init or a new stack, which change Forge's
            // vanilla layers or reach the host's placeholders. ADR-0051 89: locateStack, which finds one of the
            // stacks of the host's mirror by name, where the members here add and move layers as in the root.
            Map.entry("net/minecraftforge/client/gui/overlay/ForgeLayeredDraw", LAYERED_DRAW_MEMBERS),
            // Forge's patch reads the contents it shows from the event, which NeoForge's does not take back.
            Map.entry(
                    "net/minecraftforge/client/event/RenderNameTagEvent",
                    Set.of(
                            "BUS",
                            "getState",
                            "getEntityRenderer",
                            "getPoseStack",
                            "getNodeCollector",
                            "getCameraState",
                            "getContent",
                            "getScoreContent",
                            "getOriginalContent",
                            "getOriginalScore")),
            // ADR-0051 41: the versions; not getStatus or getTarget, which read the forge mod's file in Forge's
            // ModList.
            Map.entry(
                    "net/minecraftforge/versions/forge/ForgeVersion",
                    Set.of("MOD_ID", "getVersion", "getSpec", "getGroup")),
            Map.entry(
                    "net/minecraftforge/versions/mcp/MCPVersion",
                    Set.of("getMCVersion", "getMCPVersion", "getMCPandMCVersion")),
            Map.entry("net/minecraftforge/fml/javafmlmod/FMLModContainer", CONTAINER_MEMBERS),
            Map.entry("net/minecraftforge/forgespi/language/IModInfo", MOD_INFO_MEMBERS),
            Map.entry(
                    "net/minecraftforge/registries/ForgeRegistries",
                    Set.of(
                            "BLOCKS",
                            "FLUIDS",
                            "ITEMS",
                            "MOB_EFFECTS",
                            "SOUND_EVENTS",
                            "POTIONS",
                            "ENTITY_TYPES",
                            "BLOCK_ENTITY_TYPES",
                            "PARTICLE_TYPES",
                            "MENU_TYPES",
                            "RECIPE_TYPES",
                            "RECIPE_SERIALIZERS",
                            "ATTRIBUTES",
                            "STAT_TYPES",
                            "COMMAND_ARGUMENT_TYPES",
                            "VILLAGER_PROFESSIONS",
                            "POI_TYPES",
                            "MEMORY_MODULE_TYPES",
                            "SENSOR_TYPES",
                            "ACTIVITIES",
                            "WORLD_CARVERS",
                            "FEATURES",
                            "CHUNK_STATUS",
                            "BLOCK_STATE_PROVIDER_TYPES",
                            "FOLIAGE_PLACER_TYPES",
                            "TREE_DECORATOR_TYPES",
                            // ADR-0051 88: read through FluidTypesAdapter (ForgeMemberCalls), not this class's field.
                            "FLUID_TYPES",
                            // ADR-0051 103: read through ConditionsAdapter as NeoForge's condition codec registry.
                            "CONDITION_SERIALIZERS",
                            // ADR-0051 169: read through DataModifiersAdapter as NeoForge's registry.
                            "GLOBAL_LOOT_MODIFIER_SERIALIZERS")),
            // ADR-0051 169: answered by GameHooksAdapter.
            Map.entry(
                    "net/minecraftforge/event/ForgeEventFactory",
                    Set.of("firePlayerCraftingEvent", "blockGrowFeature")),
            Map.entry("net/minecraftforge/fluids/FluidUtil", Set.of("interactWithFluidHandler")),
            Map.entry("net/minecraftforge/common/crafting/conditions/ConditionCodec", Set.of("getContext")),
            Map.entry("net/minecraftforge/common/Tags", Set.of()),
            Map.entry("net/minecraftforge/common/Tags$EntityTypes", Set.of("TELEPORTING_NOT_SUPPORTED")),
            // ADR-0051 88: Forge's fluid types, read through FluidTypesAdapter as NeoForge's; ForgeMod itself does not
            // initialize.
            Map.entry(
                    "net/minecraftforge/common/ForgeMod",
                    Set.of("EMPTY_TYPE", "WATER_TYPE", "LAVA_TYPE", "MILK", "enableMilkFluid")),
            // ADR-0051 57: not NewRegistryEvent.create (Forge's registries) or the 26.3 builder (reloadable and world
            // registries the host does not hand to NeoForge).
            Map.entry("net/minecraftforge/registries/NewRegistryEvent", Set.of("BUS")),
            Map.entry(
                    "net/minecraftforge/registries/DataPackRegistryEvent$NewRegistry",
                    Set.of("BUS", "dataPackRegistry")),
            Map.entry(
                    "net/minecraftforge/registries/IForgeRegistry",
                    Set.of(
                            "getRegistryKey",
                            "getRegistryName",
                            "containsKey",
                            "containsValue",
                            "isEmpty",
                            "getValue",
                            "getKey",
                            "getDefaultKey",
                            "getResourceKey",
                            "getKeys",
                            "getValues",
                            "getEntries",
                            "getHolder",
                            // ADR-0051 77: adds to the game's registry.
                            "register",
                            "iterator",
                            "forEach",
                            "spliterator")),
            Map.entry(
                    "net/minecraftforge/network/ChannelBuilder",
                    Set.of(
                            "named",
                            "networkProtocolVersion",
                            "optional",
                            "acceptedVersions",
                            // ADR-0051 60: as acceptedVersions, each side's version test, which the host does not
                            // consult either.
                            "clientAcceptedVersions",
                            "serverAcceptedVersions",
                            "simpleChannel",
                            "eventNetworkChannel",
                            // ADR-0051 71: a payload channel, and one side's optional presence (a version test the
                            // host does not consult, as acceptedVersions).
                            "payloadChannel",
                            "optionalServer",
                            "optionalClient")),
            Map.entry("net/minecraftforge/network/Channel", Set.of("send", "reply", "isRemotePresent")),
            Map.entry(
                    "net/minecraftforge/network/SimpleChannel",
                    Set.of("messageBuilder", "build", "send", "reply", "isRemotePresent")),
            Map.entry(
                    "net/minecraftforge/network/EventNetworkChannel",
                    Set.of("addListener", "send", "reply", "isRemotePresent")),
            Map.entry(
                    "net/minecraftforge/network/SimpleChannel$MessageBuilder",
                    Set.of("encoder", "decoder", "codec", "consumerMainThread", "consumerNetworkThread", "add")),
            Map.entry(
                    "net/minecraftforge/network/PacketDistributor",
                    Set.of(
                            // ADR-0051 87: a mod's own target; its function sends the packet with the game's methods.
                            "<init>",
                            "PLAYER",
                            "SERVER",
                            "ALL",
                            "with",
                            "noArg",
                            // ADR-0051 71: the targets ForgeNetworkRules' redirects send through the game layer.
                            "TRACKING_ENTITY",
                            "TRACKING_ENTITY_AND_SELF",
                            "TRACKING_CHUNK",
                            "DIMENSION",
                            "NEAR",
                            "NMLIST")),
            // ADR-0051 71: a play message's vanilla packet; the login phase and Forge's own configuration tasks stay
            // out.
            Map.entry("net/minecraftforge/network/NetworkProtocol", Set.of("PLAY", "buildPacket")),
            // ADR-0051 101: any is Forge's protocol(null), whose messages Forge checks against the connection's own
            // phase; the host carries a payload channel's messages in play and configuration (decision 71).
            Map.entry("net/minecraftforge/network/payload/PayloadConnection", Set.of("play", "configuration", "any")),
            Map.entry(
                    "net/minecraftforge/network/payload/PayloadProtocol",
                    Set.of("play", "configuration", "flow", "clientbound", "serverbound", "bidirectional")),
            Map.entry(
                    "net/minecraftforge/network/payload/PayloadFlow",
                    Set.of(
                            "add",
                            "addMain",
                            "build",
                            "play",
                            "configuration",
                            "flow",
                            "clientbound",
                            "serverbound",
                            "bidirectional")),
            Map.entry(
                    "net/minecraftforge/event/network/CustomPayloadEvent",
                    Set.of("getChannel", "getPayload", "getSource")),
            Map.entry(
                    "net/minecraftforge/event/network/CustomPayloadEvent$Context",
                    Set.of(
                            "getSender",
                            "isClientSide",
                            "isServerSide",
                            "enqueueWork",
                            "setPacketHandled",
                            "getPacketHandled",
                            "getConnection")));

    /** Forge's event bus 7 API, which runs as Forge's own library and needs nothing of Forge's patches. */
    private static final String EVENT_BUS_API = "net/minecraftforge/eventbus/api/";

    /**
     * The event bus's event type (ADR-0051 64): a sealed interface without members whose only permitted subtypes are
     * the API's {@code InheritableEvent}, {@code MutableEvent} and {@code RecordEvent} (event bus {@code 7.0.1}, {@code
     * 7.0.5} and {@code 7.0.6}, javap). It is the erased bound of {@code EventBus.post} and {@code fire}, so a mod that
     * posts its own events names it in those descriptors. Nothing else of the event bus's internal package is allowed.
     */
    static final String EVENT_BUS_EVENT = "net/minecraftforge/eventbus/internal/Event";

    /**
     * Members of allowed classes that need Forge's loader state, which NeoForge's game does not have, and the bus of an
     * event interface whose other events are not passed on ({@code LevelEvent} has {@code Save}, {@code
     * CreateSpawnPosition} and {@code PotentialSpawns} too). For registration (F-N4): new registries and optional tag defaults (both need Forge's
     * registries), a {@code RegistryObject} made outside a {@code DeferredRegister} (filled by Forge's object holders,
     * which do not run), and the keys of registries only
     * Forge has, for which NeoForge sends no registry event.
     */
    private static final Set<String> MEMBERS = Set.of(
            "net/minecraftforge/event/level/LevelEvent.BUS",
            // ADR-0051 61: of the player interaction events only RightClickBlock is passed on.
            "net/minecraftforge/event/entity/player/PlayerInteractEvent.BUS",
            // Calls ReloadableServerResources.getConditionContext(), which only MinecraftForge's patches add.
            "net/minecraftforge/event/AddReloadListenerEvent.getConditionContext",
            "net/minecraftforge/registries/DeferredRegister.makeRegistry",
            "net/minecraftforge/registries/DeferredRegister.createOptionalTagKey",
            "net/minecraftforge/registries/DeferredRegister.addOptionalTagDefaults",
            "net/minecraftforge/registries/RegistryObject.create",
            "net/minecraftforge/registries/RegistryObject.createOptional",
            "net/minecraftforge/common/MinecraftForge.initialize",
            "net/minecraftforge/fml/loading/FMLPaths.setup",
            "net/minecraftforge/fml/loading/FMLPaths.loadAbsolutePaths",
            // Forge's network sends a server's configs to its clients, which the host does not do (F-N6).
            "net/minecraftforge/fml/config/ModConfig.acceptSyncedConfig",
            // Bus.MOD's group comes from FMLJavaModLoadingContext.get(), set only while Forge constructs the mod
            // (F-N6).
            "net/minecraftforge/fml/common/Mod$EventBusSubscriber$Bus.bus",
            "net/minecraftforge/registries/ForgeRegistries$Keys.ENTITY_DATA_SERIALIZERS",
            // ADR-0051 169: the loot and biome modifier codecs are read as NeoForge's (DataModifiersAdapter).
            "net/minecraftforge/registries/ForgeRegistries$Keys.STRUCTURE_MODIFIER_SERIALIZERS",
            // ADR-0051 72: FLUID_TYPES is read as NeoForge's key (ForgeFluidTypes), so it is not here.
            "net/minecraftforge/registries/ForgeRegistries$Keys.HOLDER_SET_TYPES",
            "net/minecraftforge/registries/ForgeRegistries$Keys.DISPLAY_CONTEXTS",
            "net/minecraftforge/registries/ForgeRegistries$Keys.INGREDIENT_SERIALIZERS",
            "net/minecraftforge/registries/ForgeRegistries$Keys.BIOME_MODIFIERS",
            "net/minecraftforge/registries/ForgeRegistries$Keys.STRUCTURE_MODIFIERS");

    private static final Pattern FORGE_CLASS = Pattern.compile("net/minecraftforge/[A-Za-z0-9_/$]+");

    private ForgeOnNeoForgeScope() {}

    /**
     * What {@code jar} uses beyond F-N2's Forge API: Forge classes and members (as {@code owner} or {@code
     * owner.member}), with the hint of ADR-0051 70 after Forge's launcher internals. Empty when the mod runs on NeoForge. Its Mixin
     * configurations and access transformer are not named: FML applies them, and the link check decides whether they
     * fit ({@code ForgeOnNeoForgeMixins}, {@code ForgeOnNeoForgeAccessTransformers}).
     *
     * @throws IOException when the jar or one of its classes cannot be read
     */
    public static List<String> unsupported(Path jar) throws IOException {
        return unsupported(jar, false);
    }

    /**
     * As {@link #unsupported(Path)}; on a server ({@code server}) Forge's client events are not named ({@link
     * #allowed(String, boolean)}).
     *
     * @throws IOException when the jar or one of its classes cannot be read
     */
    public static List<String> unsupported(Path jar, boolean server) throws IOException {
        Set<String> found = new TreeSet<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            // No file of the jar is a reason by itself. META-INF/coremods.json is not (ADR-0051 69): MinecraftForge
            // removed JS coremods and Nashorn in 61.0.8, and Forge 26.x's libraries hold no reader of the file, so real
            // Forge ignores it as well. A mod's META-INF/accesstransformer.cfg is not: NeoForge's FML reads it as a
            // NeoForge mod's, and the link check checks its lines (ForgeOnNeoForgeAccessTransformers). Forge's
            // jar-in-jar
            // file is not either: NeoForge's FML loads nested plain libraries itself, and ForgeOnNeoForgeJarInJar.scope
            // names a nested jar that is not one (ADR-0051 30).
            ForgeOnNeoForgeJarInJar.scope(file, found);
            Enumeration<JarEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.endsWith("module-info.class")) {
                    continue;
                }
                byte[] bytes;
                try (InputStream input = file.getInputStream(entry)) {
                    bytes = input.readAllBytes();
                }
                collect(bytes, found, server);
            }
        } catch (IllegalArgumentException e) {
            throw new IOException(jar.getFileName() + ": " + e, e);
        }
        return found.stream()
                .map(name -> launcherInternal(name) ? name + LAUNCHER_INTERNALS_HINT : name)
                .toList();
    }

    /**
     * Forge's launcher internals (ADR-0051 70), by simple class name under {@code net/minecraftforge/}: the legacy
     * loading plugin and injection data, the mods folder's transformer discoverer, and the mod and dependency locators.
     * A mod that uses them hooks into how MinecraftForge itself starts, which NeoForge's FML does not run.
     */
    private static final Set<String> LAUNCHER_INTERNALS = Set.of(
            "IFMLLoadingPlugin",
            "FMLInjectionData",
            "ModDirTransformerDiscoverer",
            "IModLocator",
            "IDependencyLocator");

    /** Forge's crash assistant, a launcher internal as {@link #LAUNCHER_INTERNALS}. */
    private static final String CRASH_ASSISTANT = "net/minecraftforge/fml/crash_assistant/";

    /** What a reason naming one of Forge's launcher internals ends with (ADR-0051 70). */
    static final String LAUNCHER_INTERNALS_HINT =
            " (Forge's launcher internals, out of scope for Forge on NeoForge in 3.0.0; use the mod's NeoForge build)";

    /** Whether {@code name} ({@code owner} or {@code owner.member}) is one of Forge's launcher internals. */
    private static boolean launcherInternal(String name) {
        if (!name.startsWith("net/minecraftforge/")) {
            return false;
        }
        if (name.startsWith(CRASH_ASSISTANT)) {
            return true;
        }
        int dot = name.indexOf('.');
        String owner = dot < 0 ? name : name.substring(0, dot);
        String simple = owner.substring(owner.lastIndexOf('/') + 1);
        int nested = simple.indexOf('$');
        return LAUNCHER_INTERNALS.contains(nested < 0 ? simple : simple.substring(0, nested));
    }

    /** Whether {@code jar}'s manifest names Mixin configurations ({@code MixinConfigs}). */
    static boolean hasMixinConfigs(Path jar) throws IOException {
        try (JarFile file = new JarFile(jar.toFile())) {
            Manifest manifest = file.getManifest();
            return manifest != null && manifest.getMainAttributes().getValue("MixinConfigs") != null;
        }
    }

    /** Adds what {@code classBytes} uses beyond F-N2's Forge API to {@code found}, as on a client. */
    static void collect(byte[] classBytes, Set<String> found) {
        collect(classBytes, found, false);
    }

    /**
     * Forge classes a mod may use only by calling the members {@link #ONLY_MEMBERS} lists (ADR-0051 63). Any other use
     * names the class: in a descriptor, signature or annotation (such as a Mixin's target), as a class constant, a cast,
     * a new instance, a superclass or interface, in a string (a reflective lookup or a Mixin's {@code targets}), or in
     * its dotted name.
     */
    static final Set<String> MEMBER_ONLY_CLASSES =
            Set.of("net/minecraftforge/client/ForgeHooksClient", RENDER_TOOLTIP_EVENT, FORGE_EVENT_FACTORY_CLIENT);

    /**
     * Whether {@code owner} is used only through {@link #MEMBER_ONLY_CLASSES}'s rule in this game: on a server, a client
     * event of that set is allowed as a whole, as Forge never posts it there ({@link #allowed(String, boolean)}).
     */
    private static boolean memberOnly(String owner, boolean server) {
        return MEMBER_ONLY_CLASSES.contains(owner) && !(server && owner.startsWith(CLIENT_EVENTS));
    }

    /** Adds what {@code classBytes} uses beyond F-N2's Forge API to {@code found}; on a server as {@link #allowed(String, boolean)}. */
    static void collect(byte[] classBytes, Set<String> found, boolean server) {
        ClassModel model = ClassFile.of().parse(classBytes);
        // ADR-0051 74: a class named only in stack map frames is widened to Object by the host as the class loads.
        Set<String> frameOnly = dev.plexusmodloader.compat.bridge.ForgeFrameOnlyTypes.frameOnly(classBytes);
        Set<String> mixinOnly = mixinAnnotationOnly(model);
        for (PoolEntry entry : model.constantPool()) {
            if (entry instanceof Utf8Entry utf8) {
                String text = utf8.stringValue();
                if (frameOnly.contains(text)) {
                    continue;
                }
                Matcher matcher = FORGE_CLASS.matcher(text);
                while (matcher.find()) {
                    String owner = matcher.group();
                    if (memberOnly(owner, server)) {
                        // The bare name is a class entry's, checked below; any other text naming it is another use.
                        if (!text.equals(owner) && !callSiteMixinTargetOnly(model, owner)) {
                            found.add(owner);
                        }
                    } else if (!allowed(owner, server)
                            && !mixinOnly.contains(owner)
                            && !callSiteMixinTargetOnly(model, owner)) {
                        found.add(owner);
                    }
                }
                for (String owner : MEMBER_ONLY_CLASSES) {
                    if (memberOnly(owner, server) && text.contains(owner.replace('/', '.'))) {
                        found.add(owner);
                    }
                }
            } else if (entry instanceof StringEntry string && memberOnly(string.stringValue(), server)) {
                found.add(string.stringValue());
            } else if (entry instanceof MemberRefEntry member) {
                String owner = member.owner().asInternalName();
                String reference = owner + "." + member.name().stringValue();
                // On a server a class of SERVER_CLASSES behaves as on MinecraftForge's, all its members too, and so
                // does a client event of MEMBER_ONLY_CLASSES (Forge never posts it there).
                boolean wholeOnServer = SERVER_CLASSES.contains(owner)
                        || (MEMBER_ONLY_CLASSES.contains(owner) && !memberOnly(owner, true));
                Set<String> only = server && wholeOnServer ? null : ONLY_MEMBERS.get(owner);
                if (MEMBERS.contains(reference)
                        || (only != null && !only.contains(member.name().stringValue()))) {
                    found.add(reference);
                }
            }
        }
        for (String owner : MEMBER_ONLY_CLASSES) {
            if (memberOnly(owner, server)
                    && (usesClassEntry(model, owner) || namedInAnnotation(model, owner))
                    && !callSiteMixinTargetOnly(model, owner)) {
                found.add(owner);
            }
        }
        // ADR-0051 66: on a client nothing reads a Forge item's own client extensions.
        if (!server
                && model.interfaces().stream()
                        .anyMatch(type -> type.asInternalName().equals(ITEM_EXTENSIONS))) {
            found.add(ITEM_EXTENSIONS);
        }
    }

    /**
     * Forge classes a mixin class may name in its Mixin annotations only (ADR-0051 106): Forge's own registration,
     * which never runs next to NeoForge. The rule {@code STAND_IN} moves such a mixin to a stand-in, and the link check
     * names it when no rule moved it ({@code ForgeOnNeoForgeMixins}, the classes and methods Forge on NeoForge never
     * runs), so the name alone is no reason. Any other use, such as a call, a cast or a handler's parameter type, still is.
     * Forge's {@code ForgeRegistry} joins them for its {@code add} (ADR-0051 140).
     */
    static final Set<String> MIXIN_ANNOTATION_CLASSES = Set.of(
            "net/minecraftforge/registries/GameData",
            "net/minecraftforge/registries/ObjectHolderRegistry",
            "net/minecraftforge/registries/ForgeRegistry");

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";

    /**
     * The classes of {@link #MIXIN_ANNOTATION_CLASSES} that {@code model}, a mixin class, names only in annotations:
     * not in a field's or method's type, a string constant or a class entry, and not as a member's owner. Empty for a
     * class that is not a mixin.
     */
    private static Set<String> mixinAnnotationOnly(ClassModel model) {
        if (annotations(model).stream()
                .noneMatch(annotation -> annotation.className().stringValue().equals(MIXIN))) {
            return Set.of();
        }
        Set<String> only = new HashSet<>();
        for (String owner : MIXIN_ANNOTATION_CLASSES) {
            String type = "L" + owner + ";";
            boolean inTypes = model.fields().stream()
                            .anyMatch(field -> field.fieldType().stringValue().contains(type))
                    || model.methods().stream()
                            .anyMatch(
                                    method -> method.methodType().stringValue().contains(type));
            boolean otherwise = false;
            for (PoolEntry entry : model.constantPool()) {
                if ((entry instanceof StringEntry string
                                && (string.stringValue().contains(owner)
                                        || string.stringValue().contains(owner.replace('/', '.'))))
                        || (entry instanceof MemberRefEntry member
                                && member.owner().asInternalName().equals(owner))) {
                    otherwise = true;
                }
            }
            if (!inTypes && !otherwise && !usesClassEntry(model, owner)) {
                only.add(owner);
            }
        }
        return only;
    }

    /**
     * Whether an annotation of {@code model}, its fields or methods has a string value naming {@code owner} in either
     * form, such as a Mixin's {@code targets}. A string in slash form can share its pool entry with the class entry of
     * an allowed call, so the pool alone does not show it.
     */
    private static boolean namedInAnnotation(ClassModel model, String owner) {
        List<Annotation> annotations = new ArrayList<>(annotations(model));
        model.fields().forEach(field -> annotations.addAll(annotations(field)));
        model.methods().forEach(method -> annotations.addAll(annotations(method)));
        String dotted = owner.replace('/', '.');
        return annotations.stream().anyMatch(annotation -> names(annotation, owner, dotted));
    }

    private static List<Annotation> annotations(AttributedElement element) {
        List<Annotation> annotations = new ArrayList<>();
        element.findAttribute(Attributes.runtimeVisibleAnnotations())
                .ifPresent(attribute -> annotations.addAll(attribute.annotations()));
        element.findAttribute(Attributes.runtimeInvisibleAnnotations())
                .ifPresent(attribute -> annotations.addAll(attribute.annotations()));
        return annotations;
    }

    private static boolean names(Annotation annotation, String owner, String dotted) {
        return annotation.elements().stream().anyMatch(element -> names(element.value(), owner, dotted));
    }

    private static boolean names(AnnotationValue value, String owner, String dotted) {
        return switch (value) {
            case AnnotationValue.OfString string ->
                string.stringValue().contains(owner) || string.stringValue().contains(dotted);
            case AnnotationValue.OfArray array -> array.values().stream().anyMatch(item -> names(item, owner, dotted));
            case AnnotationValue.OfAnnotation nested -> names(nested.annotation(), owner, dotted);
            default -> false;
        };
    }

    /**
     * Whether {@code model} uses the class entry of {@code owner} other than as the owner of a member reference: as its
     * superclass or an interface, in a class constant, cast, type check or new instance or array, or as a bootstrap
     * method argument.
     */
    private static boolean usesClassEntry(ClassModel model, String owner) {
        if (model.superclass().map(type -> type.asInternalName().equals(owner)).orElse(false)
                || model.interfaces().stream()
                        .anyMatch(type -> type.asInternalName().equals(owner))) {
            return true;
        }
        for (MethodModel method : model.methods()) {
            Optional<CodeModel> code = method.code();
            if (code.isPresent()
                    && code.get().elementStream().anyMatch(element -> switch (element) {
                        case ConstantInstruction.LoadConstantInstruction load ->
                            load.constantEntry() instanceof ClassEntry type
                                    && type.asInternalName().equals(owner);
                        case TypeCheckInstruction check ->
                            check.type().asInternalName().equals(owner);
                        case NewObjectInstruction create ->
                            create.className().asInternalName().equals(owner);
                        case NewReferenceArrayInstruction array ->
                            array.componentType().asInternalName().equals(owner);
                        default -> false;
                    })) {
                return true;
            }
        }
        return model.findAttribute(Attributes.bootstrapMethods())
                .map(attribute -> attribute.bootstrapMethods().stream()
                        .flatMap(bootstrap -> bootstrap.arguments().stream())
                        .anyMatch(argument -> argument instanceof ClassEntry type
                                && type.asInternalName().equals(owner)))
                .orElse(false);
    }

    /**
     * Classes of Forge's own library that a mixin class may name as its {@code @Mixin} target and nowhere else (ADR-0051
     * 133): a {@code CALL_SITE} rule of the host moves such a mixin to the game's class that calls the library method.
     * The link check ({@code ForgeOnNeoForgeMixins}) reads the mixin as the rules leave it and reports a target that is not
     * in the game, so a mixin no rule moved is still a reason.
     */
    static final Set<String> CALL_SITE_MIXIN_TARGETS = Set.of(
            "net/minecraftforge/client/gui/overlay/ForgeLayerInstance",
            // ADR-0051 161: its drawScreen on 26.1 to 26.1.2; calls of its members stay with MEMBER_ONLY_CLASSES.
            "net/minecraftforge/client/ForgeHooksClient");

    private static final String MIXIN_DESCRIPTOR = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String PSEUDO_DESCRIPTOR = "Lorg/spongepowered/asm/mixin/Pseudo;";

    /**
     * Whether {@code model} names {@code owner}, one of {@link #CALL_SITE_MIXIN_TARGETS}, only as a class in the {@code
     * value} of its {@code @Mixin}, without {@code @Pseudo}: no other text of its constant pool names the class (as a class entry, a descriptor, a
     * signature or a string does), no field or member reference has the class as its type, and no other annotation of
     * the class, its fields or methods names it.
     */
    private static boolean callSiteMixinTargetOnly(ClassModel model, String owner) {
        if (!CALL_SITE_MIXIN_TARGETS.contains(owner)) {
            return false;
        }
        String type = "L" + owner + ";";
        String dotted = owner.replace('/', '.');
        boolean mixinTarget = false;
        for (Annotation annotation : annotations(model)) {
            if (annotation.className().equalsString(PSEUDO_DESCRIPTOR)) {
                // The link check does not report a missing target of a @Pseudo mixin, which then does nothing.
                return false;
            }
            boolean mixin = annotation.className().equalsString(MIXIN_DESCRIPTOR);
            for (AnnotationElement element : annotation.elements()) {
                boolean names = namesClass(element.value(), type);
                if (names && !(mixin && element.name().equalsString("value"))) {
                    return false;
                }
                mixinTarget |= names;
            }
        }
        if (!mixinTarget) {
            return false;
        }
        for (PoolEntry entry : model.constantPool()) {
            if (entry instanceof Utf8Entry utf8) {
                String text = utf8.stringValue();
                if (!text.equals(type) && (text.contains(owner) || text.contains(dotted))) {
                    return false;
                }
            } else if (entry instanceof MemberRefEntry member && member.type().equalsString(type)) {
                return false;
            }
        }
        if (model.fields().stream().anyMatch(field -> field.fieldType().equalsString(type))) {
            return false;
        }
        List<Annotation> members = new ArrayList<>();
        model.fields().forEach(field -> members.addAll(annotations(field)));
        model.methods().forEach(method -> members.addAll(annotations(method)));
        return members.stream()
                .flatMap(annotation -> annotation.elements().stream())
                .noneMatch(element -> namesClass(element.value(), type));
    }

    /** Whether {@code value} is, or has among its items or nested annotations, the class of descriptor {@code type}. */
    private static boolean namesClass(AnnotationValue value, String type) {
        return switch (value) {
            case AnnotationValue.OfClass named -> named.className().equalsString(type);
            case AnnotationValue.OfArray array -> array.values().stream().anyMatch(item -> namesClass(item, type));
            case AnnotationValue.OfAnnotation nested ->
                nested.annotation().elements().stream().anyMatch(element -> namesClass(element.value(), type));
            default -> false;
        };
    }

    /** Whether a Forge mod handed to NeoForge may name {@code forgeClass} (an internal name). */
    public static boolean allowed(String forgeClass) {
        return CLASSES.contains(forgeClass)
                // ADR-0051 72, 78: renamed to NeoForge's class as the mod loads; the link check reads the renamed
                // class.
                || dev.plexusmodloader.compat.bridge.ForgeClassRenames.CLASSES.containsKey(forgeClass)
                || forgeClass.startsWith(EVENT_BUS_API)
                || forgeClass.equals(EVENT_BUS_EVENT);
    }

    /** Forge's client events ({@code net.minecraftforge.client.event}), none of which Forge posts on a server. */
    static final String CLIENT_EVENTS = "net/minecraftforge/client/event/";

    /**
     * Forge's client item extensions (ADR-0051 39): Forge's {@code IClientItemExtensions} names client classes in its
     * methods, so on a server it fails to link, under MinecraftForge as here (both run Forge's own class from its {@code
     * universal} jar on a game without client classes), and a mod uses it on a client only. On a client a mod may look
     * them up and read their font, answered from NeoForge's (ADR-0051 66, {@link #ITEM_EXTENSIONS}); their other
     * members, and a class implementing them, stay named there.
     */
    static final Set<String> SERVER_CLASSES = Set.of(
            // ADR-0051 101: Forge's client event factory names client classes, so a mod calls it from client classes
            // only; on a server it behaves as on MinecraftForge's.
            FORGE_EVENT_FACTORY_CLIENT,
            "net/minecraftforge/client/extensions/common/IClientItemExtensions",
            "net/minecraftforge/client/extensions/common/IClientItemExtensions$FontContext",
            // ADR-0051 42: Forge's GUI layers and client command handler, which behave on a server as on
            // MinecraftForge's.
            "net/minecraftforge/client/gui/overlay/ForgeLayer",
            "net/minecraftforge/client/gui/overlay/ForgeLayeredDraw",
            "net/minecraftforge/client/ClientCommandHandler",
            "net/minecraftforge/client/ClientCommandSourceStack");

    /**
     * As {@link #allowed(String)}, and on a server ({@code server}) also Forge's client events (ADR-0051 33): Forge
     * never posts them on a dedicated server, so a listener of one never runs there under MinecraftForge either. On a
     * client they stay named until the host passes them on. On a server also {@link #SERVER_CLASSES}.
     */
    static boolean allowed(String forgeClass, boolean server) {
        return allowed(forgeClass)
                || (server
                        && ((forgeClass.startsWith(CLIENT_EVENTS) && !forgeClass.contains("Factory"))
                                || SERVER_CLASSES.contains(forgeClass)));
    }

    /** {@code jars} split by {@link #unsupported}. */
    public record Split(List<Path> runnable, List<Left> leftOut) {
        public Split {
            runnable = List.copyOf(runnable);
            leftOut = List.copyOf(leftOut);
        }

        /** This split with those of {@code reasons}' jars that were runnable left out with their reasons. */
        public Split without(Map<Path, List<String>> reasons) {
            List<Path> kept = new ArrayList<>();
            List<Left> left = new ArrayList<>(leftOut);
            for (Path jar : runnable) {
                List<String> why = reasons.get(jar);
                if (why != null) {
                    left.add(new Left(jar, why));
                } else {
                    kept.add(jar);
                }
            }
            return new Split(kept, left);
        }

        /** This split with those of {@code declined} that were runnable left out with {@code reason}. */
        public Split without(List<Path> declined, String reason) {
            List<Path> kept = new ArrayList<>();
            List<Left> left = new ArrayList<>(leftOut);
            for (Path jar : runnable) {
                if (declined.contains(jar)) {
                    left.add(new Left(jar, List.of(reason)));
                } else {
                    kept.add(jar);
                }
            }
            return new Split(kept, left);
        }
    }

    /** A Forge mod jar that does not run on NeoForge, with what it uses beyond F-N2's Forge API. */
    public record Left(Path jar, List<String> unsupported) {
        public Left {
            unsupported = List.copyOf(unsupported);
        }
    }

    /**
     * The Minecraft versions F-N2 was run on. Elsewhere every Forge mod is left out: the host's reader and language
     * loader use FML internals checked against FML 11 of NeoForge 26.2 only.
     */
    static final Set<String> VERIFIED_MINECRAFT = Set.of("26.1", "26.1.1", "26.1.2", "26.2", "26.3");

    /** Whether Forge on NeoForge is checked on {@code gameVersion}, which is where it is on without a setting. */
    public static boolean runsOn(String gameVersion) {
        return gameVersion != null && VERIFIED_MINECRAFT.contains(gameVersion);
    }

    /**
     * What a Forge mod with Mixin configurations is left out with when Fabric or Quilt mods share NeoForge's Mixin
     * (ADR-0026 30), which Forge mods' configurations have not been run with.
     */
    public static final String SHARED_MIXIN =
            "MixinConfigs (with Fabric or Quilt mods, whose Mixin NeoForge's mods share)";

    /** What a jar the NeoForge host declined after reading its {@code mods.toml} is reported with. */
    public static final String DECLINED_BY_HOST =
            "META-INF/mods.toml rejected by NeoForge (see earlier PLEXUS-COMPAT-229)";

    /**
     * Splits {@code jars} into those that run on NeoForge for Minecraft {@code gameVersion} and those left out; a jar
     * that cannot be read is left out, and on a version F-N2 was not run on ({@link #VERIFIED_MINECRAFT}) every jar is,
     * with {@code minecraft <version>}. With {@code sharedMixin} (Fabric or Quilt mods in the game), a jar whose manifest
     * names Mixin configurations is left out with {@link #SHARED_MIXIN}.
     */
    public static Split split(List<Path> jars, String gameVersion, boolean sharedMixin) {
        return split(jars, gameVersion, sharedMixin, false);
    }

    /** As {@link #split(List, String, boolean)}, on a server when {@code server} ({@link #unsupported(Path, boolean)}). */
    public static Split split(List<Path> jars, String gameVersion, boolean sharedMixin, boolean server) {
        List<Path> runnable = new ArrayList<>();
        List<Left> leftOut = new ArrayList<>();
        if (!VERIFIED_MINECRAFT.contains(gameVersion)) {
            jars.forEach(jar -> leftOut.add(new Left(jar, List.of("minecraft " + gameVersion))));
            return new Split(runnable, leftOut);
        }
        for (Path jar : jars) {
            try {
                List<String> unsupported = new ArrayList<>(unsupported(jar, server));
                if (sharedMixin && hasMixinConfigs(jar)) {
                    unsupported.add(SHARED_MIXIN);
                }
                if (unsupported.isEmpty()) {
                    runnable.add(jar);
                } else {
                    leftOut.add(new Left(jar, unsupported));
                }
            } catch (IOException e) {
                leftOut.add(new Left(jar, List.of(e.toString())));
            }
        }
        return new Split(runnable, leftOut);
    }
}
