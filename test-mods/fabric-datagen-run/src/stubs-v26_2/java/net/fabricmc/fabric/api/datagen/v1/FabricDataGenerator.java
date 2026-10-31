package net.fabricmc.fabric.api.datagen.v1;

import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.DataProvider;

/** Compile-time stand-in for Fabric API's {@code FabricDataGenerator}; never packaged. */
public final class FabricDataGenerator {

    private FabricDataGenerator() {}

    public Pack createPack() {
        throw new UnsupportedOperationException("stub");
    }

    /** Compile-time stand-in for {@code FabricDataGenerator.Pack}. */
    public final class Pack {

        private Pack() {}

        public <T extends DataProvider> T addProvider(Factory<T> factory) {
            throw new UnsupportedOperationException("stub");
        }

        public <T extends DataProvider> T addProvider(RegistryDependentFactory<T> factory) {
            throw new UnsupportedOperationException("stub");
        }

        /** A provider made from the pack's output. */
        @FunctionalInterface
        public interface Factory<T extends DataProvider> {
            T create(FabricPackOutput output);
        }

        /** A provider made from the pack's output and the registries. */
        @FunctionalInterface
        public interface RegistryDependentFactory<T extends DataProvider> {
            T create(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture);
        }
    }
}
