package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Where a host constructs the mods it holds back until the client's {@code Minecraft} exists (Forge on NeoForge,
 * ADR-0051 decision 54). NeoForge constructs its mods before the client's {@code Minecraft}, MinecraftForge after it
 * has set the client's resource manager; the host defers the Forge mods whose construction reads {@code Minecraft}
 * ({@link #defer}) and the game layer's hook in {@code Minecraft}'s constructor, right before NeoForge adds its mod
 * packs, runs that work ({@link #run}). The host and the game layer meet only here, as this module sees neither one's
 * classes.
 *
 * <p>Thread: {@link #defer} on FML's construct stage; {@link #run} on the render thread, in {@code Minecraft}'s
 * constructor.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class HostLateConstruction {

    private static final AtomicReference<Runnable> PENDING = new AtomicReference<>();

    private HostLateConstruction() {}

    /**
     * Keeps {@code construction} for {@link #run}.
     *
     * @throws IllegalStateException when construction work is already pending; the host defers it once
     */
    public static void defer(Runnable construction) {
        Objects.requireNonNull(construction, "construction");
        if (!PENDING.compareAndSet(null, construction)) {
            throw new IllegalStateException("A host's late mod construction was already deferred");
        }
    }

    /** Whether work is deferred and has not run yet. */
    public static boolean pending() {
        return PENDING.get() != null;
    }

    /**
     * Runs the deferred work once; nothing when none is deferred. A failure of the work propagates to the caller, the
     * game's constructor, which stops the game.
     */
    public static void run() {
        Runnable construction = PENDING.getAndSet(null);
        if (construction != null) {
            construction.run();
        }
    }

    /** Forgets deferred work without running it; for tests. */
    public static void clear() {
        PENDING.set(null);
    }
}
