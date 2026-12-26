package net.fabricmc.fabric.api.datagen.v1.provider;

import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.loot.LootTableSubProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.level.storage.loot.LootTable;

/** Compile-time stand-in for Fabric API 0.165.0+26.3's {@code SimpleFabricLootTableSubProvider}; never packaged. */
public abstract class SimpleFabricLootTableSubProvider implements DataProvider, LootTableSubProvider {

    public SimpleFabricLootTableSubProvider(
            FabricPackOutput output,
            CompletableFuture<HolderLookup.Provider> registryLookupFuture,
            ContextKeySet contextParamSet) {
        throw new UnsupportedOperationException("stub");
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        throw new UnsupportedOperationException("stub");
    }

    public abstract void generate(BiConsumer<ResourceKey<LootTable>, LootTable.Builder> output);

    @Override
    public void run() {
        throw new UnsupportedOperationException("stub");
    }

    @Override
    public String getName() {
        throw new UnsupportedOperationException("stub");
    }
}
