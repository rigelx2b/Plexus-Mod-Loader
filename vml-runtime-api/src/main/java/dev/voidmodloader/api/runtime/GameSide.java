package dev.voidmodloader.api.runtime;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** The kind of Minecraft process VML is running in. */
@ApiStability(StabilityLevel.PREVIEW)
public enum GameSide {
    /** The game client, which also hosts the integrated server in single player. */
    CLIENT,
    /** A dedicated server without client classes. */
    DEDICATED_SERVER
}
