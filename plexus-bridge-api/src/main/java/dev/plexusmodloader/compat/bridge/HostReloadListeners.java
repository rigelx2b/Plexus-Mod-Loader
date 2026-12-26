package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Where a host that sorts the game's reload listeners itself takes the game layer's reload listener for Plexus mods.
 * NeoForge for 1.21.11 and 26.1 to 26.3 builds its {@code AddServerReloadListenersEvent} and {@code
 * AddClientReloadListenersEvent} from the listeners the game already has and stops the game on any listener it does not
 * know as vanilla ("added via mixin before the AddReloadListenerEvent"). The game layer appends its listener to those
 * lists on every other host; under such a host it hands the listener over here ({@link #handOver}) and the host adds it
 * through its own event
 * ({@link #takeOver}). The host and the game layer meet only here, as this module sees neither one's classes.
 *
 * <p>Thread: {@link #takeOver} before the game starts; {@link #handOver} on the thread that builds the listener list
 * (the server's reload worker, the client's render thread in {@code Minecraft}'s constructor).
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class HostReloadListeners {

    /** Which of the game layer's listeners. */
    public enum Kind {
        /** The listener for Plexus mods' data files, in the server's reload listeners. */
        SERVER_DATA,
        /** The listener for Plexus mods' asset files, in the client's resource manager. */
        CLIENT_ASSETS
    }

    private static final Map<Kind, Consumer<Object>> HOSTS = new EnumMap<>(Kind.class);

    private HostReloadListeners() {}

    /**
     * Makes the game layer hand its {@code kind} listener to {@code adder} instead of adding it to the game's list.
     *
     * @throws IllegalStateException when a host already took that kind
     */
    public static synchronized void takeOver(Kind kind, Consumer<Object> adder) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(adder, "adder");
        if (HOSTS.putIfAbsent(kind, adder) != null) {
            throw new IllegalStateException("A host already takes the game layer's " + kind + " reload listener");
        }
    }

    /**
     * Hands {@code listener} (the game layer's {@code PreparableReloadListener}) to the host that took {@code kind}.
     * A failure of the host's adder propagates to the caller, which stops the reload or the game.
     *
     * @return {@code false} when no host took {@code kind}: the game layer adds the listener itself
     */
    public static boolean handOver(Kind kind, Object listener) {
        Objects.requireNonNull(listener, "listener");
        Consumer<Object> adder;
        synchronized (HostReloadListeners.class) {
            adder = HOSTS.get(Objects.requireNonNull(kind, "kind"));
        }
        if (adder == null) {
            return false;
        }
        adder.accept(listener);
        return true;
    }

    /** Forgets every host; for tests. */
    public static synchronized void clear() {
        HOSTS.clear();
    }
}
