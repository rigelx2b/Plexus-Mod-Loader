package dev.plexusmodloader.game.layer.v1_21_11;

import dev.plexusmodloader.api.recipe.RecipeKind;
import dev.plexusmodloader.api.recipe.RecipeLookup;
import dev.plexusmodloader.api.recipe.RecipeResult;
import dev.plexusmodloader.api.resource.ResourceId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;

/** {@link RecipeLookup} over the server's recipe manager (1.21.11: the manager hangs off the level as {@code recipeAccess()}). */
final class Recipes implements RecipeLookup {

    private final ServerLevel level;

    Recipes(ServerLevel level) {
        this.level = level;
    }

    @Override
    public Optional<RecipeResult> craft(int width, int height, List<ResourceId> items) {
        if (width < 1 || width > 3 || height < 1 || height > 3 || items.size() != width * height) {
            throw new IllegalArgumentException(
                    "A " + width + "x" + height + " grid needs " + width * height + " items, not " + items.size());
        }
        List<ItemStack> stacks = new ArrayList<>(items.size());
        for (ResourceId item : items) {
            stacks.add(new ItemStack(Views.item(item)));
        }
        CraftingInput grid = CraftingInput.of(width, height, stacks);
        return level.recipeAccess()
                .getRecipeFor(RecipeType.CRAFTING, grid, level)
                .map(holder -> result(holder, grid));
    }

    @Override
    public Optional<RecipeResult> process(RecipeKind kind, ResourceId input) {
        SingleRecipeInput single = new SingleRecipeInput(new ItemStack(Views.item(input)));
        return switch (kind) {
            case SMELTING -> single(RecipeType.SMELTING, single);
            case BLASTING -> single(RecipeType.BLASTING, single);
            case SMOKING -> single(RecipeType.SMOKING, single);
            case CAMPFIRE_COOKING -> single(RecipeType.CAMPFIRE_COOKING, single);
            case STONECUTTING -> single(RecipeType.STONECUTTING, single);
        };
    }

    private <T extends Recipe<SingleRecipeInput>> Optional<RecipeResult> single(
            RecipeType<T> type, SingleRecipeInput input) {
        return level.recipeAccess().getRecipeFor(type, input, level).map(holder -> result(holder, input));
    }

    private <I extends RecipeInput> RecipeResult result(RecipeHolder<? extends Recipe<I>> holder, I input) {
        ItemStack made = holder.value().assemble(input, level.registryAccess());
        return new RecipeResult(
                Views.id(holder.id().identifier()),
                Views.id(BuiltInRegistries.ITEM.getKey(made.getItem())),
                Math.max(1, made.getCount()));
    }
}
