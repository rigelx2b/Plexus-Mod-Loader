package dev.voidmodloader.game.layer.v26_2;

import dev.voidmodloader.api.data.DataTree;
import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.game.layer.v26_2.content.Nbt;
import dev.voidmodloader.game.version.layer.ChannelEndpoint;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * VML's own channel {@code vml:sync}: the server sends players their synchronised entity data and
 * synchronised world storage; the client keeps read-only copies.
 */
public final class SyncChannel implements ChannelEndpoint {

    public static final ResourceId ID = ResourceId.of("vml", "sync");
    private static final Logger LOGGER = LoggerFactory.getLogger("VML");
    private static final byte PLAYER_DATA = 0;
    private static final byte WORLD_STORAGE = 1;

    /** The local player's synchronised entity data, by key (client side). */
    private static final Map<ResourceId, DataTree> PLAYER = new ConcurrentHashMap<>();
    /** Synchronised world storage, by dimension and ID (client side). */
    private static final Map<String, DataTree> STORAGE = new ConcurrentHashMap<>();

    @Override
    public ResourceId id() {
        return ID;
    }

    @Override
    public String ownerModId() {
        return "vml";
    }

    @Override
    public void receiveOnServer(byte[] data, PlayerView sender) {
        // Clients never send on this channel; ignore anything that arrives.
    }

    @Override
    public void receiveOnClient(byte[] data) {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(data))) {
            byte kind = input.readByte();
            String key = input.readUTF();
            DataTree tree = Nbt.fromTag(NbtIo.read(input, NbtAccounter.defaultQuota()));
            if (kind == PLAYER_DATA) {
                PLAYER.put(parse(key), tree);
            } else if (kind == WORLD_STORAGE) {
                STORAGE.put(key, tree);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[VML] VML-NETWORK-004 ignored a malformed vml:sync payload", e);
        }
    }

    private static ResourceId parse(String id) {
        int colon = id.indexOf(':');
        return ResourceId.of(id.substring(0, colon), id.substring(colon + 1));
    }

    /** Sends {@code player} its data for {@code key}. */
    static void sendPlayerData(ServerPlayer player, ResourceId key, DataTree tree) {
        send(player, PLAYER_DATA, key.toString(), tree);
    }

    /** Sends {@code player} a synchronised world storage. */
    static void sendStorage(ServerPlayer player, ResourceId dimension, ResourceId id, DataTree tree) {
        send(player, WORLD_STORAGE, storageKey(dimension, id), tree);
    }

    private static void send(ServerPlayer player, byte kind, String key, DataTree tree) {
        if (player.connection == null) {
            return;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeByte(kind);
            output.writeUTF(key);
            NbtIo.write(Nbt.toTag(tree), output);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        player.connection.send(new ClientboundCustomPayloadPacket(
                new Networking.VmlPayload(Networking.type(ID), bytes.toByteArray())));
    }

    private static String storageKey(ResourceId dimension, ResourceId id) {
        return dimension + "|" + id;
    }

    /** The client's copy of the local player's data. */
    static Optional<DataTree> playerData(ResourceId key) {
        return Optional.ofNullable(PLAYER.get(key));
    }

    /** The client's copy of a synchronised world storage. */
    static Optional<DataTree> storage(ResourceId dimension, ResourceId id) {
        return Optional.ofNullable(STORAGE.get(storageKey(dimension, id)));
    }

    /** Forgets everything when the client leaves a world. */
    public static void clearClientCopies() {
        PLAYER.clear();
        STORAGE.clear();
    }
}
