package com.example.compat.oxidizable;

import java.lang.reflect.InvocationTargetException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.registry.OxidizableBlocksRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Uses the part of Fabric API's content registries that every supported version keeps: stone oxidizes into cobblestone
 * and sandstone waxes into smooth sandstone. Once the server has started, the game's weathering lookups name the next
 * stage of stone and the first stage of cobblestone (the one a lightning strike goes back to), and a fake player scrapes
 * cobblestone with an axe, waxes sandstone with a honeycomb and scrapes the wax off smooth sandstone, through the game's
 * own item code. Each result is one log line.
 */
public final class OxidizableBlocksMod implements ModInitializer {

    private static final String PREFIX = "[fabric_oxidizable_blocks] ";

    @Override
    public void onInitialize() {
        OxidizableBlocksRegistry.registerNextStage(Blocks.STONE, Blocks.COBBLESTONE);
        OxidizableBlocksRegistry.registerWaxable(Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE);
        ServerLifecycleEvents.SERVER_STARTED.register(OxidizableBlocksMod::onServerStarted);
    }

    private static void onServerStarted(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(3, level.getMinY() + 200, 9);
        System.out.println(PREFIX + "next weathering stage of minecraft:stone: "
                + WeatheringCopper.getNext(Blocks.STONE)
                        .map(OxidizableBlocksMod::name)
                        .orElse("none"));
        System.out.println(PREFIX + "first weathering stage of minecraft:cobblestone: "
                + name(WeatheringCopper.getFirst(Blocks.COBBLESTONE)));
        ServerPlayer player = fakePlayer(level);
        System.out.println(PREFIX + "iron axe on minecraft:cobblestone leaves "
                + useOn(level, player, Items.IRON_AXE, pos, Blocks.COBBLESTONE));
        System.out.println(PREFIX + "honeycomb on minecraft:sandstone leaves "
                + useOn(level, player, Items.HONEYCOMB, pos.east(2), Blocks.SANDSTONE));
        System.out.println(PREFIX + "iron axe on minecraft:smooth_sandstone leaves "
                + useOn(level, player, Items.IRON_AXE, pos.east(4), Blocks.SMOOTH_SANDSTONE));
    }

    /** Places the block with air above it, has the player use the item on its top face, and names what is left. */
    private static String useOn(ServerLevel level, ServerPlayer player, Item item, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
        ItemStack stack = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(
                player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
        return name(level.getBlockState(pos).getBlock());
    }

    private static String name(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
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
}
