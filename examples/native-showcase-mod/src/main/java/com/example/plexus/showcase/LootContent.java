package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.event.EventRegistry;
import dev.plexusmodloader.api.event.loot.LootEvents;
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
