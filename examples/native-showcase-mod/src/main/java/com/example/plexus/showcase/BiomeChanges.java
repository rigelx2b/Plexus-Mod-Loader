package com.example.plexus.showcase;

import dev.plexusmodloader.api.content.entity.MobCategory;
import dev.plexusmodloader.api.devtools.gametest.GameTestRegistrar;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.world.BlockPos;
import dev.plexusmodloader.api.worldgen.BiomeSelector;
import dev.plexusmodloader.api.worldgen.BiomeSpawn;
import dev.plexusmodloader.api.worldgen.GenerationStepName;
import dev.plexusmodloader.api.worldgen.WorldgenRegistrar;
import java.util.List;

/**
 * Changes to the game's own biomes. The glow ore feature is added in {@link NativeShowcaseMod}; this adds a natural
 * spawn of a vanilla mob that no overworld biome of the test worlds spawns, and one of a mob that does not exist.
 */
final class BiomeChanges {

    private static final ResourceId OCELOT = ResourceId.minecraft("ocelot");
    private static final ResourceId SPIDER = ResourceId.minecraft("spider");
    private static final ResourceId ORE_DIRT = ResourceId.minecraft("ore_dirt");

    private BiomeChanges() {}

    static void declare(WorldgenRegistrar worldgen) {
        BiomeSelector overworld = BiomeSelector.tag(ResourceId.minecraft("is_overworld"));
        worldgen.addSpawn(overworld, new BiomeSpawn(MobCategory.CREATURE, OCELOT, 5, 1, 2));
        // A mob of a mod that is not installed: logged with PLEXUS-WORLDGEN-006 and skipped, the server still starts.
        worldgen.addSpawn(
                overworld, new BiomeSpawn(MobCategory.CREATURE, ResourceId.of("not_installed", "ghost"), 5, 1, 2));
        // Removals: no overworld biome spawns spiders any more, and the dirt ore blobs are gone. Names that do not
        // exist
        // are logged with PLEXUS-WORLDGEN-007 and skipped.
        worldgen.removeSpawn(overworld, SPIDER);
        worldgen.removeSpawn(overworld, ResourceId.of("not_installed", "ghost"));
        worldgen.removeFeature(overworld, GenerationStepName.UNDERGROUND_ORES, ORE_DIRT);
        worldgen.removeFeature(overworld, GenerationStepName.UNDERGROUND_ORES, ResourceId.of("not_installed", "ore"));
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

        tests.register("biome_spawn_and_feature_removal", test -> {
            BlockPos at = test.absolute(BlockPos.of(0, 1, 0));
            List<ResourceId> monsters = test.world().naturalSpawns(at, MobCategory.MONSTER);
            test.assertTrue(monsters.contains(ResourceId.minecraft("zombie")), "other monsters stay: " + monsters);
            test.assertTrue(!monsters.contains(SPIDER), "the spider spawn was removed: " + monsters);
            List<ResourceId> ores = test.world().biomeFeatures(at, GenerationStepName.UNDERGROUND_ORES);
            test.assertTrue(ores.contains(ResourceId.minecraft("ore_coal_upper")), "other ore features stay: " + ores);
            test.assertTrue(!ores.contains(ORE_DIRT), "the dirt ore feature was removed: " + ores);
            test.succeed();
        });
    }
}
