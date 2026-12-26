package com.example.compat.datagenrun;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricRecipeProvider;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;

/** A shapeless recipe, two sticks to a ladder, through Fabric API 0.165.0+26.3's recipe provider. */
final class SampleRecipes extends FabricRecipeProvider {

    SampleRecipes(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected RecipeProvider createRecipeProvider(
            HolderLookup.Provider registries,
            BootstrapContext<Recipe<?>> recipes,
            BootstrapContext<Advancement> advancements) {
        return new RecipeProvider(recipes, advancements) {
            @Override
            protected void buildRecipes() {
                shapeless(RecipeCategory.MISC, Items.LADDER)
                        .requires(Items.STICK, 2)
                        .unlockedBy("has_stick", has(Items.STICK))
                        .save(output, "fabric_datagen_run:ladder");
            }
        };
    }

    @Override
    public String getName() {
        return "fabric_datagen_run recipes";
    }
}
