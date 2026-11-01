package com.example.compat.customfluid;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.registry.fluid.EntityFluidInteractionRegistry;
import net.fabricmc.fabric.api.registry.fluid.FluidBehavior;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;

/**
 * Registers a fluid of its own, sludge, with its liquid block and a Fabric API fluid behaviour in which entities drown.
 * Once the server has started, it fills a pool with sludge, puts a pig without AI in it with its eyes in the sludge, and
 * after 3 ticks names the pig's air supply as the game left it. Each result is one log line.
 */
public final class CustomFluidMod implements ModInitializer {

    static final String NAMESPACE = "fabric_custom_fluid";
    private static final String PREFIX = "[fabric_custom_fluid] ";
    private static final TagKey<Fluid> SLUDGE_TAG =
            TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath(NAMESPACE, "sludge"));
    private static final int TICKS = 3;

    static SludgeFluid.Source source;
    static SludgeFluid.Flowing flowing;
    static Block block;

    private static Pig pig;
    private static int ticksLeft = -1;

    @Override
    public void onInitialize() {
        source = Registry.register(
                BuiltInRegistries.FLUID,
                Identifier.fromNamespaceAndPath(NAMESPACE, "sludge"),
                new SludgeFluid.Source());
        flowing = Registry.register(
                BuiltInRegistries.FLUID,
                Identifier.fromNamespaceAndPath(NAMESPACE, "flowing_sludge"),
                new SludgeFluid.Flowing());
        ResourceKey<Block> blockKey =
                ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NAMESPACE, "sludge"));
        block = Registry.register(
                BuiltInRegistries.BLOCK,
                blockKey,
                new LiquidBlock(
                        source,
                        BlockBehaviour.Properties.of()
                                .setId(blockKey)
                                .noCollision()
                                .strength(100.0F)
                                .noLootTable()
                                .liquid()
                                .replaceable()) {});
        EntityFluidInteractionRegistry.register(
                SLUDGE_TAG,
                FluidBehavior.simple().enableDrowning(true).makeMobsFloat(false).build());
        ServerLifecycleEvents.SERVER_STARTED.register(CustomFluidMod::onServerStarted);
        ServerTickEvents.END_SERVER_TICK.register(CustomFluidMod::onEndTick);
    }

    private static void onServerStarted(MinecraftServer server) {
        ServerLevel level = server.overworld();
        level.getChunk(0, 0);
        BlockPos center = new BlockPos(9, level.getMinY() + 200, 9);
        // A stone basin three blocks deep, filled with sludge sources.
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = -1; y <= 3; y++) {
                    BlockPos pos = center.offset(x, y, z);
                    boolean wall = y == -1 || Math.abs(x) == 2 || Math.abs(z) == 2;
                    level.setBlockAndUpdate(pos, wall ? Blocks.STONE.defaultBlockState() : block.defaultBlockState());
                }
            }
        }
        pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
        pig.setNoAi(true);
        pig.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
        level.addFreshEntity(pig);
        System.out.println(PREFIX + "pig air supply before: " + pig.getAirSupply() + " of " + pig.getMaxAirSupply());
        ticksLeft = TICKS;
    }

    private static void onEndTick(MinecraftServer server) {
        if (ticksLeft < 0 || --ticksLeft > 0) {
            return;
        }
        ticksLeft = -1;
        System.out.println(PREFIX + "pig eyes in fabric_custom_fluid:sludge: " + pig.isEyeInFluid(SLUDGE_TAG));
        System.out.println(PREFIX + "pig lost air in sludge after " + TICKS + " ticks: "
                + (pig.getAirSupply() < pig.getMaxAirSupply()));
        pig.discard();
    }
}
