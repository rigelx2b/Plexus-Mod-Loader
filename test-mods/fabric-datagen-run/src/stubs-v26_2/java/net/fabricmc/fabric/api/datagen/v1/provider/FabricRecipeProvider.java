package net.fabricmc.fabric.api.datagen.v1.provider;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;

/** Compile-time stand-in for Fabric API 0.161.0+26.2's {@code FabricRecipeProvider}; never packaged. */
public abstract class FabricRecipeProvider implements DataProvider {

    public FabricRecipeProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
        throw new UnsupportedOperationException("stub");
    }

    protected abstract RecipeProvider createRecipeProvider(HolderLookup.Provider registries, RecipeOutput output);

    @Override
    public CompletableFuture<?> run(CachedOutput output) {
        throw new UnsupportedOperationException("stub");
    }
}
