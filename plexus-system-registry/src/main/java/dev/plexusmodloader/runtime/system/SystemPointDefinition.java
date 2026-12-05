package dev.plexusmodloader.runtime.system;

import dev.plexusmodloader.api.system.PlexusSystem;
import dev.plexusmodloader.api.system.SystemExtension;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * One point of a system: a part that is replaced on its own and that mods may extend (ADR-0056). The registry holds
 * one active implementation per point and calls the point's extensions around it through {@link #composer()}, so a
 * replacement cannot drop the extensions.
 *
 * @param name point name, unique within the system
 * @param contract interface the point's implementation implements; {@code SystemLookup.get} takes it
 * @param validator returns a problem description when a point replacement breaks the contract
 * @param extensionContract interface extensions implement, or {@code null} when the point accepts none
 * @param composer wraps the active implementation with its extensions; {@code null} when the point accepts none
 * @param <P> the point contract
 * @param <E> the extension contract
 */
public record SystemPointDefinition<P extends PlexusSystem, E extends SystemExtension>(
        String name,
        Class<P> contract,
        Function<P, Optional<String>> validator,
        Class<E> extensionContract,
        Composer<P, E> composer) {

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]{0,63}");

    /**
     * Builds what lookups return for a point: the active implementation with the point's extensions in their fixed
     * order. Only called when at least one extension exists; without extensions the implementation is used as is.
     *
     * @param <P> the point contract
     * @param <E> the extension contract
     */
    @FunctionalInterface
    public interface Composer<P extends PlexusSystem, E extends SystemExtension> {

        /**
         * Returns an object implementing the point contract that calls {@code active} and the enabled extensions as
         * the point's contract describes, disabling any extension that throws or breaks the contract.
         */
        P compose(P active, List<ExtensionSlot<E>> extensions);
    }

    public SystemPointDefinition {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(validator, "validator");
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Point name must be lower case letters, digits and '_': " + name);
        }
        if (!contract.isInterface()) {
            throw new IllegalArgumentException("Point contract must be an interface: " + contract.getName());
        }
        if ((extensionContract == null) != (composer == null)) {
            throw new IllegalArgumentException(
                    "Point " + name + " needs both an extension contract and a composer, or neither");
        }
        if (extensionContract != null && !extensionContract.isInterface()) {
            throw new IllegalArgumentException(
                    "Extension contract must be an interface: " + extensionContract.getName());
        }
    }

    /** A point that mods may replace but not extend. */
    public static <P extends PlexusSystem> SystemPointDefinition<P, SystemExtension> fixed(
            String name, Class<P> contract, Function<P, Optional<String>> validator) {
        return new SystemPointDefinition<>(name, contract, validator, null, null);
    }

    /** A point that mods may replace and extend. */
    public static <P extends PlexusSystem, E extends SystemExtension> SystemPointDefinition<P, E> extendable(
            String name,
            Class<P> contract,
            Function<P, Optional<String>> validator,
            Class<E> extensionContract,
            Composer<P, E> composer) {
        return new SystemPointDefinition<>(
                name,
                contract,
                validator,
                Objects.requireNonNull(extensionContract, "extensionContract"),
                Objects.requireNonNull(composer, "composer"));
    }

    /** Whether mods may extend this point. */
    public boolean extendable() {
        return extensionContract != null;
    }
}
