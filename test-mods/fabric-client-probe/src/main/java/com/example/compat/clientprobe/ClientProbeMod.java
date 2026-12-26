package com.example.compat.clientprobe;

import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The common half of the client probe: an extended menu type with an integer as its opening data, and a tool that lets
 * block breaking go on when the held stack changes ({@code FabricItem.allowContinuingBlockBreaking}). The client half
 * ({@link ClientProbeClient}) opens the menu for the player in the world and checks that the client made it with that
 * data and opened its screen, and asks the client's game mode whether breaking goes on with the tool.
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

    static final ResourceKey<Item> TOOL_KEY =
            ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("fabric_client_probe", "tool"));
    static Item tool;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.MENU, MENU_ID, SAMPLE);
        tool = Registry.register(
                BuiltInRegistries.ITEM, TOOL_KEY, new ContinuingTool(new Item.Properties().setId(TOOL_KEY)));
    }

    /** A tool that lets breaking go on when the held stack changes, as a charging drill of a Fabric mod would. */
    static final class ContinuingTool extends Item {

        ContinuingTool(Properties properties) {
            super(properties);
        }

        // Overrides FabricItem.allowContinuingBlockBreaking, which Fabric API's item module injects into Item.
        public boolean allowContinuingBlockBreaking(Player player, ItemStack oldStack, ItemStack newStack) {
            return true;
        }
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
