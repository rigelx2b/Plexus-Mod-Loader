package net.fabricmc.fabric.api.biome.v1;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** Compile-time stand-in for Fabric API's {@code BiomeModification}; never packaged. */
public final class BiomeModification {

    private BiomeModification() {}

    public BiomeModification add(
            ModificationPhase phase,
            Predicate<BiomeSelectionContext> selector,
            Consumer<BiomeModificationContext> modifier) {
        throw new UnsupportedOperationException("stub");
    }
}
