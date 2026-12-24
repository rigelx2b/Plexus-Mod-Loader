package com.example.compat.fluidonly;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * Registers a fluid and its liquid block without Fabric API. Next to NeoForge 26.1 such a fluid has no NeoForge fluid
 * type, which Plexus Mod Loader has to allow for when it registers Forge mods' fluid models.
 */
public final class FluidOnlyMod implements ModInitializer {

    private static final String NAMESPACE = "fabric_fluid_only";

    static SludgeFluid.Source source;
    static SludgeFluid.Flowing flowing;
    static Block block;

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
        System.out.println("[fabric_fluid_only] registered a fluid");
    }
}
