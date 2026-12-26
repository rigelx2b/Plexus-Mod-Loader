package net.fabricmc.fabric.api.biome.v1;

import java.util.function.Predicate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/** Compile-time stand-in for Fabric API's {@code BiomeSelectors}; never packaged. */
public final class BiomeSelectors {

    private BiomeSelectors() {}

    @SafeVarargs
    public static Predicate<BiomeSelectionContext> includeByKey(ResourceKey<Biome>... keys) {
        throw new UnsupportedOperationException("stub");
    }
}
