package net.fabricmc.fabric.api.datagen.v1.provider;

import net.minecraft.data.tags.TagAppender;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

/** Compile-time stand-in for Fabric API's {@code FabricTagAppender}, which Fabric API injects into TagAppender. */
public interface FabricTagAppender<T> {

    TagAppender<T> setReplace(boolean replace);

    TagAppender<T> forceAddTag(TagKey<T> tag);

    @SuppressWarnings("unchecked")
    TagAppender<T> remove(ResourceKey<T>... elements);
}
