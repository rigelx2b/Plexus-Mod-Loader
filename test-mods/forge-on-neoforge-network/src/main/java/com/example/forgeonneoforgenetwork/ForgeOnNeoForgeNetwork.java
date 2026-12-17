package com.example.forgeonneoforgenetwork;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.EventNetworkChannel;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N6 networking (ADR-0051 decisions 22 and 71): a Forge mod with a play-phase {@code SimpleChannel}, an
 * event channel and a payload channel, whose message a client sends to the server and gets back. A
 * client that logs in sends a ping to the server; the server answers with a reply, a message to the sender ({@code
 * PacketDistributor.PLAYER}) and one to every player ({@code ALL}). On a game test server (not single player) it sends to
 * {@code ALL} with no players, then to a mock player over a netty {@code EmbeddedChannel}, and writes and reads one of
 * those packets with the game's custom payload codec.
 */
@Mod(ForgeOnNeoForgeNetwork.MOD_ID)
public final class ForgeOnNeoForgeNetwork {

    static final String MOD_ID = "forge_on_neoforge_network";
    static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    static final Identifier CHANNEL_NAME = Identifier.fromNamespaceAndPath(MOD_ID, "main");
    private static final String PLAYER_NAME = "forge_net_mock";

    /** From the client to the server. */
    record Ping(int value) {}

    /** From the server to a client. */
    record Pong(int value) {}

    /**
     * ADR-0051 71: a message of a payload channel, sent under its own type name. An item stack's codec reads the game's
     * registries from the buffer, as the corpus mods' payloads do.
     */
    record Parcel(ItemStack stack, int hops) implements CustomPacketPayload {

        static final Type<Parcel> TYPE = new Type<>(Identifier.fromNamespaceAndPath(MOD_ID, "parcel"));
        static final StreamCodec<RegistryFriendlyByteBuf, Parcel> CODEC = StreamCodec.composite(
                ItemStack.STREAM_CODEC, Parcel::stack, ByteBufCodecs.VAR_INT, Parcel::hops, Parcel::new);

        @Override
        public Type<Parcel> type() {
            return TYPE;
        }
    }

    static Channel<CustomPacketPayload> parcels;
    static SimpleChannel channel;
    static final Identifier EVENTS_NAME = Identifier.fromNamespaceAndPath(MOD_ID, "events");
    /** ADR-0051 32: an event channel, whose payloads reach its listeners as Forge's CustomPayloadEvent. */
    static EventNetworkChannel events;

    // messageBuilder(Class) is deprecated in Forge 26.2 but is what the corpus mods call.
    @SuppressWarnings("deprecation")
    public ForgeOnNeoForgeNetwork(FMLJavaModLoadingContext context) {
        channel = ChannelBuilder.named(MOD_ID + ":main")
                .networkProtocolVersion(1)
                .optional()
                .simpleChannel()
                .messageBuilder(Ping.class)
                .encoder((ping, buffer) -> buffer.writeVarInt(ping.value()))
                .decoder(buffer -> new Ping(buffer.readVarInt()))
                .consumerMainThread((ping, source) -> {
                    onPing(ping, source);
                })
                .add()
                .messageBuilder(Pong.class)
                .encoder((pong, buffer) -> buffer.writeVarInt(pong.value()))
                .decoder(buffer -> new Pong(buffer.readVarInt()))
                .consumerNetworkThread((pong, source) -> {
                    Client.onPong(pong, source);
                })
                .add()
                .build();
        LOGGER.info("[{}] channel built: {}", MOD_ID, CHANNEL_NAME);
        events = ChannelBuilder.named(EVENTS_NAME)
                .optional()
                .eventNetworkChannel()
                .addListener(event -> LOGGER.info(
                        "[{}] event channel payload of {} byte(s), server side {}",
                        MOD_ID,
                        event.getPayload().readableBytes(),
                        event.getSource().isServerSide()));
        parcels = ChannelBuilder.named(MOD_ID + ":parcels")
                .networkProtocolVersion(1)
                .optional()
                .payloadChannel()
                .play()
                .bidirectional()
                .addMain(Parcel.TYPE, Parcel.CODEC, ForgeOnNeoForgeNetwork::onParcel)
                .build();
        ServerStartedEvent.BUS.addListener(ForgeOnNeoForgeNetwork::serverStarted);
        ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(event -> {
            LOGGER.info("[{}] client logged in; sending ping 1 to the server", MOD_ID);
            channel.send(new Ping(1), PacketDistributor.SERVER.noArg());
            parcels.send(new Parcel(new ItemStack(Items.DIAMOND, 3), 1), PacketDistributor.SERVER.noArg());
        });
    }

    /** On the receiving side's main thread ({@code addMain}); the server sends the parcel back with one more hop. */
    private static void onParcel(Parcel parcel, CustomPayloadEvent.Context source) {
        Connection connection = source.getConnection();
        LOGGER.info(
                "[{}] {} got a parcel of {} after {} hop(s), over a memory connection: {}",
                MOD_ID,
                source.isServerSide() ? "server" : "client",
                parcel.stack(),
                parcel.hops(),
                connection.isMemoryConnection());
        source.setPacketHandled(true);
        if (source.isServerSide()) {
            parcels.reply(new Parcel(parcel.stack(), parcel.hops() + 1), source);
        }
    }

    /** On the server thread, through {@code consumerMainThread}'s {@code enqueueWork}. */
    private static void onPing(Ping ping, CustomPayloadEvent.Context source) {
        ServerPlayer sender = source.getSender();
        boolean serverThread = sender != null && sender.level().getServer().isSameThread();
        LOGGER.info(
                "[{}] server got ping {} on the server thread: {}, from a player: {}, server side: {}",
                MOD_ID,
                ping.value(),
                serverThread,
                sender != null,
                source.isServerSide());
        source.setPacketHandled(true);
        if (sender == null) {
            return;
        }
        channel.reply(new Pong(ping.value() + 1), source);
        channel.send(new Pong(ping.value() + 100), PacketDistributor.PLAYER.with(sender));
        channel.send(new Pong(ping.value() + 1000), PacketDistributor.ALL.noArg());
    }

    private static void serverStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (server.isSingleplayer()) {
            return;
        }
        channel.send(new Pong(1), PacketDistributor.ALL.noArg());
        LOGGER.info("[{}] sent to ALL with no players", MOD_ID);
        GameProfile profile = new GameProfile(UUID.randomUUID(), PLAYER_NAME);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel embedded = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        drain(embedded);
        channel.send(new Pong(7), PacketDistributor.PLAYER.with(player));
        channel.send(new Pong(8), connection);
        List<ClientboundCustomPayloadPacket> sent = new ArrayList<>();
        for (Object message : drain(embedded)) {
            if (message instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload().type().id().equals(CHANNEL_NAME)) {
                sent.add(packet);
            }
        }
        LOGGER.info("[{}] mock player got {} packet(s) on the channel", MOD_ID, sent.size());
        FriendlyByteBuf payload = new FriendlyByteBuf(Unpooled.buffer());
        payload.writeVarInt(42);
        events.send(payload, PacketDistributor.PLAYER.with(player));
        int onEvents = 0;
        for (Object message : drain(embedded)) {
            if (message instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload().type().id().equals(EVENTS_NAME)) {
                onEvents++;
            }
        }
        // The mock connection has no NeoForge payload setup, which counts as having every channel.
        LOGGER.info(
                "[{}] event channel: mock player got {} packet(s), remote present {}",
                MOD_ID,
                onEvents,
                events.isRemotePresent(connection));
        if (!sent.isEmpty()) {
            byte[] first = encode(server, sent.getFirst());
            RegistryFriendlyByteBuf read =
                    new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(first), server.registryAccess());
            ClientboundCustomPayloadPacket decoded = ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.decode(read);
            byte[] again = encode(server, decoded);
            LOGGER.info(
                    "[{}] codec round trip: id {}, {} byte(s), read to the end {}, written again the same {}",
                    MOD_ID,
                    decoded.payload().type().id(),
                    first.length,
                    !read.isReadable(),
                    Arrays.equals(first, again));
        }
        server.getPlayerList().remove(player);
    }

    private static byte[] encode(MinecraftServer server, ClientboundCustomPayloadPacket packet) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess());
        ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.encode(buffer, packet);
        return ByteBufUtil.getBytes(buffer);
    }

    private static List<Object> drain(EmbeddedChannel embedded) {
        List<Object> messages = new ArrayList<>();
        Object message;
        while ((message = embedded.readOutbound()) != null) {
            messages.add(message);
        }
        return messages;
    }

    /** Client-only code, loaded only when a pong arrives on a client. */
    static final class Client {

        private Client() {}

        /** On the connection's network thread ({@code consumerNetworkThread}). */
        static void onPong(Pong pong, CustomPayloadEvent.Context source) {
            LOGGER.info("[{}] client got pong {}, client side: {}", MOD_ID, pong.value(), source.isClientSide());
            source.setPacketHandled(true);
            source.enqueueWork(() -> LOGGER.info(
                    "[{}] client work for pong {} ran on the client thread: {}",
                    MOD_ID,
                    pong.value(),
                    net.minecraft.client.Minecraft.getInstance().isSameThread()));
        }
    }
}
