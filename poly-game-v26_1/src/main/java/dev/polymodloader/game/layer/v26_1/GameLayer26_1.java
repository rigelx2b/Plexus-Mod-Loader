package dev.polymodloader.game.layer.v26_1;

import dev.polymodloader.game.version.layer.GameLayer;
import dev.polymodloader.game.version.layer.GameLayerContext;

/**
 * Entry point of the Minecraft 26.1 game layer. Loaded by the game class loader (ADR-0010); the
 * transformation rules of {@code Minecraft26_1Adapter} call {@link GameHooks} and
 * {@code client.ClientHooks}, which use the state installed here.
 */
public final class GameLayer26_1 implements GameLayer {

    @Override
    public void start(GameLayerContext context) {
        LayerState.install(context);
    }
}
