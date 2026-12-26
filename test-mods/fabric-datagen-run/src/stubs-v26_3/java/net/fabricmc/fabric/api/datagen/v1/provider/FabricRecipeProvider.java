package net.fabricmc.fabric.api.datagen.v1.provider;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.world.item.crafting.Recipe;

/** Compile-time stand-in for Fabric API 0.165.0+26.3's {@code FabricRecipeProvider}; never packaged. */
public abstract class FabricRecipeProvider implements DataProvider {

    public FabricRecipeProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
        throw new UnsupportedOperationException("stub");
    }

    protected abstract RecipeProvider createRecipeProvider(
            HolderLookup.Provider registries,
            BootstrapContext<Recipe<?>> recipes,
            BootstrapContext<Advancement> advancements);

    @Override
    public CompletableFuture<?> run(CachedOutput output) {
        throw new UnsupportedOperationException("stub");
    }
}
