package com.example.plexus.showcase;

import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.devtools.gametest.TestArea;
import dev.plexusmodloader.api.entity.LivingEntityView;
import dev.plexusmodloader.api.entity.PlayerView;
import dev.plexusmodloader.api.event.EventRegistry;
import dev.plexusmodloader.api.event.entity.EntityEvents;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.world.BlockPos;

/** Combat events: who killed whom. */
final class CombatContent {

    private static final ResourceId CHICKEN = ResourceId.minecraft("chicken");

    /** The last kill of a chicken, as "killer type -> victim type"; empty before the first. */
    private static volatile String lastChickenKill = "";

    private CombatContent() {}

    static void declare(EventRegistry events) {
        events.register(EntityEvents.KILLED_OTHER, (killer, victim, damage) -> {
            if (victim.type().equals(CHICKEN)) {
                lastChickenKill = killer.type() + " -> " + victim.type();
            }
        });
    }

    static void registerTests(GameTestRegistrar tests) {
        BlockPos ground = BlockPos.of(0, 1, 0);
        tests.register("killed_other_names_the_killer", 20, new TestArea(3, 4, 3), test -> {
            test.setBlock(ground, ResourceId.minecraft("stone"));
            PlayerView player = test.createMockServerPlayer();
            BlockPos at = test.absolute(ground.offset(0, 1, 0));
            LivingEntityView chicken =
                    (LivingEntityView) test.world().spawnEntity(CHICKEN, at.x() + 0.5, at.y(), at.z() + 0.5);
            chicken.setHealth(0.1f);
            lastChickenKill = "";
            test.attackEntity(player, chicken);
            test.assertTrue(!chicken.isAlive(), "the blow killed the chicken");
            test.assertTrue(
                    lastChickenKill.equals("minecraft:player -> minecraft:chicken"),
                    "the event named the player as the killer: '" + lastChickenKill + "'");
            // A death without a causing entity is not a kill by another entity.
            LivingEntityView other =
                    (LivingEntityView) test.world().spawnEntity(CHICKEN, at.x() + 1.5, at.y(), at.z() + 0.5);
            lastChickenKill = "";
            other.hurt(ResourceId.minecraft("generic_kill"), 1000);
            test.assertTrue(
                    lastChickenKill.isEmpty(), "no killer for a death without a cause: '" + lastChickenKill + "'");
            test.succeed();
        });
    }
}
