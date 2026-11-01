package net.fabricmc.fabric.api.biome.v1;

import java.util.function.Predicate;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/** Compile-time stand-in for Fabric API's {@code BiomeModifications}; never packaged. */
public final class BiomeModifications {

    private BiomeModifications() {}

    public static void addFeature(
            Predicate<BiomeSelectionContext> biomeSelector,
            GenerationStep.Decoration step,
            ResourceKey<PlacedFeature> placedFeatureKey) {
        throw new UnsupportedOperationException("stub");
    }

    public static BiomeModification create(Identifier id) {
        throw new UnsupportedOperationException("stub");
    }
}
