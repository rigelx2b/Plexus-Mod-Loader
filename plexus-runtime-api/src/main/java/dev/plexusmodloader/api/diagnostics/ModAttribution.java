package dev.plexusmodloader.api.diagnostics;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.List;

/**
 * Answers which mods a class or an error's stack belongs to, for mods of every loader (ADR-0055). The answer comes
 * from an index Plexus Mod Loader builds while it discovers mods: every file it hands to a class loader (installed
 * jars, nested and translated copies), mapped to the mods that file declares. Package names are never used to guess.
 *
 * <p>A mod uses it to name the mod behind a problem it reports, for example a listener of its own API that threw.
 *
 * <p><b>When:</b> complete from the first entrypoint on.
 *
 * <p><b>Thread:</b> safe to call from any thread.
 *
 * <p><b>Cost:</b> a class is looked up once and then answered from a cache. {@link #ownersOf(Throwable)} reads the
 * methods of every class on the stack through reflection; call it when reporting an error, not on every tick.
 *
 * <p><b>Failure:</b> a class or an error it cannot attribute is answered with {@link AttributionPrecision#UNKNOWN}, not
 * an exception. It never loads or transforms a class.
 *
 * <p>Works the same on every supported Minecraft version. Implementations are provided by Plexus Mod Loader; mods do
 * not implement this interface.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface ModAttribution {

    /**
     * The mods {@code type} belongs to.
     *
     * @throws NullPointerException when {@code type} is {@code null}
     */
    ClassOwner ownerOf(Class<?> type);

    /**
     * The owner of every frame of {@code error}, then of its causes and suppressed errors, each error once and at most
     * 1024 frames in all.
     *
     * @throws NullPointerException when {@code error} is {@code null}
     */
    List<FrameOwner> ownersOf(Throwable error);
}
