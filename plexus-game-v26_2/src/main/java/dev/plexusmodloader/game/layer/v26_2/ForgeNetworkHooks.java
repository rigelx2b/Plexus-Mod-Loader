package dev.plexusmodloader.game.layer.v26_2;

import dev.plexusmodloader.compat.bridge.HostChannels;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N6 networking (ADR-0051 decision 22): what Forge's own network classes read from MinecraftForge's
 * patched game, which NeoForge's game does not have. The NeoForge host's transform rules ({@code ForgeNetworkRules} in
 * the Forge bridge) redirect those calls in Forge's {@code universal} jar here:
 *
 * <ul>
 *   <li>{@link #connectionProtocol}: Forge's {@code Channel.toVanillaPacket} and {@code Channel.validate} call {@code
 *       Connection.getProtocol()}, a member only MinecraftForge's patch adds.
 *   <li>{@link #currentServer}: Forge's {@code PacketDistributor.getServer()} calls Forge's {@code
 *       ServerLifecycleHooks.getCurrentServer()}, which only Forge's own server start sets.
 * </ul>
 *
 * <p>Thread: any; the server is published by the server thread and read by the threads that send packets.
 */
public final class ForgeNetworkHooks {

    private static final Logger LOGGER = LoggerFactory.getLogger("Plexus Mod Loader");
    private static final Set<Identifier> DROPPED = ConcurrentHashMap.newKeySet();

    private static volatile MinecraftServer server;

    private ForgeNetworkHooks() {}

    /**
     * The protocol {@code connection} handles packets in: its packet listener's. MinecraftForge's {@code getProtocol()}
     * answers the outbound protocol's, which is the same once a phase has started.
     *
     * @throws IllegalStateException when the connection has no packet listener yet
     */
    public static ConnectionProtocol connectionProtocol(Connection connection) {
        PacketListener listener = connection.getPacketListener();
        if (listener == null) {
            throw new IllegalStateException(
                    "A connection without a packet listener has no protocol yet: " + connection);
        }
        return listener.protocol();
    }

    /** The server that is running, or {@code null} when none is, as Forge's {@code getCurrentServer()} answers. */
    public static MinecraftServer currentServer() {
        return server;
    }

    private static final ThreadLocal<Connection> REMOTE = new ThreadLocal<>();

    /**
     * Before Forge's {@code NetworkInstance.isRemotePresent} looks up Forge's context of {@code connection} (ADR-0051
     * 32): keeps the connection for {@link #remotePresent}, on the same thread, right after.
     */
    public static void rememberConnection(Connection connection) {
        REMOTE.set(connection);
    }

    /**
     * Forge's {@code NetworkInstance.isRemotePresent}: whether the peer has every one of the channel's names ({@code
     * ids}), from NeoForge's negotiation ({@link HostChannels}) instead of Forge's handshake ({@code forgeRemote}, empty
     * when NeoForge hosts the game). Without the connection kept, Forge's own answer.
     */
    public static boolean remotePresent(Set<?> forgeRemote, java.util.Collection<?> ids) {
        Connection connection = REMOTE.get();
        REMOTE.remove();
        if (connection == null) {
            return forgeRemote.containsAll(ids);
        }
        PacketListener listener = connection.getPacketListener();
        if (listener == null) {
            return false;
        }
        for (Object id : ids) {
            if (!HostChannels.has(connection, listener.protocol(), id)) {
                return false;
            }
        }
        return true;
    }

    /** From the create-levels hook: {@code started} is the running server. */
    static void serverStarting(MinecraftServer started) {
        server = started;
    }

    /** From the stop hook: {@code stopped} no longer runs. */
    static void serverStopped(MinecraftServer stopped) {
        if (server == stopped) {
            server = null;
        }
    }

    /**
     * Forge's {@code PacketDistributor.PLAYER} and {@code Channel.send(MSG, Connection)} (and so {@code reply}):
     * {@code connection.send(packet)} when the peer has the packet's channel ({@link HostChannels}), else nothing. NeoForge's
     * client disconnects on a payload of a channel it does not have, and these sends skip NeoForge's own send check.
     */
    public static void sendIfChannel(Connection connection, Packet<?> packet) {
        if (hasChannel(connection, packet)) {
            connection.send(packet);
        }
    }

    /**
     * Forge's {@code PacketDistributor.ALL}: {@code players.broadcastAll(packet)} to each player whose connection has the
     * packet's channel, through {@code player.connection.send} as {@code broadcastAll} does. NeoForge's send check throws
     * for a player without it.
     */
    public static void broadcastIfChannel(PlayerList players, Packet<?> packet) {
        for (ServerPlayer player : players.getPlayers()) {
            if (hasChannel(player.connection, player.connection.protocol(), packet)) {
                player.connection.send(packet);
            }
        }
    }

    /**
     * Forge's {@code PacketDistributor.TRACKING_CHUNK}, for one player: {@code listener.send(packet)} when the player's
     * connection has the packet's channel, else nothing (ADR-0051 71).
     */
    public static void sendToPlayerIfChannel(ServerGamePacketListenerImpl listener, Packet<?> packet) {
        if (hasChannel(listener, listener.protocol(), packet)) {
            listener.send(packet);
        }
    }

    /**
     * Forge's {@code PacketDistributor.DIMENSION}: {@code players.broadcastAll(packet, dimension)} to each player of that
     * dimension whose connection has the packet's channel, as {@code broadcastAll} does (ADR-0051 71).
     */
    public static void broadcastIfChannel(PlayerList players, Packet<?> packet, ResourceKey<Level> dimension) {
        for (ServerPlayer player : players.getPlayers()) {
            if (player.level().dimension() == dimension
                    && hasChannel(player.connection, player.connection.protocol(), packet)) {
                player.connection.send(packet);
            }
        }
    }

    /**
     * Forge's {@code PacketDistributor.NEAR}: vanilla's {@code PlayerList.broadcast} (each player but {@code except} in
     * {@code dimension} closer than {@code range} to the point) to those whose connection has the packet's channel
     * (ADR-0051 71).
     */
    public static void broadcastNearIfChannel(
            PlayerList players,
            Player except,
            double x,
            double y,
            double z,
            double range,
            ResourceKey<Level> dimension,
            Packet<?> packet) {
        for (ServerPlayer player : players.getPlayers()) {
            if (player == except || player.level().dimension() != dimension) {
                continue;
            }
            double dx = x - player.getX();
            double dy = y - player.getY();
            double dz = z - player.getZ();
            if (dx * dx + dy * dy + dz * dz < range * range
                    && hasChannel(player.connection, player.connection.protocol(), packet)) {
                player.connection.send(packet);
            }
        }
    }

    /**
     * Forge's {@code PacketDistributor.TRACKING_ENTITY}: vanilla's {@code cache.sendToTrackingPlayers(entity, packet)}
     * when every player of the entity's level has the packet's channel. Otherwise the packet goes to the players with
     * the channel that watch the entity's chunk, which the game layer can see without NeoForge's members; vanilla's
     * entity trackers are those within the entity's tracking range, so a player that watches the chunk but does not
     * track the entity may get it too (ADR-0051 71).
     */
    public static void sendToTrackingIfChannel(
            ServerChunkCache cache, Entity entity, Packet<? super ClientGamePacketListener> packet) {
        if (everyPlayerHasChannel(entity, packet)) {
            cache.sendToTrackingPlayers(entity, packet);
            return;
        }
        sendToChunkWatchers(cache, entity, packet);
    }

    /** As {@link #sendToTrackingIfChannel}, and to the entity itself when it is a player: {@code TRACKING_ENTITY_AND_SELF}. */
    public static void sendToTrackingAndSelfIfChannel(
            ServerChunkCache cache, Entity entity, Packet<? super ClientGamePacketListener> packet) {
        if (everyPlayerHasChannel(entity, packet)) {
            cache.sendToTrackingPlayersAndSelf(entity, packet);
            return;
        }
        sendToChunkWatchers(cache, entity, packet);
        if (entity instanceof ServerPlayer self && hasChannel(self.connection, self.connection.protocol(), packet)) {
            self.connection.send(packet);
        }
    }

    private static boolean everyPlayerHasChannel(Entity entity, Packet<?> packet) {
        Identifier id = payloadId(packet);
        if (id == null || !(entity.level() instanceof ServerLevel level)) {
            return true;
        }
        for (ServerPlayer player : level.players()) {
            if (!HostChannels.has(player.connection, player.connection.protocol(), id)) {
                return false;
            }
        }
        return true;
    }

    private static void sendToChunkWatchers(
            ServerChunkCache cache, Entity entity, Packet<? super ClientGamePacketListener> packet) {
        for (ServerPlayer player : cache.chunkMap.getPlayers(entity.chunkPosition(), false)) {
            if (player != entity && hasChannel(player.connection, player.connection.protocol(), packet)) {
                player.connection.send(packet);
            }
        }
    }

    /** The channel of {@code packet}, a custom payload packet, or {@code null} for any other packet. */
    private static Identifier payloadId(Packet<?> packet) {
        if (packet instanceof ClientboundCustomPayloadPacket custom) {
            return custom.payload().type().id();
        }
        if (packet instanceof ServerboundCustomPayloadPacket custom) {
            return custom.payload().type().id();
        }
        return null;
    }

    /** Whether {@code connection}'s peer has the channel of {@code packet}, a custom payload packet; logs a drop once. */
    public static boolean hasChannel(Connection connection, Packet<?> packet) {
        PacketListener listener = connection.getPacketListener();
        return listener == null || hasChannel(connection, listener.protocol(), packet);
    }

    /**
     * As {@link #hasChannel(Connection, Packet)} for {@code peer} in {@code protocol}: a connection, or the packet
     * listener of one ({@link HostChannels} gets its connection).
     */
    static boolean hasChannel(Object peer, ConnectionProtocol protocol, Packet<?> packet) {
        Identifier id = payloadId(packet);
        if (id == null) {
            return true;
        }
        if (HostChannels.has(peer, protocol, id)) {
            return true;
        }
        if (DROPPED.add(id)) {
            LOGGER.info(
                    "[Plexus Mod Loader] Forge on NeoForge: messages on Forge channel {} are not sent to a peer that does"
                            + " not have it (ADR-0051 22)",
                    id);
        }
        return false;
    }
}
