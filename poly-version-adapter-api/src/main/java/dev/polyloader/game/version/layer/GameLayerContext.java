package dev.polyloader.game.version.layer;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import dev.polyloader.game.version.EventPublisher;
import dev.polyloader.game.version.GameLaunchTarget;
import java.util.List;

/**
 * What the runtime hands to the {@link GameLayer}.
 *
 * @param side client or dedicated server (the game test server runs as a dedicated server)
 * @param target the game entry point being started
 * @param events fires events to mod listeners
 * @param resourcePacks loaded mods whose jars PolyLoader exposes as resource and data packs, in load order
 * @param declarations everything mods declared through the Native API
 */
@ApiStability(StabilityLevel.INTERNAL)
public record GameLayerContext(
        GameSide side,
        GameLaunchTarget target,
        EventPublisher events,
        List<ModResourcePack> resourcePacks,
        NativeDeclarations declarations) {

    public GameLayerContext {
        resourcePacks = List.copyOf(resourcePacks);
    }
}
