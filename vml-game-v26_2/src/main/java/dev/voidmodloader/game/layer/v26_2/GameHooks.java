package dev.voidmodloader.game.layer.v26_2;

import dev.voidmodloader.api.event.block.BlockEvents;
import dev.voidmodloader.api.event.player.PlayerEvents;
import dev.voidmodloader.game.layer.v26_2.commands.CommandInstaller;
import dev.voidmodloader.game.layer.v26_2.content.ContentInstaller;
import dev.voidmodloader.game.layer.v26_2.gametest.GameTests;
import dev.voidmodloader.game.version.layer.GameLayerContext;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Static hooks that Minecraft 26.2 code calls after VML's transformation rules (see
 * {@code Minecraft26_2Adapter}). Each parameter list matches the rule's target exactly. Client-only
 * hooks are in {@code client.ClientHooks} so the dedicated server never loads client classes.
 */
public final class GameHooks {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");

    /** The block a player is breaking on this thread, between playerWillDestroy and destroyBlock's return. */
    private static final ThreadLocal<PendingBreak> PENDING_BREAK = new ThreadLocal<>();

    private record PendingBreak(net.minecraft.core.BlockPos pos, BlockState state, Player player) {}

    private GameHooks() {}

    /** Head of {@code BuiltInRegistries.freeze()}: the last moment content can be registered. */
    public static void beforeRegistriesFreeze() {
        LayerState.context().ifPresent(context -> {
            ContentInstaller.install(context.declarations());
            GameTests.install(context.declarations().gameTests());
            context.declarations().close();
        });
    }

    /** Head of {@code BuiltInPackSource.loadPacks(Consumer)}. */
    public static void onLoadPacks(BuiltInPackSource source, Consumer<Pack> output) {
        ModPacks.addTo(source, output);
    }

    /** Before the return of {@code Commands(CommandSelection, CommandBuildContext)}. */
    public static void onCommandsCreated(
            Commands commands, Commands.CommandSelection selection, CommandBuildContext buildContext) {
        LayerState.context()
                .ifPresent(context -> CommandInstaller.install(
                        commands, context.declarations().commands()));
    }

    /** Head of {@code CustomPacketPayload.codec(FallbackProvider, List)}. */
    public static <B extends FriendlyByteBuf> StreamCodec<B, CustomPacketPayload> onPayloadCodec(
            CustomPacketPayload.FallbackProvider<B> fallback,
            List<CustomPacketPayload.TypeAndCodec<? super B, ?>> types) {
        return Networking.extendCodec(fallback, types);
    }

    /** Head of {@code ServerGamePacketListenerImpl.handleCustomPayload}; {@code true} skips the game's handler. */
    public static boolean onServerPayload(
            ServerGamePacketListenerImpl listener, ServerboundCustomPayloadPacket packet) {
        return Networking.receiveOnServer(listener, packet);
    }

    /** Before the return of {@code PlayerList.placeNewPlayer}. */
    public static void onPlayerJoined(
            PlayerList players, Connection connection, ServerPlayer player, CommonListenerCookie cookie) {
        events().ifPresent(context -> context.events()
                .publish(PlayerEvents.JOINED, listener -> listener.onPlayerJoined(Views.player(player))));
    }

    /** Head of {@code PlayerList.remove(ServerPlayer)}. */
    public static void onPlayerLeaving(PlayerList players, ServerPlayer player) {
        events().ifPresent(context -> context.events()
                .publish(PlayerEvents.LEAVING, listener -> listener.onPlayerLeaving(Views.player(player))));
    }

    /** Head of {@code Block.playerWillDestroy}: remembers what the player is breaking. */
    public static void onPlayerWillDestroy(
            Block block, Level level, net.minecraft.core.BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide()) {
            PENDING_BREAK.set(new PendingBreak(pos.immutable(), state, player));
        }
    }

    /** Before the return of {@code ServerPlayerGameMode.destroyBlock(BlockPos)}. */
    public static boolean onDestroyBlockReturn(
            ServerPlayerGameMode gameMode, net.minecraft.core.BlockPos pos, boolean removed) {
        PendingBreak pending = PENDING_BREAK.get();
        PENDING_BREAK.remove();
        if (removed && pending != null && pending.pos().equals(pos)) {
            events().ifPresent(context -> context.events()
                    .publish(
                            BlockEvents.BROKEN,
                            listener -> listener.onBlockBroken(
                                    Views.world(pending.player().level()),
                                    Views.pos(pos),
                                    Views.blockId(pending.state().getBlock()),
                                    Views.player(pending.player()))));
        }
        return removed;
    }

    /** Head of {@code ServerLevel.tick(BooleanSupplier)}: runs scheduled tasks of that dimension. */
    public static void onLevelTick(ServerLevel level, BooleanSupplier hasTimeLeft) {
        WorldServices.tick(level);
    }

    /** Before the return of {@code CreativeModeTab.buildContents}. */
    public static void onCreativeTabBuilt(CreativeModeTab tab, CreativeModeTab.ItemDisplayParameters parameters) {
        ContentInstaller.appendToCreativeTab(tab);
    }

    private static java.util.Optional<GameLayerContext> events() {
        return LayerState.context();
    }

    static Logger logger() {
        return LOGGER;
    }
}
