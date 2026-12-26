package com.example.compat.menu;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationTargetException;
import java.util.OptionalInt;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/**
 * Fabric API's menu module: an extended menu type with an integer as its opening data, opened for a fake player once
 * the server has started, directly and wrapped in a {@code SimpleMenuProvider}. Each result is one log line. Fabric
 * API's {@code FakePlayer} refuses to open menus, so the mod calls {@code ServerPlayer}'s own {@code openMenu} on it; its
 * fake connection drops the packets.
 */
public final class MenuMod implements ModInitializer {

    private static final String PREFIX = "[fabric_menu] ";
    private static final Identifier ID = Identifier.fromNamespaceAndPath("fabric_menu", "sample");

    // The stand-in ExtendedMenuType does not extend MenuType (see the stub); the real one does.
    @SuppressWarnings("unchecked")
    private static final MenuType<SampleMenu> SAMPLE = (MenuType<SampleMenu>) (Object) new ExtendedMenuType<
            SampleMenu, Integer>((containerId, inventory, data) -> new SampleMenu(containerId), ByteBufCodecs.VAR_INT);

    private static int dataRequests;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.MENU, ID, SAMPLE);
        ServerLifecycleEvents.SERVER_STARTED.register(MenuMod::onServerStarted);
    }

    private static void onServerStarted(MinecraftServer server) {
        ServerPlayer player = fakePlayer(server.overworld());
        OptionalInt opened = openMenu(player, new SampleProvider());
        System.out.println(PREFIX + "openMenu with an ExtendedMenuProvider opened " + ID + ": "
                + (opened.isPresent() && player.containerMenu.getType() == SAMPLE));
        System.out.println(PREFIX + "screen opening data requests: " + dataRequests);
        player.closeContainer();
        openMenu(player, new SimpleMenuProvider(new SampleProvider(), Component.literal("Sample")));
        System.out.println(
                PREFIX + "screen opening data requests with a SimpleMenuProvider around it: " + dataRequests);
        player.closeContainer();
    }

    /** {@code ServerPlayer.openMenu(MenuProvider)}, past the fake player's override that opens nothing. */
    private static OptionalInt openMenu(ServerPlayer player, MenuProvider provider) {
        try {
            MethodHandle open = MethodHandles.privateLookupIn(player.getClass(), MethodHandles.lookup())
                    .findSpecial(
                            ServerPlayer.class,
                            "openMenu",
                            MethodType.methodType(OptionalInt.class, MenuProvider.class),
                            player.getClass());
            return (OptionalInt) open.invoke(player, provider);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("ServerPlayer.openMenu failed", e);
        }
    }

    /** Fabric API's {@code FakePlayer.get(ServerLevel)}, through reflection: no stub of a game class subclass. */
    private static ServerPlayer fakePlayer(ServerLevel level) {
        try {
            return (ServerPlayer) Class.forName("net.fabricmc.fabric.api.entity.FakePlayer")
                    .getMethod("get", ServerLevel.class)
                    .invoke(null, level);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("FakePlayer.get failed", e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Fabric API has no FakePlayer.get(ServerLevel)", e);
        }
    }

    private static final class SampleProvider implements ExtendedMenuProvider<Integer> {

        @Override
        public Integer getScreenOpeningData(ServerPlayer player) {
            dataRequests++;
            return 42;
        }

        @Override
        public Component getDisplayName() {
            return Component.literal("Sample");
        }

        @Override
        public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
            return new SampleMenu(containerId);
        }
    }

    private static final class SampleMenu extends AbstractContainerMenu {

        SampleMenu(int containerId) {
            super(SAMPLE, containerId);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }
}
