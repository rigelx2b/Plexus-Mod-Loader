package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.entity.PlayerView;
import dev.plexusmodloader.api.inventory.ItemStackRef;
import dev.plexusmodloader.api.resource.ResourceId;
import java.util.List;
import java.util.Map;

/** Data the game keeps on every item stack: enchantments, lore, unbreakable, custom model data. */
final class StackDataContent {

    private static final ResourceId SHARPNESS = ResourceId.minecraft("sharpness");
    private static final ResourceId UNBREAKING = ResourceId.minecraft("unbreaking");

    private StackDataContent() {}

    static void registerTests(GameTestRegistrar tests) {
        tests.register("stack_data_enchantments_lore_unbreakable_model", test -> {
            PlayerView player = test.createMockPlayer();
            player.give(ResourceId.minecraft("diamond_sword"), 1);
            ItemStackRef sword = player.mainHandStack();

            test.assertTrue(sword.enchantments().isEmpty(), "a new sword has no enchantments");
            sword.setEnchantment(SHARPNESS, 3);
            sword.setEnchantment(UNBREAKING, 2);
            test.assertTrue(
                    sword.enchantments().equals(Map.of(SHARPNESS, 3, UNBREAKING, 2)),
                    "both enchantments read back: " + sword.enchantments());
            sword.setEnchantment(SHARPNESS, 0);
            test.assertTrue(
                    sword.enchantments().equals(Map.of(UNBREAKING, 2)),
                    "level 0 removes an enchantment: " + sword.enchantments());
            boolean refused = false;
            try {
                sword.setEnchantment(ResourceId.of("native_showcase", "no_such_enchantment"), 1);
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            test.assertTrue(refused, "an enchantment that is not registered is refused");

            test.assertTrue(sword.lore().isEmpty(), "a new sword has no lore");
            sword.setLore(List.of("first line", "second line"));
            test.assertTrue(
                    player.inventory().stackAt(0).lore().equals(List.of("first line", "second line")),
                    "lore reads back through another reference: " + sword.lore());
            sword.setLore(List.of());
            test.assertTrue(sword.lore().isEmpty(), "an empty list removes the lore");

            test.assertTrue(!sword.unbreakable(), "a new sword breaks");
            sword.setUnbreakable(true);
            test.assertTrue(sword.unbreakable(), "the sword is unbreakable now");
            sword.setUnbreakable(false);
            test.assertTrue(!sword.unbreakable(), "and breakable again");

            test.assertTrue(sword.customModelData().isEmpty(), "a new sword has no custom model data");
            sword.setCustomModelData(7);
            test.assertTrue(sword.customModelData().orElse(-1) == 7, "custom model data reads back as 7");
            sword.setCustomModelData(null);
            test.assertTrue(sword.customModelData().isEmpty(), "null removes the custom model data");
            test.succeed();
        });
    }
}
