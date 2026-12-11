package com.example.forgeonneoforgelatesync;

import static com.example.forgeonneoforgelatesync.ForgeOnNeoForgeLateSync.LOGGER;
import static com.example.forgeonneoforgelatesync.ForgeOnNeoForgeLateSync.MOD_ID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.event.TickEvent;

/**
 * The client half of {@link ForgeOnNeoForgeLateSync}, loaded on a client only. Its construction reads {@code
 * Minecraft}, which makes a NeoForge client hold the mod back to {@code Minecraft}'s constructor (ADR-0051 54).
 */
final class LateSyncClient {

    /** How far from the player, in each direction, the client looks for the server's block. */
    private static final int REACH = 8;

    private static boolean loggedBefore;
    private static boolean loggedInWorld;
    private static boolean sawBlock;
    private static boolean sawItem;

    private LateSyncClient() {}

    static void construct() {
        LOGGER.info("[{}] client half constructed; Minecraft present: {}", MOD_ID, Minecraft.getInstance() != null);
        TickEvent.ClientTickEvent.Post.BUS.addListener(event -> tick());
    }

    private static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            if (!loggedBefore) {
                loggedBefore = true;
                LOGGER.info("[{}] client ids before joining: {}", MOD_ID, ForgeOnNeoForgeLateSync.ids());
            }
            return;
        }
        if (!loggedInWorld) {
            loggedInWorld = true;
            LOGGER.info("[{}] client ids in the world: {}", MOD_ID, ForgeOnNeoForgeLateSync.ids());
        }
        if (!sawBlock) {
            BlockPos found = findBlock(minecraft, player.blockPosition());
            if (found != null) {
                sawBlock = true;
                LOGGER.info(
                        "[{}] client sees the server's block: {}",
                        MOD_ID,
                        BuiltInRegistries.BLOCK.getKey(
                                minecraft.level.getBlockState(found).getBlock()));
            }
        }
        if (!sawItem) {
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                if (inventory.getItem(slot).getItem() == ForgeOnNeoForgeLateSync.ITEM.get()) {
                    sawItem = true;
                    LOGGER.info(
                            "[{}] client has the server's item: {}",
                            MOD_ID,
                            BuiltInRegistries.ITEM.getKey(
                                    inventory.getItem(slot).getItem()));
                    break;
                }
            }
        }
    }

    private static BlockPos findBlock(Minecraft minecraft, BlockPos center) {
        Block block = ForgeOnNeoForgeLateSync.BLOCK.get();
        for (BlockPos pos :
                BlockPos.betweenClosed(center.offset(-REACH, -REACH, -REACH), center.offset(REACH, REACH, REACH))) {
            if (minecraft.level.getBlockState(pos).getBlock() == block) {
                return pos.immutable();
            }
        }
        return null;
    }
}
