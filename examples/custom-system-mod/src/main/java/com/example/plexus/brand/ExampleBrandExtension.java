package com.example.plexus.brand;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.api.system.brand.GameBrandExtension;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Extends the {@code brand} point of {@code plexus:game_brand}. Plexus Mod Loader calls it after the active
 * implementation, here this mod's own {@link ExampleBrandProvider}, and would call it the same way around any other
 * mod's replacement. It only observes: it logs the brand once per side and passes it on unchanged. Returning a
 * different string would change the brand Minecraft reports.
 */
public final class ExampleBrandExtension implements GameBrandExtension {

    private static final Logger LOGGER = LoggerFactory.getLogger("custom_system_mod");
    private final Set<GameSide> logged = ConcurrentHashMap.newKeySet();

    @Override
    public String brand(GameSide side, String brand) {
        if (logged.add(side)) {
            LOGGER.info("[custom_system_mod] Brand extension saw '{}' ({})", brand, side);
        }
        return brand;
    }
}
