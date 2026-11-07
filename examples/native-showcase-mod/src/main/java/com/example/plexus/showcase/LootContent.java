package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.event.EventRegistry;
import dev.plexusmodloader.api.event.loot.LootEvents;
import dev.plexusmodloader.api.event.loot.LootPool;
import dev.plexusmodloader.api.event.loot.LootTableEdits;
import dev.plexusmodloader.api.inventory.ItemStackView;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.world.BlockPos;
import java.util.List;

/** Loot table modification: the bonus chest loses its logs and gets two sparks. */
final class LootContent {

    private static final ResourceId BONUS_CHEST = ResourceId.minecraft("chests/spawn_bonus_chest");

    /** The items of the last bonus chest roll, as the listener left them. */
    private static volatile List<ItemStackView> lastRoll = List.of();

    private LootContent() {}

    static void declare(EventRegistry events) {
        events.register(LootEvents.MODIFY, (table, drops) -> {
            if (table.equals(BONUS_CHEST)) {
                drops.removeIf(stack -> stack.item().path().endsWith("_log"));
                drops.add(NativeShowcaseMod.SPARK, 2);
            }
        });
        // Ready-made edits: a pool of 3 to 4 star fruit (weight 1) that a second edit turns into glow blocks, and a
        // third
        // that removes the stone axe. They run in this order, before the recorder below.
        events.register(
                LootEvents.MODIFY,
                LootTableEdits.addPool(
                        BONUS_CHEST, LootPool.single(new LootPool.Entry(NativeShowcaseMod.STAR_FRUIT, 1, 3, 4))));
        events.register(
                LootEvents.MODIFY,
                LootTableEdits.replaceItem(BONUS_CHEST, NativeShowcaseMod.STAR_FRUIT, NativeShowcaseMod.GLOW_BLOCK));
        events.register(LootEvents.MODIFY, LootTableEdits.removeItem(BONUS_CHEST, ResourceId.minecraft("stone_axe")));
        events.register(LootEvents.MODIFY, (table, drops) -> {
            if (table.equals(BONUS_CHEST)) {
                lastRoll = drops.items();
            }
        });
    }

    static void registerTests(GameTestRegistrar tests) {
        tests.register("loot_modify_bonus_chest", 10, new TestArea(1, 2, 1), test -> {
            BlockPos at = test.absolute(BlockPos.of(0, 1, 0));
            lastRoll = List.of();
            // loot spawn rolls the table and drops one item entity per stack.
            test.runCommand(
                    "loot spawn " + at.x() + " " + at.y() + " " + at.z() + " loot minecraft:chests/spawn_bonus_chest");
            List<ItemStackView> rolled = lastRoll;
            test.assertTrue(!rolled.isEmpty(), "the listener saw the roll of the bonus chest table");
            int sparks = rolled.stream()
                    .filter(stack -> stack.item().equals(NativeShowcaseMod.SPARK))
                    .mapToInt(ItemStackView::count)
                    .sum();
            test.assertTrue(sparks == 2, "the listener added two sparks: " + rolled);
            test.assertTrue(
                    rolled.stream().noneMatch(stack -> stack.item().path().endsWith("_log")),
                    "the listener removed the logs: " + rolled);
            int glow = rolled.stream()
                    .filter(stack -> stack.item().equals(NativeShowcaseMod.GLOW_BLOCK))
                    .mapToInt(ItemStackView::count)
                    .sum();
            test.assertTrue(
                    glow >= 3 && glow <= 4, "the added pool gave 3 to 4 items, replaced by glow blocks: " + rolled);
            test.assertTrue(
                    rolled.stream().noneMatch(stack -> stack.item().equals(NativeShowcaseMod.STAR_FRUIT)),
                    "no star fruit is left after the replacement: " + rolled);
            test.assertTrue(
                    rolled.stream().noneMatch(stack -> stack.item().equals(ResourceId.minecraft("stone_axe"))),
                    "the stone axe was removed: " + rolled);
            test.assertTrue(rolled.size() > 2, "the other loot of the table is kept: " + rolled);
            long spawned = test.world().entitiesNear(at.x() + 0.5, at.y() + 0.5, at.z() + 0.5, 3).stream()
                    .filter(entity -> entity.type().equals(ResourceId.minecraft("item")))
                    .count();
            test.assertTrue(
                    spawned == rolled.size(), "the game dropped the edited items: " + spawned + " of " + rolled.size());
            test.succeed();
        });
    }
}
