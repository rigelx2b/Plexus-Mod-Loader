package com.example.forgehello;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import org.slf4j.LoggerFactory;

/** Exercises the selected-slot drop through the real Forge host, not a synthetic hook call. */
final class ForgeDropProbe {
    private ServerPlayer player;
    private ItemEntity tossed;
    private int events;
    private boolean cancel;

    void register() {
        ItemTossEvent.BUS.addListener((Predicate<ItemTossEvent>) this::onToss);
        ServerStartedEvent.BUS.addListener(event -> verifyDrops(event.getServer()));
    }

    private boolean onToss(ItemTossEvent event) {
        if (event.getPlayer() != player) return false;
        events++;
        tossed = event.getEntity();
        return cancel;
    }

    private void verifyDrops(MinecraftServer server) {
        ServerLevel level = server.overworld();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "plexus_drop_probe");
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.getInventory().setSelectedSlot(0);
            player.getInventory().setSelectedItem(new ItemStack(Items.DIAMOND, 2));
            player.drop(false);
            require(events == 1, "expected one Forge toss event, got " + events);
            require(
                    tossed != null
                            && tossed.getItem().is(Items.DIAMOND)
                            && tossed.getItem().getCount() == 1
                            && addedToLevel(tossed),
                    "uncancelled toss did not create one diamond in the world");
            require(
                    player.getInventory().getSelectedItem().getCount() == 1,
                    "uncancelled toss changed the wrong amount");
            ItemEntity first = tossed;
            cancel = true;
            tossed = null;
            player.getInventory().setSelectedItem(new ItemStack(Items.EMERALD, 2));
            player.drop(false);
            require(
                    events == 2 && tossed != null && tossed.getItem().is(Items.EMERALD),
                    "cancelled toss did not reach Forge's event once");
            require(
                    !addedToLevel(tossed) && addedToLevel(first),
                    "cancelled toss created an item or affected the earlier drop");
            LoggerFactory.getLogger("forge_hello")
                    .info(
                            "[forge_drop_probe] normal toss spawned one item; cancelled toss spawned none; cancelled slot count={}",
                            player.getInventory().getSelectedItem().getCount());
            if (Boolean.getBoolean("plexus.test.puzzlesDrop")) verifyPuzzlesToss();
        } finally {
            server.getPlayerList().remove(player);
            player = null;
            channel.finishAndReleaseAll();
        }
    }

    // The lookup by entity ID only exposes tracked chunks. Forge's flag is set after the world accepts the entity.
    // It is a Forge-added game-class method and this mod compiles against the vanilla game jar.
    private static boolean addedToLevel(ItemEntity entity) {
        try {
            return (boolean) Entity.class.getMethod("isAddedToLevel").invoke(entity);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot read Forge's entity-added flag", exception);
        }
    }

    private void verifyPuzzlesToss() {
        try {
            ClassLoader game = ServerPlayer.class.getClassLoader();
            Class<?> eventsClass = Class.forName("fuzs.puzzleslib.fabric.api.event.v1.FabricPlayerEvents", true, game);
            Class<?> eventApi = Class.forName("net.fabricmc.fabric.api.event.Event", true, game);
            Class<?> toss = Class.forName(
                    "fuzs.puzzleslib.common.api.event.v1.entity.player.ItemEntityEvents$Toss", true, game);
            Class<?> result = Class.forName("fuzs.puzzleslib.common.api.event.v1.core.EventResult", true, game);
            Object pass = result.getField("PASS").get(null);
            Object deny = result.getField("DENY").get(null);
            int[] received = {0};
            Object listener = Proxy.newProxyInstance(game, new Class<?>[] {toss}, (proxy, method, arguments) -> {
                if (!method.getName().equals("onItemToss") || arguments[0] != player) return pass;
                ItemStack removed = (ItemStack) arguments[1];
                if (!removed.is(Items.GOLD_INGOT)) return pass;
                require(removed.getCount() == 1, "Puzzles Lib saw the wrong removed stack");
                received[0]++;
                return deny;
            });
            eventApi.getMethod("register", Object.class)
                    .invoke(eventsClass.getField("ITEM_TOSS").get(null), listener);
            cancel = false;
            player.getInventory().setSelectedItem(new ItemStack(Items.GOLD_INGOT, 2));
            player.drop(false);
            require(received[0] == 1, "Puzzles Lib toss listener was not invoked once, got " + received[0]);
            require(events == 2, "Puzzles Lib's cancellation incorrectly reached the Forge toss");
            LoggerFactory.getLogger("forge_hello")
                    .info(
                            "[forge_drop_probe] Puzzles Lib cancelled before Forge toss; Puzzles cancelled slot count={}",
                            player.getInventory().getSelectedItem().getCount());
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Puzzles Lib toss API did not load", exception);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("[forge_drop_probe] " + message);
    }
}
