package dev.voidmodloader.runtime;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.system.SystemLookup;
import dev.voidmodloader.api.system.brand.GameBrandSystem;

/** Hooks the synthetic test game calls after transformation; bound by {@link TestGameVersionAdapter}. */
public final class TestGameHooks {

    private static volatile SystemLookup systems;

    private TestGameHooks() {}

    static void bind(SystemLookup lookup) {
        systems = lookup;
    }

    public static String brand() {
        return systems.get(GameBrandSystem.class).brand(GameSide.CLIENT);
    }
}
