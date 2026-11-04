package dev.plexusmodloader.game.layer.v1_20_4;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Lifecycle;
import dev.plexusmodloader.api.event.world.WorldEvents;
import dev.plexusmodloader.api.world.WorldView;
import java.net.SocketAddress;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.LevelStem;

/**
 * Static hooks that Minecraft 1.20.4 code calls after Plexus Mod Loader's transformation rules.
 */
public final class GameHooks {

    private GameHooks() {}

    /** Head of {@code BuiltInRegistries.freeze()}. */
    public static void beforeRegistriesFreeze() {}

    /** Head of {@code BuiltInPackSource.loadPacks(Consumer)}. */
    public static void onLoadPacks(BuiltInPackSource source, Consumer<Pack> output) {}

    /** Before the return of {@code Commands(CommandSelection, CommandBuildContext)}. */
    public static void onCommandsCreated(
            Commands commands, Commands.CommandSelection selection, CommandBuildContext buildContext) {}

    /** Head of {@code ServerCommonPacketListenerImpl.handleCustomPayload}. */
    public static boolean onServerPayload(
            ServerCommonPacketListenerImpl listener, ServerboundCustomPayloadPacket packet) {
        return false;
    }

    /** Before the return of {@code PlayerList.placeNewPlayer}. */
    public static void onPlayerJoined(
            PlayerList players, Connection connection, ServerPlayer player, CommonListenerCookie cookie) {}

    /** Head of {@code PlayerList.remove(ServerPlayer)}. */
    public static void onPlayerLeaving(PlayerList players, ServerPlayer player) {}

    /** Head of {@code Block.playerWillDestroy}. */
    public static void onPlayerWillDestroy(Block block, Level level, BlockPos pos, BlockState state, Player player) {}

    /** Before the return of {@code ServerPlayerGameMode.destroyBlock(BlockPos)}. */
    public static boolean onDestroyBlockReturn(ServerPlayerGameMode gameMode, BlockPos pos, boolean removed) {
        return removed;
    }

    /** Head of {@code LevelChunk.registerAllBlockEntitiesAfterLevelLoad()}. */
    public static void onChunkLoaded(LevelChunk chunk) {}

    /** Head of {@code ServerLevel.unload(LevelChunk)}. */
    public static void onChunkUnloaded(ServerLevel level, LevelChunk chunk) {}

    /** Head of {@code GameTestServer.tickServer(BooleanSupplier)}: runs the game test ticker. */
    public static void onGameTestTick(
            net.minecraft.gametest.framework.GameTestServer server, BooleanSupplier hasTimeLeft) {
        if (server.tickRateManager().runsNormally()) {
            net.minecraft.gametest.framework.GameTestTicker.SINGLETON.tick();
        }
    }

    private static final Set<ServerLevel> READY_LEVELS = Collections.newSetFromMap(new WeakHashMap<>());

    /** Head of {@code ServerLevel.tick(BooleanSupplier)}. */
    public static void onLevelTick(ServerLevel level, BooleanSupplier hasTimeLeft) {
        if (READY_LEVELS.add(level)) {
            LayerState.context().ifPresent(context -> {
                WorldView view = Views.world(level);
                context.events().publish(WorldEvents.READY, l -> l.onWorldReady(view));
            });
        }
    }

    /** Before each return of {@code ServerLevel.tick(BooleanSupplier)}. */
    public static void onLevelTickEnd(ServerLevel level, BooleanSupplier hasTimeLeft) {}

    /** Head of {@code DefaultAttributes.getSupplier}. */
    public static AttributeSupplier onGetAttributes(EntityType<? extends LivingEntity> type) {
        return null;
    }

    /** Head of {@code DefaultAttributes.hasSupplier}. */
    public static Boolean onHasAttributes(EntityType<?> type) {
        return null;
    }

    /** Head of {@code LivingEntity.hurt(DamageSource, float)}. */
    public static Boolean onHurt(LivingEntity entity, DamageSource source, float amount) {
        return null;
    }

    /** Head of {@code LivingEntity.die(DamageSource)}. */
    public static void onDie(LivingEntity entity, DamageSource source) {}

    /** Head of {@code ServerPlayer.die(DamageSource)}. */
    public static void onPlayerDie(ServerPlayer player, DamageSource source) {}

    /** Before the return of {@code ReloadableServerResources.listeners()}. */
    public static List<PreparableReloadListener> onServerReloadListeners(
            ReloadableServerResources resources, List<PreparableReloadListener> listeners) {
        return listeners;
    }

    /** Before the return of {@code Entity.saveWithoutId(CompoundTag)}. */
    public static CompoundTag onEntitySaved(Entity entity, CompoundTag tag, CompoundTag returned) {
        return returned;
    }

    /** Before the return of {@code Entity.load(CompoundTag)}. */
    public static void onEntityLoaded(Entity entity, CompoundTag tag) {}

    /** Before the return of {@code ServerPlayer.restoreFrom}. */
    public static void onPlayerRestored(ServerPlayer player, ServerPlayer oldPlayer, boolean restoreAll) {}

    /** Before the return of {@code ServerEntity.addPairing}. */
    public static void onStartTracking(ServerEntity tracked, ServerPlayer player) {}

    /** Head of {@code PlayerList.canPlayerLogin}. */
    public static Component onCanPlayerLogin(PlayerList players, SocketAddress address, GameProfile player) {
        return null;
    }

    /** Head of {@code MinecraftServer.createLevels(ChunkProgressListener)}. */
    public static void onCreateLevels(
            MinecraftServer server, net.minecraft.server.level.progress.ChunkProgressListener listener) {}

    /** Head of {@code WorldDimensions.checkStability}. */
    public static Lifecycle onCheckDimensionStability(ResourceKey<LevelStem> key, LevelStem stem) {
        return null;
    }

    /** Before the return of {@code CreativeModeTab.buildContents}. */
    public static void onCreativeTabBuilt(CreativeModeTab tab, CreativeModeTab.ItemDisplayParameters parameters) {}

    /** Head of {@code CreativeModeTabs.validate()}. */
    public static boolean onValidateCreativeTabs() {
        return false;
    }
}
