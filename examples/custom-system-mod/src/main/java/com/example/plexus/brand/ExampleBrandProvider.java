package com.example.plexus.brand;

import dev.plexusmodloader.api.system.SystemContext;
import dev.plexusmodloader.api.system.SystemProvider;
import dev.plexusmodloader.api.system.brand.GameBrandSystem;

/**
 * Replaces Plexus Mod Loader's {@code plexus:game_brand} system. Minecraft then reports {@code plexus/example} as its
 * brand, without this mod referencing any Minecraft class.
 */
public final class ExampleBrandProvider implements SystemProvider<GameBrandSystem> {

    @Override
    public GameBrandSystem create(SystemContext context) {
        return side -> "plexus/example";
    }
}
