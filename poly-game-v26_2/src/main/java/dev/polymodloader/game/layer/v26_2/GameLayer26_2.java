package dev.polymodloader.game.layer.v26_2;

import dev.polymodloader.game.version.layer.GameLayer;
import dev.polymodloader.game.version.layer.GameLayerContext;

/**
 * Entry point of the Minecraft 26.2 game layer. Loaded by the game class loader (ADR-0010); the
 * transformation rules of {@code Minecraft26_2Adapter} call {@link GameHooks} and
 * {@code client.ClientHooks}, which use the state installed here.
 */
public final class GameLayer26_2 implements GameLayer {

    @Override
    public void start(GameLayerContext context) {
        LayerState.install(context);
    }
}
