package net.fabricmc.fabric.api.datagen.v1.provider;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.data.tags.TagAppender;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

/** Compile-time stand-in for Fabric API's {@code FabricTagsProvider}; never packaged. */
public abstract class FabricTagsProvider<T> extends TagsProvider<T> {

    public FabricTagsProvider(
            FabricPackOutput output,
            ResourceKey<? extends Registry<T>> registryKey,
            CompletableFuture<HolderLookup.Provider> registryLookupFuture) {
        super(output, registryKey, registryLookupFuture);
    }

    protected TagAppender<T> builder(TagKey<T> tag) {
        throw new UnsupportedOperationException("stub");
    }
}
