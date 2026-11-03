package dev.plexusmodloader.game.layer.v1_20_1.client;

import java.util.List;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;

/**
 * Creative tab paging for Minecraft 1.20.1.
 */
public final class CreativeTabPaging {

    private CreativeTabPaging() {}

    /**
     * Replaces {@code CreativeModeTabs.tabs()} in the creative screen's tab loops.
     */
    public static List<CreativeModeTab> onListTabs() {
        return CreativeModeTabs.tabs();
    }

    /** Before the return of {@code CreativeModeInventoryScreen.init()}. */
    public static void onScreenInit(CreativeModeInventoryScreen screen) {}
}
