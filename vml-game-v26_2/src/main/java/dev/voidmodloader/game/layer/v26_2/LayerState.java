package dev.voidmodloader.game.layer.v26_2;

import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.game.version.layer.ChannelEndpoint;
import dev.voidmodloader.game.version.layer.GameLayerContext;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** State the game layer shares between its hooks. Written once at start, read from game threads. */
public final class LayerState {

    private static volatile GameLayerContext context;
    private static volatile Map<ResourceId, ChannelEndpoint> channels = Map.of();
    private static volatile Optional<Path> generatedDataPack = Optional.empty();

    private LayerState() {}

    static void install(GameLayerContext layerContext) {
        context = layerContext;
        Map<ResourceId, ChannelEndpoint> byId = new LinkedHashMap<>();
        layerContext.declarations().channels().forEach(channel -> byId.put(channel.id(), channel));
        channels = Map.copyOf(byId);
        layerContext.declarations().bindTransport(new Networking.Transport(layerContext.side()));
        try {
            // The generated pack is a known pack (ModPacks), so its test instances keep worlds stable.
            generatedDataPack =
                    GeneratedDataPack.write(layerContext.declarations().gameTests());
        } catch (IOException e) {
            throw new UncheckedIOException("VML could not write its generated data pack", e);
        }
    }

    /** The context, or empty when VML started without this layer (unit tests of other modules). */
    public static Optional<GameLayerContext> context() {
        return Optional.ofNullable(context);
    }

    /** Declared channels by ID. */
    public static Map<ResourceId, ChannelEndpoint> channels() {
        return channels;
    }

    /** Directory of the data pack VML generates (game test instances), if any. */
    static Optional<Path> generatedDataPack() {
        return generatedDataPack;
    }

    /** Version of the generated pack: changes whenever the registered game tests change. */
    static String generatedDataPackVersion() {
        return Integer.toHexString(context()
                .map(c -> c.declarations().gameTests().stream()
                        .map(test -> test.id() + "/" + test.maxTicks())
                        .toList()
                        .hashCode())
                .orElse(0));
    }
}
