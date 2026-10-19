package dev.voidmodloader.runtime.system;

import dev.voidmodloader.api.system.SystemContext;
import dev.voidmodloader.api.system.SystemProvider;
import dev.voidmodloader.api.system.brand.GameBrandSystem;

/** VML's default {@code vml:game_brand} provider: every side reports {@code vml}. */
public final class VmlGameBrandProvider implements SystemProvider<GameBrandSystem> {

    /** The brand VML reports when no mod replaces the system. */
    public static final String DEFAULT_BRAND = "vml";

    @Override
    public GameBrandSystem create(SystemContext context) {
        return side -> DEFAULT_BRAND;
    }
}
