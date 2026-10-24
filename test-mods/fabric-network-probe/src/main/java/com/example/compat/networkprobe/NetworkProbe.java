package com.example.compat.networkprobe;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.lang.reflect.RecordComponent;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;
import net.minecraft.network.protocol.login.ClientboundCustomQueryPacket;
import net.minecraft.network.protocol.login.ClientboundLoginCompressionPacket;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.network.protocol.login.ServerboundCustomQueryAnswerPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.network.protocol.login.ServerboundLoginAcknowledgedPacket;
import net.minecraft.server.MinecraftServer;

/**
 * A fake client that joins the server it runs in, over a memory channel, as the integrated server's own client does
 * (ADR-0026 40): login, then the configuration phase, where the server's mod loaders announce their channels ({@code
 * minecraft:register}) and negotiate. It answers keep-alives, pings and login queries, records the custom payloads the
 * server sends and whether the server keeps the connection, and reports after {@value #REPORT_AFTER_TICKS} server ticks
 * or when the server disconnects it. The headless check of the join that {@code corpusFabricNeoForgeClient} needs a
 * window for. It does not answer NeoForge's network query, so the server waits in the configuration phase until the
 * probe leaves.
 *
 * <p>Thread: {@link #tick} on the server thread; the listeners on the connection's event loop.
 */
public final class NetworkProbe {

    private static final int REPORT_AFTER_TICKS = 100;
    private static final String PREFIX = "[fabric_network_probe] ";

    private static final List<String> PAYLOADS = new CopyOnWriteArrayList<>();
    private static final Set<String> REGISTERED = new java.util.concurrent.ConcurrentSkipListSet<>();
    private static volatile String disconnected;
    private static volatile boolean configuration;
    private static Connection connection;
    private static long started;
    private static int ticks = -1;

    /** Whether the probe has reported (the game test server waits for it before it stops). */
    public static boolean reported() {
        return ticks == -2;
    }

    private NetworkProbe() {}

    /** Called at the start of each server tick. */
    public static void tick(MinecraftServer server) {
        if (ticks == -1) {
            ticks = 0;
            started = System.nanoTime();
            start(server);
            return;
        }
        if (ticks < 0) {
            return;
        }
        ticks++;
        if (connection != null && connection.isConnected()) {
            connection.tick();
        }
        if ((ticks >= REPORT_AFTER_TICKS && System.nanoTime() - started > 5_000_000_000L) || disconnected != null) {
            report();
            ticks = -2;
            if (connection != null && connection.isConnected()) {
                connection.disconnect(Component.literal("probe done"));
            }
        }
    }

    private static void start(MinecraftServer server) {
        try {
            SocketAddress address = server.getConnection().startMemoryChannel();
            connection = Connection.connectToLocalServer(address);
            connection.initiateServerboundPlayConnection(
                    "localhost", 25565, listener(ClientLoginPacketListener.class, new Login()));
            connection.send(new ServerboundHelloPacket(
                    "PolyNetProbe", UUID.nameUUIDFromBytes("PolyNetProbe".getBytes(StandardCharsets.UTF_8))));
            System.out.println(PREFIX + "fake client connecting over a memory channel");
        } catch (RuntimeException e) {
            disconnected = "could not connect: " + e;
        }
    }

    private static void report() {
        System.out.println(PREFIX + "reached the configuration phase: " + configuration);
        System.out.println(PREFIX + "clientbound custom payloads: " + PAYLOADS);
        System.out.println(PREFIX + "serverbound custom payloads sent: " + SENT);
        System.out.println(PREFIX + "answers that could not be made: " + ANSWER_FAILURES);
        System.out.println(
                PREFIX + "channels the server registered (minecraft:register): " + new TreeSet<>(REGISTERED));
        System.out.println(PREFIX + "the server registered Fabric channels: "
                + REGISTERED.stream().anyMatch(channel -> channel.startsWith("fabric:")));
        if (disconnected == null && (connection == null || !connection.isConnected())) {
            disconnected = connection == null || connection.getDisconnectionDetails() == null
                    ? "the connection closed"
                    : connection.getDisconnectionDetails().reason().getString();
        }
        System.out.println(PREFIX
                + (disconnected == null
                        ? "the server kept the connection"
                        : "the server disconnected the probe: " + disconnected));
    }

    /** The login phase: offline login, then the configuration phase, as the vanilla client does. */
    private static final class Login {

        @SuppressWarnings("unused") // called reflectively by the listener proxy
        public void handleLoginFinished(Object packet) {
            connection.setupInboundProtocol(
                    ConfigurationProtocols.CLIENTBOUND,
                    listener(ClientConfigurationPacketListener.class, new Configuration()));
            connection.send(ServerboundLoginAcknowledgedPacket.INSTANCE);
            connection.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
            configuration = true;
        }

        @SuppressWarnings("unused")
        public void handleCompression(ClientboundLoginCompressionPacket packet) {
            connection.setupCompression(packet.getCompressionThreshold(), false);
        }

        @SuppressWarnings("unused")
        public void handleCustomQuery(ClientboundCustomQueryPacket packet) {
            connection.send(new ServerboundCustomQueryAnswerPacket(packet.transactionId(), null));
        }

        @SuppressWarnings("unused")
        public void handleDisconnect(ClientboundLoginDisconnectPacket packet) {
            disconnected = "login: " + packet.reason().getString();
        }
    }

    /** The configuration phase: records the payloads, answers keep-alives and pings. */
    private static final class Configuration {

        @SuppressWarnings("unused")
        public void handleCustomPayload(ClientboundCustomPayloadPacket packet) {
            CustomPacketPayload payload = packet.payload();
            String id = payload.type().id().toString();
            PAYLOADS.add(id + " (" + payload.getClass().getSimpleName() + ")");
            if (payload.getClass().getSimpleName().equals("ModdedNetworkSetupFailedPayload")
                    || payload.getClass().getSimpleName().equals("ModdedNetworkQueryPayload")) {
                System.out.println(PREFIX + "NeoForge payload: " + payload);
            }
            if (id.equals("minecraft:register")) {
                REGISTERED.addAll(channels(payload));
            }
            answer(id, payload);
        }

        @SuppressWarnings("unused")
        public void handleKeepAlive(ClientboundKeepAlivePacket packet) {
            connection.send(new ServerboundKeepAlivePacket(packet.getId()));
        }

        @SuppressWarnings("unused")
        public void handlePing(ClientboundPingPacket packet) {
            connection.send(new ServerboundPongPacket(packet.getId()));
        }

        @SuppressWarnings("unused")
        public void handleDisconnect(ClientboundDisconnectPacket packet) {
            disconnected = "configuration: " + packet.reason().getString();
        }
    }

    /**
     * What a client with the same mods answers, enough for the server's loaders to go on with the configuration phase:
     * its own channel registration (the same payload class, listing the channels Fabric API can receive in this phase),
     * the common networking version and channels echoed back ({@code c:version}, {@code c:register}), NeoForge's
     * network query echoed back (the same mods on both sides), and Fabric API's registry sync acknowledged.
     */
    private static void answer(String id, CustomPacketPayload payload) {
        try {
            if (id.equals("minecraft:register") && ANSWERED.add(id)) {
                send(withChannels(payload, fabricChannels("CLIENTBOUND_CONFIGURATION")));
            } else if (id.equals("c:version")) {
                send(payload);
            } else if (payload.getClass().getSimpleName().equals("ModdedNetworkQueryPayload")) {
                // As NeoForge's client answers: ModdedNetworkQueryPayload.fromRegistry(its payload registrations),
                // which are the server's here (the same mods).
                Class<?> registry = Class.forName(
                        "net.neoforged.neoforge.network.registration.NetworkRegistry",
                        true,
                        payload.getClass().getClassLoader());
                java.lang.reflect.Field registrations = registry.getDeclaredField("PAYLOAD_REGISTRATIONS");
                registrations.setAccessible(true);
                send((CustomPacketPayload) payload.getClass()
                        .getMethod("fromRegistry", java.util.Map.class)
                        .invoke(null, registrations.get(null)));
            } else if (id.equals("c:register")) {
                send(withChannels(payload, fabricChannels("CLIENTBOUND_CONFIGURATION")));
            } else if (id.startsWith("fabric:registry/sync") && !id.endsWith("/complete")) {
                emptyFabricPayload("SERVERBOUND_CONFIGURATION", "fabric:registry/sync/complete")
                        .ifPresent(NetworkProbe::send);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            ANSWER_FAILURES.add(id + ": " + e);
        }
    }

    private static final Set<String> ANSWERED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final List<String> ANSWER_FAILURES = new CopyOnWriteArrayList<>();
    private static final List<String> SENT = new CopyOnWriteArrayList<>();

    private static void send(CustomPacketPayload payload) {
        SENT.add(payload.type().id() + " (" + payload.getClass().getSimpleName() + ")");
        connection.send(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(payload));
    }

    /** A payload of {@code payload}'s record class with the same components, its collections replaced by {@code channels}. */
    private static CustomPacketPayload withChannels(CustomPacketPayload payload, List<String> channels)
            throws ReflectiveOperationException {
        RecordComponent[] components = payload.getClass().getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        for (int index = 0; index < components.length; index++) {
            types[index] = components[index].getType();
            Object value = components[index].getAccessor().invoke(payload);
            if (value instanceof Collection<?>) {
                Collection<Object> replaced =
                        Set.class.isAssignableFrom(types[index]) ? new java.util.HashSet<>() : new ArrayList<>();
                channels.forEach(channel -> replaced.add(net.minecraft.resources.Identifier.parse(channel)));
                value = replaced;
            }
            values[index] = value;
        }
        var constructor = payload.getClass().getDeclaredConstructor(types);
        constructor.setAccessible(true);
        return (CustomPacketPayload) constructor.newInstance(values);
    }

    /** The channel ids Fabric API's payload type registry {@code registry} (a field of PayloadTypeRegistryImpl) has. */
    private static List<String> fabricChannels(String registry) throws ReflectiveOperationException {
        Object types = fabricRegistry(registry);
        java.lang.reflect.Field field = types.getClass().getDeclaredField("packetTypes");
        field.setAccessible(true);
        List<String> channels = new ArrayList<>();
        ((java.util.Map<?, ?>) field.get(types)).keySet().forEach(key -> channels.add(key.toString()));
        return channels;
    }

    private static Object fabricRegistry(String registry) throws ReflectiveOperationException {
        Class<?> registries = Class.forName(
                "net.fabricmc.fabric.impl.networking.PayloadTypeRegistryImpl",
                true,
                NetworkProbe.class.getClassLoader());
        return registries.getField(registry).get(null);
    }

    /** A payload {@code id} of Fabric API's registry {@code registry}, decoded from no bytes (a payload without data). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static java.util.Optional<CustomPacketPayload> emptyFabricPayload(String registry, String id)
            throws ReflectiveOperationException {
        Object types = fabricRegistry(registry);
        Object typeAndCodec = types.getClass()
                .getMethod("get", net.minecraft.resources.Identifier.class)
                .invoke(types, net.minecraft.resources.Identifier.parse(id));
        if (typeAndCodec == null) {
            return java.util.Optional.empty();
        }
        net.minecraft.network.codec.StreamCodec codec =
                ((net.minecraft.network.protocol.common.custom.CustomPacketPayload.TypeAndCodec) typeAndCodec).codec();
        Object decoded = codec.decode(new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer()));
        return java.util.Optional.of((CustomPacketPayload) decoded);
    }

    /** The channel ids a register payload of either loader holds: its record component that is a collection. */
    private static List<String> channels(CustomPacketPayload payload) {
        List<String> channels = new ArrayList<>();
        RecordComponent[] components = payload.getClass().getRecordComponents();
        if (components == null) {
            return channels;
        }
        for (RecordComponent component : components) {
            try {
                Object value = component.getAccessor().invoke(payload);
                if (value instanceof Collection<?> collection) {
                    collection.forEach(channel -> channels.add(channel.toString()));
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                channels.add("<unreadable: " + e + ">");
            }
        }
        return channels;
    }

    /**
     * A listener of {@code type} that calls {@code handler}'s public method of the same name for each packet, answers
     * {@code flow()} with clientbound, {@code isAcceptingMessages()} with true, records a disconnection, and leaves the
     * rest to the interface's default methods or does nothing.
     */
    private static <T> T listener(Class<T> type, Object handler) {
        InvocationHandler invocation = (proxy, method, arguments) -> {
            switch (method.getName()) {
                case "flow":
                    return PacketFlow.CLIENTBOUND;
                case "isAcceptingMessages":
                    return true;
                case "onDisconnect":
                    if (disconnected == null) {
                        disconnected =
                                ((DisconnectionDetails) arguments[0]).reason().getString();
                    }
                    return null;
                case "toString":
                    return "fabric_network_probe " + type.getSimpleName();
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return proxy == arguments[0];
                default:
                    break;
            }
            for (Method candidate : handler.getClass().getMethods()) {
                if (candidate.getName().equals(method.getName())
                        && candidate.getParameterCount() == method.getParameterCount()
                        && candidate.getDeclaringClass() == handler.getClass()) {
                    candidate.setAccessible(true);
                    return candidate.invoke(handler, arguments);
                }
            }
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, arguments);
            }
            return null;
        };
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, invocation));
    }
}
