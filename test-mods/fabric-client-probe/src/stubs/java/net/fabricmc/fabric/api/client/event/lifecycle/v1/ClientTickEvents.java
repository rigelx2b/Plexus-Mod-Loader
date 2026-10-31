package net.fabricmc.fabric.api.client.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;

/** Compile-time stand-in for Fabric API's {@code ClientTickEvents}; never packaged. */
public final class ClientTickEvents {

    public static final Event<EndTick> END_CLIENT_TICK = null;

    private ClientTickEvents() {}

    /** At the end of a client tick. */
    @FunctionalInterface
    public interface EndTick {
        void onEndTick(Minecraft client);
    }
}
