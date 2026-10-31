package com.example.compat.clientprobe;

import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/**
 * The common half of the client probe: an extended menu type with an integer as its opening data. The client half
 * ({@link ClientProbeClient}) opens it for the player in the world and checks that the client made the menu with that
 * data and opened its screen.
 */
public final class ClientProbeMod implements ModInitializer {

    static final String PREFIX = "[fabric_client_probe] ";
    static final Identifier MENU_ID = Identifier.fromNamespaceAndPath("fabric_client_probe", "sample");
    static final int OPENING_DATA = 42;

    /** The opening data the client-side menu was made with; -1 until then. */
    static final AtomicInteger CLIENT_DATA = new AtomicInteger(-1);

    // The stand-in ExtendedMenuType does not extend MenuType (see the stub); the real one does.
    @SuppressWarnings("unchecked")
    static final MenuType<SampleMenu> SAMPLE =
            (MenuType<SampleMenu>) (Object) new ExtendedMenuType<SampleMenu, Integer>(
                    (containerId, inventory, data) -> {
                        if (inventory.player.level().isClientSide()) {
                            CLIENT_DATA.set(data);
                        }
                        return new SampleMenu(containerId);
                    },
                    ByteBufCodecs.VAR_INT);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.MENU, MENU_ID, SAMPLE);
    }

    /** Opens the sample menu, with {@value #OPENING_DATA} as its opening data. */
    static final class SampleProvider implements ExtendedMenuProvider<Integer> {

        @Override
        public Integer getScreenOpeningData(ServerPlayer player) {
            return OPENING_DATA;
        }

        @Override
        public Component getDisplayName() {
            return Component.literal("Client probe");
        }

        @Override
        public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
            return new SampleMenu(containerId);
        }
    }

    /** A menu without slots. */
    static final class SampleMenu extends AbstractContainerMenu {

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
