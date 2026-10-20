package dev.polyloader.api.content.rule;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** The section a game rule is listed under in the game's rule screen. */
@ApiStability(StabilityLevel.PREVIEW)
public enum GameRuleCategory {
    PLAYER,
    MOBS,
    SPAWNING,
    DROPS,
    UPDATES,
    CHAT,
    MISC
}
