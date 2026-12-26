package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Forge on NeoForge (ADR-0051 decision 66): where Forge's client item extensions come from when NeoForge hosts the game.
 * Forge's {@code IClientItemExtensions.of(Item)} reads the item's {@code getRenderPropertiesInternal()}, a member of
 * MinecraftForge's patched {@code Item} that NeoForge's does not have; the host's rule redirects that call to the game
 * layer, which asks the host installed here. The host answers with Forge's extensions over NeoForge's for the item, or
 * {@code null} when NeoForge has none, so that Forge's {@code of} answers its default.
 *
 * <p>Thread: {@link #install} before the Forge mods are constructed; {@link #of} on the thread that looks them up.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class HostItemExtensions {

    private static volatile UnaryOperator<Object> host;

    private HostItemExtensions() {}

    /** Sets where the extensions come from ({@code item} to Forge's extensions or {@code null}), replacing an earlier host. */
    public static void install(UnaryOperator<Object> extensions) {
        host = Objects.requireNonNull(extensions, "extensions");
    }

    /** Removes the host; for tests. */
    public static void uninstall() {
        host = null;
    }

    /**
     * Forge's client extensions for {@code item}, or {@code null} for Forge's default.
     *
     * @throws IllegalStateException when no host is installed: the pre-launch check leaves out the mods that would look
     *     them up then, so this is a failure of the host, not a missing extension
     */
    public static Object of(Object item) {
        UnaryOperator<Object> current = host;
        if (current == null) {
            throw new IllegalStateException(
                    "Forge on NeoForge: no host answers Forge's client item extensions of " + item + " (ADR-0051 66)");
        }
        return current.apply(item);
    }
}
