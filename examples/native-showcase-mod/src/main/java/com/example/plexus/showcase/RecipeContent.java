package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.recipe.RecipeKind;
import dev.plexusmodloader.api.recipe.RecipeLookup;
import dev.plexusmodloader.api.recipe.RecipeResult;
import dev.plexusmodloader.api.resource.ResourceId;
import java.util.List;

/** Recipe lookup: what a crafting grid, a furnace, and a stonecutter make from an input. */
final class RecipeContent {

    private static final ResourceId AIR = ResourceId.minecraft("air");

    private RecipeContent() {}

    static void registerTests(GameTestRegistrar tests) {
        TestArea area = new TestArea(1, 1, 1);

        tests.register("recipe_lookup_crafting", 5, area, test -> {
            RecipeLookup recipes = test.world().recipes();
            ResourceId planks = ResourceId.minecraft("oak_planks");
            RecipeResult table = recipes.craft(2, 2, List.of(planks, planks, planks, planks))
                    .orElseThrow(() -> new AssertionError("four planks craft a table"));
            test.assertTrue(
                    table.item().equals(ResourceId.minecraft("crafting_table")) && table.count() == 1,
                    "four planks make one crafting table: " + table);
            // A shapeless recipe: one log makes planks, and the grid may be larger than the recipe.
            RecipeResult made = recipes.craft(
                            3, 3, List.of(ResourceId.minecraft("oak_log"), AIR, AIR, AIR, AIR, AIR, AIR, AIR, AIR))
                    .orElseThrow(() -> new AssertionError("a log crafts planks"));
            test.assertTrue(made.item().equals(planks) && made.count() == 4, "one log makes four oak planks: " + made);
            test.assertTrue(
                    recipes.craft(1, 1, List.of(ResourceId.minecraft("dirt"))).isEmpty(), "dirt crafts nothing alone");
            boolean refused = false;
            try {
                recipes.craft(2, 2, List.of(planks));
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            test.assertTrue(refused, "a wrong item count is refused");
            test.succeed();
        });

        tests.register("recipe_lookup_cooking", 5, area, test -> {
            RecipeLookup recipes = test.world().recipes();
            ResourceId ore = ResourceId.minecraft("iron_ore");
            ResourceId ingot = ResourceId.minecraft("iron_ingot");
            test.assertTrue(
                    recipes.process(RecipeKind.SMELTING, ore)
                            .map(RecipeResult::item)
                            .filter(ingot::equals)
                            .isPresent(),
                    "a furnace smelts iron ore to an iron ingot");
            test.assertTrue(
                    recipes.process(RecipeKind.BLASTING, ore)
                            .map(RecipeResult::item)
                            .filter(ingot::equals)
                            .isPresent(),
                    "a blast furnace does too");
            ResourceId cooked = ResourceId.minecraft("cooked_beef");
            test.assertTrue(
                    recipes.process(RecipeKind.SMOKING, ResourceId.minecraft("beef"))
                            .map(RecipeResult::item)
                            .filter(cooked::equals)
                            .isPresent(),
                    "a smoker cooks beef");
            test.assertTrue(
                    recipes.process(RecipeKind.CAMPFIRE_COOKING, ResourceId.minecraft("beef"))
                            .map(RecipeResult::item)
                            .filter(cooked::equals)
                            .isPresent(),
                    "a campfire cooks beef");
            test.assertTrue(
                    recipes.process(RecipeKind.SMELTING, ResourceId.minecraft("diamond"))
                            .isEmpty(),
                    "nothing smelts a diamond");
            test.assertTrue(
                    recipes.process(RecipeKind.STONECUTTING, ResourceId.minecraft("stone"))
                            .isPresent(),
                    "the stonecutter cuts stone");
            test.succeed();
        });

        tests.register("recipe_lookup_by_result", 5, area, test -> {
            RecipeLookup recipes = test.world().recipes();
            ResourceId planks = ResourceId.minecraft("oak_planks");
            List<RecipeResult> makePlanks = recipes.producing(planks);
            test.assertTrue(
                    makePlanks.stream()
                            .anyMatch(recipe -> recipe.recipeId().path().equals("oak_planks")
                                    && recipe.count() == 4
                                    && recipe.item().equals(planks)),
                    "the oak planks recipe makes four planks: " + makePlanks);

            // The same item from several machines: the crafting table, the furnace, and the blast furnace.
            ResourceId ingot = ResourceId.minecraft("iron_ingot");
            List<RecipeResult> makeIngots = recipes.producing(ingot);
            test.assertTrue(makeIngots.size() >= 3, "iron ingots have several recipes: " + makeIngots);
            test.assertTrue(
                    makeIngots.stream().allMatch(recipe -> recipe.item().equals(ingot)),
                    "every entry makes the asked item: " + makeIngots);
            test.assertTrue(
                    makeIngots.stream()
                            .anyMatch(recipe -> recipe.recipeId().path().contains("blasting")),
                    "a blasting recipe is listed: " + makeIngots);
            List<String> sorted = makeIngots.stream()
                    .map(recipe -> recipe.recipeId().toString())
                    .sorted()
                    .toList();
            test.assertTrue(
                    sorted.equals(makeIngots.stream()
                            .map(recipe -> recipe.recipeId().toString())
                            .toList()),
                    "the list is sorted by recipe ID: " + makeIngots);

            test.assertTrue(recipes.producing(ResourceId.minecraft("bedrock")).isEmpty(), "no recipe makes bedrock");
            boolean refused = false;
            try {
                recipes.producing(ResourceId.of("native_showcase", "no_such_item"));
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            test.assertTrue(refused, "an item that is not registered is refused");
            test.succeed();
        });

        tests.register("recipe_list_and_ingredients", 5, area, test -> {
            RecipeLookup recipes = test.world().recipes();
            List<ResourceId> all = recipes.all();
            test.assertTrue(all.size() > 100, "the game ships hundreds of recipes: " + all.size());
            test.assertTrue(
                    all.stream().anyMatch(id -> id.equals(ResourceId.minecraft("stick"))), "minecraft:stick is listed");

            // Shaped: two planks in a column make sticks; both slots accept some planks.
            List<List<ResourceId>> stick = recipes.ingredients(ResourceId.minecraft("stick"))
                    .orElseThrow(() -> new AssertionError("minecraft:stick has ingredients"));
            test.assertTrue(stick.size() == 2, "the stick recipe has two slots: " + stick);
            test.assertTrue(
                    stick.get(0).contains(ResourceId.minecraft("oak_planks")), "the slots accept oak planks: " + stick);

            // One slot with one item: the furnace recipe of raw iron.
            List<List<ResourceId>> smelt = recipes.ingredients(
                            ResourceId.minecraft("iron_ingot_from_smelting_iron_ore"))
                    .orElseThrow(() -> new AssertionError("the iron ore smelting recipe has an ingredient"));
            test.assertTrue(
                    smelt.size() == 1 && smelt.get(0).contains(ResourceId.minecraft("iron_ore")),
                    "iron ore is smelted: " + smelt);

            test.assertTrue(
                    recipes.ingredients(ResourceId.of("native_showcase", "no_such_recipe"))
                            .isEmpty(),
                    "an unknown recipe has no ingredients");
            test.succeed();
        });
    }
}
