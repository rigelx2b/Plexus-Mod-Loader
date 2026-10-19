package dev.voidmodloader.game.version.v26_2;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.system.SystemLookup;
import dev.voidmodloader.game.version.EventPublisher;
import dev.voidmodloader.game.version.GameLaunchTarget;
import dev.voidmodloader.game.version.GameVersionAdapter;
import dev.voidmodloader.internal.transform.HeadHookResult;
import dev.voidmodloader.internal.transform.InjectStaticCallAtHead;
import dev.voidmodloader.internal.transform.InvokeHookAtHead;
import dev.voidmodloader.internal.transform.InvokeHookBeforeReturn;
import dev.voidmodloader.internal.transform.MethodTarget;
import dev.voidmodloader.internal.transform.MethodTransformAction;
import dev.voidmodloader.internal.transform.ReplaceConstantReturnWithStaticCall;
import dev.voidmodloader.internal.transform.TransformFailurePolicy;
import dev.voidmodloader.internal.transform.TransformRuleDefinition;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Adapter for Minecraft: Java Edition 26.2 (Java 25, unobfuscated release, ADR-0001). The class and
 * method names below were verified with {@code javap} against the 26.2 client jar
 * (SHA-1 {@code 2dc72797acbc1b63fc16a11c4ac393605f453754}).
 */
public final class Minecraft26_2Adapter implements GameVersionAdapter {

    static final String GAME_VERSION = "26.2";
    private static final String HOOKS = "dev/voidmodloader/game/version/v26_2/Minecraft26_2Hooks";
    private static final String GAME_HOOKS = "dev/voidmodloader/game/layer/v26_2/GameHooks";
    private static final String CLIENT_HOOKS = "dev/voidmodloader/game/layer/v26_2/client/ClientHooks";
    private static final Set<GameSide> ALL_SIDES = EnumSet.allOf(GameSide.class);
    private static final Set<GameSide> CLIENT_ONLY = EnumSet.of(GameSide.CLIENT);

    @Override
    public String adapterId() {
        return "minecraft-" + GAME_VERSION;
    }

    @Override
    public String gameVersion() {
        return GAME_VERSION;
    }

    @Override
    public String mainClass(GameLaunchTarget target) {
        return switch (target) {
            case CLIENT -> "net.minecraft.client.main.Main";
            case DEDICATED_SERVER -> "net.minecraft.server.Main";
            // Mojang's headless GameTest runner; ships in the server jar (verified with javap).
            case GAME_TEST_SERVER -> "net.minecraft.gametest.Main";
        };
    }

    /**
     * Routes the game's mod brand to the {@code vml:game_brand} system. Vanilla returns
     * {@code "vanilla"}; any other brand makes Minecraft report itself as modded (window title,
     * crash reports, server brand). Both rules are optional features, so a mismatch disables the
     * rule instead of stopping the launch.
     */
    @Override
    public void bindSystems(SystemLookup systems) {
        Minecraft26_2Hooks.bind(systems);
    }

    @Override
    public void bindEvents(EventPublisher events) {
        Minecraft26_2Hooks.bindEvents(events);
    }

    @Override
    public Optional<String> gameLayerClass() {
        return Optional.of("dev.voidmodloader.game.layer.v26_2.GameLayer26_2");
    }

    @Override
    public List<TransformRuleDefinition> builtInTransformRules() {
        List<TransformRuleDefinition> rules = new ArrayList<>(brandAndServerRules());
        rules.addAll(nativeApiRules());
        return List.copyOf(rules);
    }

    /**
     * Rules that connect the Native API game layer (ADR-0010). Every target was checked with
     * {@code javap} against the 26.2 client jar; the hook parameter lists in {@code GameHooks} and
     * {@code ClientHooks} mirror them. All are required features, so a mismatch stops the launch.
     */
    private static List<TransformRuleDefinition> nativeApiRules() {
        return List.of(
                rule(
                        "vml:content_registration",
                        ALL_SIDES,
                        "net/minecraft/core/registries/BuiltInRegistries",
                        "freeze",
                        "()V",
                        new InvokeHookAtHead(GAME_HOOKS, "beforeRegistriesFreeze", HeadHookResult.CONTINUE)),
                rule(
                        "vml:mod_resource_packs",
                        ALL_SIDES,
                        "net/minecraft/server/packs/repository/BuiltInPackSource",
                        "loadPacks",
                        "(Ljava/util/function/Consumer;)V",
                        new InvokeHookAtHead(GAME_HOOKS, "onLoadPacks", HeadHookResult.CONTINUE)),
                rule(
                        "vml:commands",
                        ALL_SIDES,
                        "net/minecraft/commands/Commands",
                        "<init>",
                        "(Lnet/minecraft/commands/Commands$CommandSelection;Lnet/minecraft/commands/CommandBuildContext;)V",
                        new InvokeHookBeforeReturn(GAME_HOOKS, "onCommandsCreated")),
                rule(
                        "vml:payload_codecs",
                        ALL_SIDES,
                        "net/minecraft/network/protocol/common/custom/CustomPacketPayload",
                        "codec",
                        "(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload$FallbackProvider;"
                                + "Ljava/util/List;)Lnet/minecraft/network/codec/StreamCodec;",
                        new InvokeHookAtHead(GAME_HOOKS, "onPayloadCodec", HeadHookResult.RETURN_IF_NON_NULL)),
                rule(
                        "vml:server_payloads",
                        ALL_SIDES,
                        "net/minecraft/server/network/ServerGamePacketListenerImpl",
                        "handleCustomPayload",
                        "(Lnet/minecraft/network/protocol/common/ServerboundCustomPayloadPacket;)V",
                        new InvokeHookAtHead(GAME_HOOKS, "onServerPayload", HeadHookResult.CANCEL_IF_TRUE)),
                rule(
                        "vml:configuration_tasks",
                        ALL_SIDES,
                        "net/minecraft/server/network/ServerConfigurationPacketListenerImpl",
                        "addOptionalTasks",
                        "()V",
                        new InvokeHookAtHead(GAME_HOOKS, "onAddConfigurationTasks", HeadHookResult.CONTINUE)),
                rule(
                        "vml:configuration_payloads",
                        ALL_SIDES,
                        "net/minecraft/server/network/ServerCommonPacketListenerImpl",
                        "handleCustomPayload",
                        "(Lnet/minecraft/network/protocol/common/ServerboundCustomPayloadPacket;)V",
                        new InvokeHookAtHead(GAME_HOOKS, "onCommonPayload", HeadHookResult.CANCEL_IF_TRUE)),
                rule(
                        "vml:client_configuration_payloads",
                        CLIENT_ONLY,
                        "net/minecraft/client/multiplayer/ClientConfigurationPacketListenerImpl",
                        "handleCustomPayload",
                        "(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V",
                        new InvokeHookAtHead(CLIENT_HOOKS, "onConfigurationPayload", HeadHookResult.CANCEL_IF_TRUE)),
                rule(
                        "vml:player_joined",
                        ALL_SIDES,
                        "net/minecraft/server/players/PlayerList",
                        "placeNewPlayer",
                        "(Lnet/minecraft/network/Connection;Lnet/minecraft/server/level/ServerPlayer;"
                                + "Lnet/minecraft/server/network/CommonListenerCookie;)V",
                        new InvokeHookBeforeReturn(GAME_HOOKS, "onPlayerJoined")),
                rule(
                        "vml:player_leaving",
                        ALL_SIDES,
                        "net/minecraft/server/players/PlayerList",
                        "remove",
                        "(Lnet/minecraft/server/level/ServerPlayer;)V",
                        new InvokeHookAtHead(GAME_HOOKS, "onPlayerLeaving", HeadHookResult.CONTINUE)),
                rule(
                        "vml:block_break_capture",
                        ALL_SIDES,
                        "net/minecraft/world/level/block/Block",
                        "playerWillDestroy",
                        "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
                                + "Lnet/minecraft/world/level/block/state/BlockState;"
                                + "Lnet/minecraft/world/entity/player/Player;)"
                                + "Lnet/minecraft/world/level/block/state/BlockState;",
                        new InvokeHookAtHead(GAME_HOOKS, "onPlayerWillDestroy", HeadHookResult.CONTINUE)),
                rule(
                        "vml:block_broken",
                        ALL_SIDES,
                        "net/minecraft/server/level/ServerPlayerGameMode",
                        "destroyBlock",
                        "(Lnet/minecraft/core/BlockPos;)Z",
                        new InvokeHookBeforeReturn(GAME_HOOKS, "onDestroyBlockReturn")),
                rule(
                        "vml:level_tick",
                        ALL_SIDES,
                        "net/minecraft/server/level/ServerLevel",
                        "tick",
                        "(Ljava/util/function/BooleanSupplier;)V",
                        new InvokeHookAtHead(GAME_HOOKS, "onLevelTick", HeadHookResult.CONTINUE)),
                rule(
                        "vml:entity_attributes",
                        ALL_SIDES,
                        "net/minecraft/world/entity/ai/attributes/DefaultAttributes",
                        "getSupplier",
                        "(Lnet/minecraft/world/entity/EntityType;)Lnet/minecraft/world/entity/ai/attributes/AttributeSupplier;",
                        new InvokeHookAtHead(GAME_HOOKS, "onGetAttributes", HeadHookResult.RETURN_IF_NON_NULL)),
                rule(
                        "vml:entity_has_attributes",
                        ALL_SIDES,
                        "net/minecraft/world/entity/ai/attributes/DefaultAttributes",
                        "hasSupplier",
                        "(Lnet/minecraft/world/entity/EntityType;)Z",
                        new InvokeHookAtHead(GAME_HOOKS, "onHasAttributes", HeadHookResult.RETURN_IF_NON_NULL)),
                rule(
                        "vml:entity_damage",
                        ALL_SIDES,
                        "net/minecraft/world/entity/LivingEntity",
                        "hurtServer",
                        "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
                        new InvokeHookAtHead(GAME_HOOKS, "onHurtServer", HeadHookResult.RETURN_IF_NON_NULL)),
                rule(
                        "vml:entity_death",
                        ALL_SIDES,
                        "net/minecraft/world/entity/LivingEntity",
                        "die",
                        "(Lnet/minecraft/world/damagesource/DamageSource;)V",
                        new InvokeHookAtHead(GAME_HOOKS, "onDie", HeadHookResult.CONTINUE)),
                rule(
                        "vml:client_entity_renderers",
                        CLIENT_ONLY,
                        "net/minecraft/client/renderer/entity/EntityRenderers",
                        "createEntityRenderers",
                        "(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)Ljava/util/Map;",
                        new InvokeHookBeforeReturn(CLIENT_HOOKS, "onCreateEntityRenderers")),
                rule(
                        "vml:chunk_loaded",
                        ALL_SIDES,
                        "net/minecraft/world/level/chunk/LevelChunk",
                        "registerAllBlockEntitiesAfterLevelLoad",
                        "()V",
                        new InvokeHookAtHead(GAME_HOOKS, "onChunkLoaded", HeadHookResult.CONTINUE)),
                rule(
                        "vml:chunk_unloaded",
                        ALL_SIDES,
                        "net/minecraft/server/level/ServerLevel",
                        "unload",
                        "(Lnet/minecraft/world/level/chunk/LevelChunk;)V",
                        new InvokeHookAtHead(GAME_HOOKS, "onChunkUnloaded", HeadHookResult.CONTINUE)),
                rule(
                        "vml:server_reload_listeners",
                        ALL_SIDES,
                        "net/minecraft/server/ReloadableServerResources",
                        "listeners",
                        "()Ljava/util/List;",
                        new InvokeHookBeforeReturn(GAME_HOOKS, "onServerReloadListeners")),
                rule(
                        "vml:entity_data_save",
                        ALL_SIDES,
                        "net/minecraft/world/entity/Entity",
                        "saveWithoutId",
                        "(Lnet/minecraft/world/level/storage/ValueOutput;)V",
                        new InvokeHookBeforeReturn(GAME_HOOKS, "onEntitySaved")),
                rule(
                        "vml:entity_data_load",
                        ALL_SIDES,
                        "net/minecraft/world/entity/Entity",
                        "load",
                        "(Lnet/minecraft/world/level/storage/ValueInput;)V",
                        new InvokeHookBeforeReturn(GAME_HOOKS, "onEntityLoaded")),
                rule(
                        "vml:player_respawn_data",
                        ALL_SIDES,
                        "net/minecraft/server/level/ServerPlayer",
                        "restoreFrom",
                        "(Lnet/minecraft/server/level/ServerPlayer;Z)V",
                        new InvokeHookBeforeReturn(GAME_HOOKS, "onPlayerRestored")),
                rule(
                        "vml:entity_tracking_data",
                        ALL_SIDES,
                        "net/minecraft/server/level/ServerEntity",
                        "addPairing",
                        "(Lnet/minecraft/server/level/ServerPlayer;)V",
                        new InvokeHookBeforeReturn(GAME_HOOKS, "onStartTracking")),
                rule(
                        "vml:login_check",
                        ALL_SIDES,
                        "net/minecraft/server/players/PlayerList",
                        "canPlayerLogin",
                        "(Ljava/net/SocketAddress;Lnet/minecraft/server/players/NameAndId;)Lnet/minecraft/network/chat/Component;",
                        new InvokeHookAtHead(GAME_HOOKS, "onCanPlayerLogin", HeadHookResult.RETURN_IF_NON_NULL)),
                rule(
                        "vml:worldgen_features",
                        ALL_SIDES,
                        "net/minecraft/server/MinecraftServer",
                        "createLevels",
                        "()V",
                        new InvokeHookAtHead(GAME_HOOKS, "onCreateLevels", HeadHookResult.CONTINUE)),
                rule(
                        "vml:mod_dimension_stability",
                        ALL_SIDES,
                        "net/minecraft/world/level/levelgen/WorldDimensions",
                        "checkStability",
                        "(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/world/level/dimension/LevelStem;)"
                                + "Lcom/mojang/serialization/Lifecycle;",
                        new InvokeHookAtHead(
                                GAME_HOOKS, "onCheckDimensionStability", HeadHookResult.RETURN_IF_NON_NULL)),
                rule(
                        "vml:creative_tabs",
                        ALL_SIDES,
                        "net/minecraft/world/item/CreativeModeTab",
                        "buildContents",
                        "(Lnet/minecraft/world/item/CreativeModeTab$ItemDisplayParameters;)V",
                        new InvokeHookBeforeReturn(GAME_HOOKS, "onCreativeTabBuilt")),
                rule(
                        "vml:client_key_bindings",
                        CLIENT_ONLY,
                        "net/minecraft/client/Options",
                        "load",
                        "()V",
                        new InvokeHookAtHead(CLIENT_HOOKS, "onOptionsLoad", HeadHookResult.CONTINUE)),
                rule(
                        "vml:client_tick",
                        CLIENT_ONLY,
                        "net/minecraft/client/Minecraft",
                        "tick",
                        "()V",
                        new InvokeHookBeforeReturn(CLIENT_HOOKS, "onClientTick")),
                rule(
                        "vml:client_hud",
                        CLIENT_ONLY,
                        "net/minecraft/client/gui/Hud",
                        "extractRenderState",
                        "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
                        new InvokeHookBeforeReturn(CLIENT_HOOKS, "onHudRendered")),
                rule(
                        "vml:client_payloads",
                        CLIENT_ONLY,
                        "net/minecraft/client/multiplayer/ClientPacketListener",
                        "handleCustomPayload",
                        "(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V",
                        new InvokeHookAtHead(CLIENT_HOOKS, "onClientPayload", HeadHookResult.CANCEL_IF_TRUE)),
                rule(
                        "vml:client_particle_providers",
                        CLIENT_ONLY,
                        "net/minecraft/client/particle/ParticleResources",
                        "registerProviders",
                        "()V",
                        new InvokeHookBeforeReturn(CLIENT_HOOKS, "onRegisterParticleProviders")),
                rule(
                        "vml:client_block_entity_renderers",
                        CLIENT_ONLY,
                        "net/minecraft/client/renderer/blockentity/BlockEntityRenderers",
                        "createEntityRenderers",
                        "(Lnet/minecraft/client/renderer/blockentity/BlockEntityRendererProvider$Context;)Ljava/util/Map;",
                        new InvokeHookBeforeReturn(CLIENT_HOOKS, "onCreateBlockEntityRenderers")),
                rule(
                        "vml:client_world_painters",
                        CLIENT_ONLY,
                        "net/minecraft/client/renderer/LevelRenderer",
                        "submitFeatures",
                        "(Lnet/minecraft/client/renderer/state/level/LevelRenderState;"
                                + "Lnet/minecraft/client/renderer/SubmitNodeCollector;Z)V",
                        new InvokeHookAtHead(CLIENT_HOOKS, "onSubmitWorldFeatures", HeadHookResult.CONTINUE)),
                rule(
                        "vml:client_fov",
                        CLIENT_ONLY,
                        "net/minecraft/client/Camera",
                        "calculateFov",
                        "(F)F",
                        new InvokeHookBeforeReturn(CLIENT_HOOKS, "onCalculateFov")),
                rule(
                        "vml:client_asset_reload",
                        CLIENT_ONLY,
                        "net/minecraft/server/packs/resources/ReloadableResourceManager",
                        "<init>",
                        "(Lnet/minecraft/server/packs/PackType;)V",
                        new InvokeHookBeforeReturn(CLIENT_HOOKS, "onResourceManagerCreated")),
                rule(
                        "vml:client_joined_world",
                        CLIENT_ONLY,
                        "net/minecraft/client/multiplayer/ClientPacketListener",
                        "handleLogin",
                        "(Lnet/minecraft/network/protocol/game/ClientboundLoginPacket;)V",
                        new InvokeHookBeforeReturn(CLIENT_HOOKS, "onClientLogin")),
                rule(
                        "vml:client_left_world",
                        CLIENT_ONLY,
                        "net/minecraft/client/Minecraft",
                        "disconnect",
                        "(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
                        new InvokeHookAtHead(CLIENT_HOOKS, "onClientDisconnect", HeadHookResult.CONTINUE)),
                rule(
                        "vml:client_menu_screens",
                        CLIENT_ONLY,
                        "net/minecraft/client/gui/screens/MenuScreens",
                        "create",
                        "(Lnet/minecraft/world/inventory/MenuType;Lnet/minecraft/client/Minecraft;I"
                                + "Lnet/minecraft/network/chat/Component;)V",
                        new InvokeHookAtHead(CLIENT_HOOKS, "onCreateMenuScreen", HeadHookResult.CANCEL_IF_TRUE)));
    }

    private static TransformRuleDefinition rule(
            String id,
            Set<GameSide> sides,
            String owner,
            String method,
            String descriptor,
            MethodTransformAction action) {
        return new TransformRuleDefinition(
                id,
                "vml",
                GAME_VERSION,
                sides,
                new MethodTarget(owner, method, descriptor),
                action,
                TransformFailurePolicy.ABORT_STARTUP);
    }

    private static List<TransformRuleDefinition> brandAndServerRules() {
        return List.of(
                new TransformRuleDefinition(
                        "vml:client_brand",
                        "vml",
                        GAME_VERSION,
                        Set.of(GameSide.CLIENT),
                        new MethodTarget(
                                "net/minecraft/client/ClientBrandRetriever",
                                "getClientModName",
                                "()Ljava/lang/String;"),
                        new ReplaceConstantReturnWithStaticCall("vanilla", HOOKS, "clientModName"),
                        TransformFailurePolicy.DISABLE_RULE),
                new TransformRuleDefinition(
                        "vml:server_brand",
                        "vml",
                        GAME_VERSION,
                        EnumSet.allOf(GameSide.class),
                        new MethodTarget(
                                "net/minecraft/server/MinecraftServer", "getServerModName", "()Ljava/lang/String;"),
                        new ReplaceConstantReturnWithStaticCall("vanilla", HOOKS, "serverModName"),
                        TransformFailurePolicy.DISABLE_RULE),
                // Server lifecycle events. tickServer and stopServer are declared on MinecraftServer and
                // called by every server kind (dedicated, integrated, game test); verified with javap.
                new TransformRuleDefinition(
                        "vml:server_tick_events",
                        "vml",
                        GAME_VERSION,
                        EnumSet.allOf(GameSide.class),
                        new MethodTarget(
                                "net/minecraft/server/MinecraftServer",
                                "tickServer",
                                "(Ljava/util/function/BooleanSupplier;)V"),
                        new InjectStaticCallAtHead(HOOKS, "onServerTick"),
                        TransformFailurePolicy.DISABLE_RULE),
                new TransformRuleDefinition(
                        "vml:server_stopping_event",
                        "vml",
                        GAME_VERSION,
                        EnumSet.allOf(GameSide.class),
                        new MethodTarget("net/minecraft/server/MinecraftServer", "stopServer", "()V"),
                        new InjectStaticCallAtHead(HOOKS, "onServerStopping"),
                        TransformFailurePolicy.DISABLE_RULE));
    }
}
