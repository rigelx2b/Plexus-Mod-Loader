package net.fabricmc.fabric.api.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.minecraft.server.MinecraftServer;

/** Compile-time stand-in for Fabric API's {@code ServerTickEvents}; never packaged. */
public final class ServerTickEvents {

    public static final Event<EndTick> END_SERVER_TICK = null;

    private ServerTickEvents() {}

    @FunctionalInterface
    public interface EndTick {
        void onEndTick(MinecraftServer server);
    }
}
