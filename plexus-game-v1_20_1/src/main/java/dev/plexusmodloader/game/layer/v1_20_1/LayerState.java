package dev.plexusmodloader.game.layer.v1_20_1;

import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.game.version.layer.ChannelEndpoint;
import dev.plexusmodloader.game.version.layer.GameLayerContext;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** State the game layer shares between its hooks. Written once at start, read from game threads. */
public final class LayerState {

    private static volatile GameLayerContext context;
    private static volatile Map<ResourceId, ChannelEndpoint> channels = Map.of();

    private LayerState() {}

    static void install(GameLayerContext layerContext) {
        context = layerContext;
        Map<ResourceId, ChannelEndpoint> byId = new LinkedHashMap<>();
        layerContext.declarations().channels().forEach(channel -> byId.put(channel.id(), channel));
        channels = Collections.unmodifiableMap(byId);
    }

    /** The context, or empty when Plexus Mod Loader started without this layer (unit tests of other modules). */
    public static Optional<GameLayerContext> context() {
        return Optional.ofNullable(context);
    }

    /** Declared channels by ID. */
    public static Map<ResourceId, ChannelEndpoint> channels() {
        return channels;
    }
}
