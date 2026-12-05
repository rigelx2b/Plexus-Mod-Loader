package dev.plexusmodloader.api.system;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;

/**
 * Optional start and stop callbacks for a system implementation (ADR-0056). An implementation returned by a {@link
 * SystemProvider} may also implement this interface; Plexus Mod Loader then calls it in the systems' dependency
 * order.
 *
 * <ul>
 *   <li><b>{@link #start()}:</b> once, on the main thread, after every system has been created and before any mod
 *       entrypoint runs. The systems this one requires have already started.
 *   <li><b>{@link #stop()}:</b> once, at shutdown, after the mods' own shutdown tasks, in reverse start order. The
 *       systems this one requires are still running.
 *   <li><b>Failure:</b> an exception from {@code start()} stops the launch ({@code PLEXUS-SYSTEM-003}), and the
 *       systems that already started are stopped again. An exception from {@code stop()} is logged
 *       ({@code PLEXUS-SHUTDOWN-001}) and shutdown goes on.
 * </ul>
 *
 * <p>An implementation that serves several points of one system is started and stopped once.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface SystemLifecycle {

    /** Called once after every system exists. The default does nothing. */
    default void start() {}

    /** Called once at shutdown. The default does nothing. */
    default void stop() {}
}
