package net.fabricmc.fabric.api.datagen.v1.provider;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.loot.LootTableSubProvider;
import net.minecraft.util.context.ContextKeySet;

/** Compile-time stand-in for Fabric API's {@code SimpleFabricLootTableSubProvider}; never packaged. */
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

    @Override
    public String getName() {
        throw new UnsupportedOperationException("stub");
    }
}
