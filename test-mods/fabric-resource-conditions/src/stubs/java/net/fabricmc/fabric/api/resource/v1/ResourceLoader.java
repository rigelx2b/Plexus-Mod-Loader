package net.fabricmc.fabric.api.resource.v1;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;

/** Compile-time stand-in for Fabric API's {@code ResourceLoader}; never packaged. */
public interface ResourceLoader {

    static ResourceLoader get(PackType type) {
        throw new UnsupportedOperationException("stub");
    }

    void registerReloadListener(Identifier id, PreparableReloadListener listener);
}
