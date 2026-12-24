package dev.plexusmodloader.game.layer.v26_2;

import dev.plexusmodloader.api.entity.PlayerView;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.game.version.layer.ChannelEndpoint;
import dev.plexusmodloader.game.version.layer.PayloadTransport;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.player.Player;

/**
 * Carries Native API payloads as the game's custom payloads. Every declared channel is added to the
 * game's payload codecs, so the bytes travel as {@code <channel id> + payload} like any custom
 * payload; unknown channels on the other side are discarded by the game.
 */
public final class Networking {

    private static final ThreadLocal<Boolean> EXTENDING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private Networking() {}

    /** A Native API payload: the channel's type and the bytes the mod's codec produced. */
    public record PlexusPayload(CustomPacketPayload.Type<PlexusPayload> type, byte[] data)
            implements CustomPacketPayload {}

    static CustomPacketPayload.Type<PlexusPayload> type(ResourceId channel) {
        return new CustomPacketPayload.Type<>(Views.id(channel));
    }

    private static StreamCodec<FriendlyByteBuf, PlexusPayload> codec(CustomPacketPayload.Type<PlexusPayload> type) {
        return StreamCodec.of((buffer, payload) -> buffer.writeBytes(payload.data()), buffer -> {
            byte[] data = new byte[buffer.readableBytes()];
            buffer.readBytes(data);
            return new PlexusPayload(type, data);
        });
    }

    /** The codec of a declared channel or configuration exchange; null when {@code id} is neither. */
    static StreamCodec<FriendlyByteBuf, PlexusPayload> codecFor(ResourceId id) {
        return LayerState.channels().containsKey(id)
                        || LayerState.configurationExchanges().containsKey(id)
                ? codec(type(id))
                : null;
    }

    /**
     * Head hook of {@code CustomPacketPayload.codec(FallbackProvider, List)}: builds the same codec
     * with Plexus Mod Loader's channels added to the list, by calling the method again with a flag that makes this
     * hook step aside.
     */
    static <B extends FriendlyByteBuf> StreamCodec<B, CustomPacketPayload> extendCodec(
            CustomPacketPayload.FallbackProvider<B> fallback,
            List<CustomPacketPayload.TypeAndCodec<? super B, ?>> types) {
        if (EXTENDING.get()
                || (LayerState.channels().isEmpty()
                        && LayerState.configurationExchanges().isEmpty())) {
            return null;
        }
        List<CustomPacketPayload.TypeAndCodec<? super B, ?>> extended = new ArrayList<>(types);
        List<ResourceId> ids = new ArrayList<>(LayerState.channels().keySet());
        ids.addAll(LayerState.configurationExchanges().keySet());
        for (ResourceId channel : ids) {
            CustomPacketPayload.Type<PlexusPayload> type = type(channel);
            extended.add(new CustomPacketPayload.TypeAndCodec<>(type, codec(type)));
        }
        EXTENDING.set(Boolean.TRUE);
        try {
            return CustomPacketPayload.codec(fallback, extended);
        } finally {
            EXTENDING.set(Boolean.FALSE);
        }
    }

    /** Head hook of the server's custom payload handler; {@code true} when Plexus Mod Loader consumed the payload. */
    static boolean receiveOnServer(ServerGamePacketListenerImpl listener, ServerboundCustomPayloadPacket packet) {
        if (!(packet.payload() instanceof PlexusPayload payload)) {
            return false;
        }
        ChannelEndpoint endpoint =
                LayerState.channels().get(Views.id(payload.type().id()));
        if (endpoint != null) {
            ServerPlayer player = listener.player;
            player.level().getServer().execute(() -> endpoint.receiveOnServer(payload.data(), Views.player(player)));
        }
        return true;
    }

    /** Sends payloads for the Native API. */
    static final class Transport implements PayloadTransport {

        private final GameSide side;

        Transport(GameSide side) {
            this.side = side;
        }

        @Override
        public void sendToPlayer(PlayerView player, ResourceId channel, byte[] data) {
            Player gamePlayer = Views.gamePlayer(player);
            if (!(gamePlayer instanceof ServerPlayer serverPlayer)) {
                throw new IllegalStateException("sendToPlayer needs a server-side player, got " + player);
            }
            serverPlayer.connection.send(new ClientboundCustomPayloadPacket(new PlexusPayload(type(channel), data)));
        }

        @Override
        public void sendToServer(ResourceId channel, byte[] data) {
            if (side != GameSide.CLIENT) {
                throw new IllegalStateException("sendToServer is only available on the client");
            }
            dev.plexusmodloader.game.layer.v26_2.client.ClientHooks.sendToServer(
                    new ServerboundCustomPayloadPacket(new PlexusPayload(type(channel), data)));
        }
    }
}
