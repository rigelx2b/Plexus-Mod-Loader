package dev.polyloader.api.runtime;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** The kind of Minecraft process PolyLoader is running in. */
@ApiStability(StabilityLevel.PREVIEW)
public enum GameSide {
    /** The game client, which also hosts the integrated server in single player. */
    CLIENT,
    /** A dedicated server without client classes. */
    DEDICATED_SERVER
}
