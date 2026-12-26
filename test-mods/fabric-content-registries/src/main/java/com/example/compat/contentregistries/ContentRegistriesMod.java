package com.example.compat.contentregistries;

import java.lang.reflect.InvocationTargetException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.registry.CompostableRegistry;
import net.fabricmc.fabric.api.registry.FuelValueEvents;
import net.fabricmc.fabric.api.registry.StrippableBlockRegistry;
import net.fabricmc.fabric.api.registry.TillableBlockRegistry;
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
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Uses Fabric API's content registries in mod initialisation: a stick fills a composter layer, a bone burns for 1600
 * ticks, an axe strips a bone block into basalt and a hoe tills clay into farmland. Once the server has started, the
 * game's own code does each of them (the composter, the server's fuel values, a fake player's axe and hoe), so the
 * lines show what a player would see, not what the registries hold. Each result is one log line.
 */
public final class ContentRegistriesMod implements ModInitializer {

    private static final String PREFIX = "[fabric_content_registries] ";

    @Override
    public void onInitialize() {
        CompostableRegistry.INSTANCE.add(Items.STICK, 1.0F);
        FuelValueEvents.BUILD.register((builder, context) -> builder.add(Items.BONE, 1600));
        StrippableBlockRegistry.register(Blocks.BONE_BLOCK, Blocks.BASALT);
        TillableBlockRegistry.register(Blocks.CLAY, context -> true, Blocks.FARMLAND.defaultBlockState());
        ServerLifecycleEvents.SERVER_STARTED.register(ContentRegistriesMod::onServerStarted);
    }

    private static void onServerStarted(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(3, level.getMinY() + 200, 3);
        BlockState composter = ComposterBlock.insertItem(
                null, Blocks.COMPOSTER.defaultBlockState(), level, new ItemStack(Items.STICK), pos);
        System.out.println(PREFIX + "composter level after a stick: " + composter.getValue(ComposterBlock.LEVEL));
        System.out.println(PREFIX + "burn duration of minecraft:bone: "
                + server.fuelValues().burnDuration(new ItemStack(Items.BONE)));
        ServerPlayer player = fakePlayer(level);
        System.out.println(PREFIX + "iron axe on minecraft:bone_block leaves "
                + useOn(level, player, Items.IRON_AXE, pos.east(2), Blocks.BONE_BLOCK));
        System.out.println(PREFIX + "iron hoe on minecraft:clay leaves "
                + useOn(level, player, Items.IRON_HOE, pos.east(4), Blocks.CLAY));
    }

    /** Places the block with air above it, has the player use the tool on its top face, and names what is left. */
    private static String useOn(ServerLevel level, ServerPlayer player, Item tool, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
        ItemStack stack = new ItemStack(tool);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(
                player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
        return BuiltInRegistries.BLOCK
                .getKey(level.getBlockState(pos).getBlock())
                .toString();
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
