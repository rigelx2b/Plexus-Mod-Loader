package dev.polyloader.runtime.system;

import dev.polyloader.api.system.SystemContext;
import dev.polyloader.api.system.SystemProvider;
import dev.polyloader.api.system.brand.GameBrandSystem;

/** PolyLoader's default {@code poly:game_brand} provider: every side reports {@code poly}. */
public final class PolyGameBrandProvider implements SystemProvider<GameBrandSystem> {

    /** The brand PolyLoader reports when no mod replaces the system. */
    public static final String DEFAULT_BRAND = "poly";

    @Override
    public GameBrandSystem create(SystemContext context) {
        return side -> DEFAULT_BRAND;
    }
}
