package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.event.EventRegistry;
import dev.plexusmodloader.api.event.entity.EntityEvents;
import dev.plexusmodloader.api.event.entity.EquipmentSlotName;
import dev.plexusmodloader.api.inventory.ItemStackView;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.world.BlockPos;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Equipment change events: what an armor stand wears and takes off is reported with the slot and both stacks. */
final class EquipmentChangeContent {

    private static final List<String> SEEN = Collections.synchronizedList(new ArrayList<>());

    private EquipmentChangeContent() {}

    static void declare(EventRegistry events) {
        events.register(
                EntityEvents.EQUIPMENT_CHANGED,
                (entity, slot, from, to) -> SEEN.add(entity.type() + " " + slot + " " + from + " -> " + to));
    }

    static void registerTests(GameTestRegistrar tests) {
        tests.register("equipment_changed_event_reports_slot_and_stacks", 10, new TestArea(1, 2, 1), test -> {
            BlockPos at = test.absolute(BlockPos.of(0, 1, 0));
            String where = at.x() + " " + at.y() + " " + at.z();
            test.runCommand("summon minecraft:armor_stand " + where);
            SEEN.clear();
            String stand = "@e[type=minecraft:armor_stand,x=" + at.x() + ",y=" + at.y() + ",z=" + at.z()
                    + ",distance=..3,limit=1]";
            test.runCommand("item replace entity " + stand + " armor.head with minecraft:iron_helmet");
            ItemStackView helmet = new ItemStackView(ResourceId.minecraft("iron_helmet"), 1);
            test.assertTrue(
                    SEEN.contains("minecraft:armor_stand " + EquipmentSlotName.HEAD + " " + ItemStackView.EMPTY + " -> "
                            + helmet),
                    "putting on a helmet is reported: " + SEEN);
            SEEN.clear();
            test.runCommand("item replace entity " + stand + " armor.head with minecraft:air");
            test.assertTrue(
                    SEEN.contains("minecraft:armor_stand " + EquipmentSlotName.HEAD + " " + helmet + " -> "
                            + ItemStackView.EMPTY),
                    "taking it off is reported: " + SEEN);
            SEEN.clear();
            test.runCommand("item replace entity " + stand + " weapon.mainhand with minecraft:stick");
            test.assertTrue(
                    SEEN.stream().anyMatch(line -> line.contains(" " + EquipmentSlotName.MAINHAND + " ")),
                    "a hand item is reported with its slot: " + SEEN);
            test.runCommand("kill " + stand);
            test.succeed();
        });
    }
}
