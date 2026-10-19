package dev.voidmodloader.runtime.nativeapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.voidmodloader.api.command.CommandNode;
import dev.voidmodloader.api.content.block.BlockDefinition;
import dev.voidmodloader.api.content.block.BlockHandle;
import dev.voidmodloader.api.content.item.ItemDefinition;
import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.network.PayloadChannel;
import dev.voidmodloader.api.network.PayloadCodec;
import dev.voidmodloader.api.network.PayloadReader;
import dev.voidmodloader.api.network.PayloadWriter;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.game.version.layer.ChannelEndpoint;
import dev.voidmodloader.game.version.layer.PayloadTransport;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NativeRegistrationsTest {

    @Test
    void blocksDeclareTheirItemAndHandlesTrackRegistration() {
        NativeRegistrations registrations = new NativeRegistrations(GameSide.CLIENT);
        BlockHandle handle = registrations
                .forMod("demo")
                .block("copper_bricks", BlockDefinition.builder().build());
        registrations
                .forMod("demo")
                .block("hidden", BlockDefinition.builder().noItem().build());

        assertEquals(ResourceId.of("demo", "copper_bricks"), handle.id());
        assertEquals(2, registrations.blocks().size());
        assertEquals(1, registrations.items().size(), "noItem() declares no block item");
        assertTrue(registrations.items().getFirst().blockItem());
        assertFalse(handle.isRegistered());

        registrations.blocks().getFirst().registered().run();
        assertTrue(handle.isRegistered());
    }

    @Test
    void duplicateAndInvalidIdsAreRejectedWithTheirCode() {
        NativeRegistrations.ModRegistrars demo = new NativeRegistrations(GameSide.CLIENT).forMod("demo");
        demo.item("gem", ItemDefinition.builder().build());

        IllegalArgumentException duplicate = assertThrows(
                IllegalArgumentException.class,
                () -> demo.block("gem", BlockDefinition.builder().build()));
        IllegalArgumentException invalid = assertThrows(
                IllegalArgumentException.class,
                () -> demo.item("Bad Name", ItemDefinition.builder().build()));

        assertTrue(duplicate.getMessage().startsWith("VML-CONTENT-001"), duplicate.getMessage());
        assertTrue(invalid.getMessage().startsWith("VML-CONTENT-001"), invalid.getMessage());
    }

    @Test
    void registrationClosesWhenTheGameFreezesItsRegistries() {
        NativeRegistrations registrations = new NativeRegistrations(GameSide.CLIENT);
        NativeRegistrations.ModRegistrars demo = registrations.forMod("demo");
        registrations.close();

        IllegalStateException content = assertThrows(
                IllegalStateException.class,
                () -> demo.item("late", ItemDefinition.builder().build()));
        IllegalStateException command =
                assertThrows(IllegalStateException.class, () -> demo.register(CommandNode.literal("late")));

        assertTrue(content.getMessage().startsWith("VML-CONTENT-002"), content.getMessage());
        assertTrue(command.getMessage().startsWith("VML-COMMAND-002"), command.getMessage());
    }

    @Test
    void clientRegistrationsAreRefusedOnADedicatedServer() {
        NativeRegistrations.ModRegistrars demo = new NativeRegistrations(GameSide.DEDICATED_SERVER).forMod("demo");

        IllegalStateException failure = assertThrows(IllegalStateException.class, demo::client);

        assertTrue(failure.getMessage().startsWith("VML-CLIENT-001"), failure.getMessage());
    }

    @Test
    void itemDefinitionsValidateEagerly() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ItemDefinition.builder().maxStackSize(100).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> ItemDefinition.builder().durability(10).maxStackSize(16).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> BlockDefinition.builder().lightLevel(16).build());
        assertEquals(1, ItemDefinition.builder().durability(10).build().maxStackSize());
    }

    @Test
    void payloadsRoundTripThroughTheTransportAndReachTheHandler() {
        NativeRegistrations registrations = new NativeRegistrations(GameSide.CLIENT);
        PayloadChannel<Point> channel = registrations.forMod("demo").channel("points", new PointCodec());
        List<byte[]> sent = new ArrayList<>();
        registrations.bindTransport(new PayloadTransport() {
            @Override
            public void sendToPlayer(PlayerView player, ResourceId id, byte[] data) {
                sent.add(data);
            }

            @Override
            public void sendToServer(ResourceId id, byte[] data) {
                sent.add(data);
            }
        });
        List<Point> received = new ArrayList<>();
        channel.onClientReceive(received::add);

        channel.sendToServer(new Point(3, -7, "home"));
        ChannelEndpoint endpoint = registrations.channels().getFirst();
        endpoint.receiveOnClient(sent.getFirst());

        assertEquals(ResourceId.of("demo", "points"), endpoint.id());
        assertEquals(List.of(new Point(3, -7, "home")), received);
    }

    @Test
    void malformedAndOversizedPayloadsAreRejected() {
        NativeRegistrations registrations = new NativeRegistrations(GameSide.CLIENT);
        PayloadChannel<String> channel = registrations.forMod("demo").channel("text", PayloadCodec.string());
        List<String> received = new ArrayList<>();
        channel.onClientReceive(received::add);
        registrations.bindTransport(new PayloadTransport() {
            @Override
            public void sendToPlayer(PlayerView player, ResourceId id, byte[] data) {}

            @Override
            public void sendToServer(ResourceId id, byte[] data) {}
        });

        registrations.channels().getFirst().receiveOnClient(new byte[] {0, 0, 0, 9, 1});
        IllegalArgumentException tooLarge =
                assertThrows(IllegalArgumentException.class, () -> channel.sendToServer("x".repeat(32_764)));

        assertEquals(List.of(), received, "a truncated payload is dropped, not delivered");
        assertTrue(tooLarge.getMessage().startsWith("VML-NETWORK-003"), tooLarge.getMessage());
    }

    @Test
    void sendingBeforeTheGameConnectsFailsClearly() {
        PayloadChannel<String> channel =
                new NativeRegistrations(GameSide.CLIENT).forMod("demo").channel("early", PayloadCodec.string());

        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> channel.sendToServer("hi"));

        assertTrue(failure.getMessage().startsWith("VML-NETWORK-002"), failure.getMessage());
    }

    private record Point(int x, int z, String label) {}

    private static final class PointCodec implements PayloadCodec<Point> {
        @Override
        public void encode(Point value, PayloadWriter out) {
            out.writeInt(value.x()).writeInt(value.z()).writeString(value.label());
        }

        @Override
        public Point decode(PayloadReader in) {
            return new Point(in.readInt(), in.readInt(), in.readString());
        }
    }
}
