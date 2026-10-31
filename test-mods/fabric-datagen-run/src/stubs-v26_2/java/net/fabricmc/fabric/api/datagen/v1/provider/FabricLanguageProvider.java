package net.fabricmc.fabric.api.datagen.v1.provider;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;

/** Compile-time stand-in for Fabric API's {@code FabricLanguageProvider}; never packaged. */
public abstract class FabricLanguageProvider implements DataProvider {

    protected FabricLanguageProvider(
            FabricPackOutput packOutput, CompletableFuture<HolderLookup.Provider> registryLookup) {
        throw new UnsupportedOperationException("stub");
    }

    public abstract void generateTranslations(
            HolderLookup.Provider registryLookup, TranslationBuilder translationBuilder);

    @Override
    public CompletableFuture<?> run(CachedOutput output) {
        throw new UnsupportedOperationException("stub");
    }

    @Override
    public String getName() {
        throw new UnsupportedOperationException("stub");
    }

    /** Compile-time stand-in for {@code FabricLanguageProvider.TranslationBuilder}. */
    @FunctionalInterface
    public interface TranslationBuilder {
        void add(String translationKey, String value);
    }
}
