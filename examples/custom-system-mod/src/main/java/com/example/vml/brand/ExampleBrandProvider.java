package com.example.vml.brand;

import dev.voidmodloader.api.system.SystemContext;
import dev.voidmodloader.api.system.SystemProvider;
import dev.voidmodloader.api.system.brand.GameBrandSystem;

/**
 * Replaces VML's {@code vml:game_brand} system. Minecraft then reports {@code vml/example} as its
 * brand, without this mod referencing any Minecraft class.
 */
public final class ExampleBrandProvider implements SystemProvider<GameBrandSystem> {

    @Override
    public GameBrandSystem create(SystemContext context) {
        return side -> "vml/example";
    }
}
