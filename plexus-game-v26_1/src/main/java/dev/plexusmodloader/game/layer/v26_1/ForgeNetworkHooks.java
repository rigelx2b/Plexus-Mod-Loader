package dev.plexusmodloader.game.layer.v26_1;

import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketListener;
import net.minecraft.server.MinecraftServer;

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
}
