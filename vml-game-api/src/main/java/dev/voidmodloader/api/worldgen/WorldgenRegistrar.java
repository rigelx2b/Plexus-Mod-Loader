package dev.voidmodloader.api.worldgen;

import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * Changes world generation. The features themselves are data: put
 * {@code data/<mod id>/worldgen/configured_feature/*.json} and {@code placed_feature/*.json} in the
 * mod jar, in the game's format. Custom dimensions are data too ({@code dimension/},
 * {@code dimension_type/}). This registrar attaches placed features to existing biomes, which data
 * alone cannot do without replacing the biome files.
 *
 * <p><b>When:</b> common entrypoints. Applied every time a server loads its worlds; affects chunks
 * generated afterwards.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface WorldgenRegistrar {

    /**
     * Adds a placed feature at the end of {@code step} in every selected biome.
     *
     * @param placedFeature ID of a placed feature from any data pack, for example the mod's own
     */
    void addFeature(BiomeSelector biomes, GenerationStepName step, ResourceId placedFeature);

    /**
     * Registers terrain written in code as generator type {@code <mod id>:<path>}, for dimensions in
     * data packs.
     *
     * @return the generator type ID
     * @throws IllegalArgumentException for an invalid or used path ({@code VML-WORLDGEN-001})
     */
    ResourceId chunkGenerator(String path, TerrainGenerator generator);

    /**
     * Defines biome {@code <mod id>:<path>} in code. Use it in dimensions and biome tags like a biome
     * from a data pack.
     *
     * @return the biome ID
     */
    ResourceId biome(String path, BiomeDefinition definition);
}
