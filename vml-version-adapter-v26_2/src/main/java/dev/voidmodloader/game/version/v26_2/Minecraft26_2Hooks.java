package dev.voidmodloader.game.version.v26_2;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.system.SystemLookup;
import dev.voidmodloader.api.system.brand.GameBrandSystem;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Static entry points that transformed Minecraft 26.2 code calls. Each hook forwards to the active
 * VML system, so game code never depends on which mod (if any) replaced the system. Only this
 * version adapter knows that these hooks exist.
 */
public final class Minecraft26_2Hooks {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");
    private static final AtomicBoolean CLIENT_BRAND_REPORTED = new AtomicBoolean();
    private static final AtomicBoolean SERVER_BRAND_REPORTED = new AtomicBoolean();

    private static volatile SystemLookup systems;

    private Minecraft26_2Hooks() {}

    static void bind(SystemLookup lookup) {
        systems = lookup;
    }

    /** Replaces the body of {@code ClientBrandRetriever.getClientModName()}. */
    public static String clientModName() {
        return brand(GameSide.CLIENT, CLIENT_BRAND_REPORTED);
    }

    /** Replaces the body of {@code MinecraftServer.getServerModName()}. */
    public static String serverModName() {
        return brand(GameSide.DEDICATED_SERVER, SERVER_BRAND_REPORTED);
    }

    private static String brand(GameSide side, AtomicBoolean reported) {
        SystemLookup lookup = systems;
        if (lookup == null) {
            throw new IllegalStateException(
                    "VML-SYSTEM-006 Minecraft asked for the game brand before VML bound its systems");
        }
        String brand = lookup.get(GameBrandSystem.class).brand(side);
        if (reported.compareAndSet(false, true)) {
            LOGGER.info("[VML] {} reported '{}' to Minecraft ({})", GameBrandSystem.ID, brand, side);
        }
        return brand;
    }
}
