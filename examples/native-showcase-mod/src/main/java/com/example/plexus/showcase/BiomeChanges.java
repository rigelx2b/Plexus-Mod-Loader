package com.example.plexus.showcase;

import dev.plexusmodloader.api.content.entity.MobCategory;
import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.world.BlockPos;
import dev.plexusmodloader.api.worldgen.BiomeSelector;
import dev.plexusmodloader.api.worldgen.BiomeSpawn;
import dev.plexusmodloader.api.worldgen.WorldgenRegistrar;
import java.util.List;

/**
 * Changes to the game's own biomes. The glow ore feature is added in {@link NativeShowcaseMod}; this adds a natural
 * spawn of a vanilla mob that no overworld biome of the test worlds spawns, and one of a mob that does not exist.
 */
final class BiomeChanges {

    private static final ResourceId OCELOT = ResourceId.minecraft("ocelot");

    private BiomeChanges() {}

    static void declare(WorldgenRegistrar worldgen) {
        BiomeSelector overworld = BiomeSelector.tag(ResourceId.minecraft("is_overworld"));
        worldgen.addSpawn(overworld, new BiomeSpawn(MobCategory.CREATURE, OCELOT, 5, 1, 2));
        // A mob of a mod that is not installed: logged with PLEXUS-WORLDGEN-006 and skipped, the server still starts.
        worldgen.addSpawn(
                overworld, new BiomeSpawn(MobCategory.CREATURE, ResourceId.of("not_installed", "ghost"), 5, 1, 2));
    }

    static void registerTests(GameTestRegistrar tests) {
        tests.register("biome_gets_spawn_of_any_entity_type", test -> {
            BlockPos at = test.absolute(BlockPos.of(0, 1, 0));
            List<ResourceId> creatures = test.world().naturalSpawns(at, MobCategory.CREATURE);
            test.assertTrue(creatures.contains(OCELOT), test.world().biomeAt(at) + " now spawns ocelots: " + creatures);
            test.assertTrue(
                    creatures.contains(CreatureContent.GOLEM), "the spawn of the mod's own mob stays: " + creatures);
            test.assertTrue(
                    !creatures.contains(ResourceId.of("not_installed", "ghost")),
                    "the mob that does not exist was skipped: " + creatures);
            test.succeed();
        });
    }
}
