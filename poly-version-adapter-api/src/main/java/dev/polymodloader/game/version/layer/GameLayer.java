package dev.polymodloader.game.version.layer;

import dev.polymodloader.api.stability.ApiStability;
import dev.polymodloader.api.stability.StabilityLevel;

/**
 * Version-specific code that is compiled against one Minecraft version and loaded by the game class
 * loader, so it can use game classes directly (ADR-0010). It implements the Native API on top of the
 * game: it creates declared content, installs commands, carries payloads, and so on.
 *
 * <p>Implementations need a public no-argument constructor.
 */
@ApiStability(StabilityLevel.INTERNAL)
public interface GameLayer {

    /**
     * Called once on the main thread after mod entrypoints ran and before the game's {@code main}.
     * Must not touch game classes that initialise registries; the layer reacts to the game later
     * through its transformation hooks.
     */
    void start(GameLayerContext context);
}
