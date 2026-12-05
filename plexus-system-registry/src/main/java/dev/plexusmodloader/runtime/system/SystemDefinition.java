package dev.plexusmodloader.runtime.system;

import dev.plexusmodloader.api.system.PlexusSystem;
import dev.plexusmodloader.api.system.SystemId;
import dev.plexusmodloader.api.system.SystemProvider;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Plexus Mod Loader's definition of one system: its contract, default provider, whether mods may replace it, how an
 * implementation is validated before use (design doc §4.3, §5.6), its points and the systems it requires (ADR-0056).
 *
 * <p>The default provider and a replacement of the whole system return the system contract {@code T}, which must
 * extend every point contract. A replacement of one point returns that point's contract. A system with one point uses
 * {@code T} as the point contract.
 *
 * @param id system ID
 * @param displayName human-readable name for diagnostics
 * @param contract interface every whole-system implementation must implement
 * @param replaceable whether mods may replace the default
 * @param defaultProvider Plexus Mod Loader's own implementation
 * @param validator returns a problem description when a whole-system implementation breaks the contract
 * @param points the system's points, at least one; resolved and extended one by one
 * @param requires systems that must exist before this one; its providers may look up only these
 * @param <T> the system contract
 */
public record SystemDefinition<T extends PlexusSystem>(
        SystemId id,
        String displayName,
        Class<T> contract,
        boolean replaceable,
        SystemProvider<T> defaultProvider,
        Function<T, Optional<String>> validator,
        List<SystemPointDefinition<?, ?>> points,
        List<SystemId> requires) {

    /** Point name of a system defined without explicit points. */
    public static final String MAIN_POINT = "main";

    public SystemDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(defaultProvider, "defaultProvider");
        Objects.requireNonNull(validator, "validator");
        points = List.copyOf(points);
        requires = List.copyOf(requires);
        if (!contract.isInterface()) {
            throw new IllegalArgumentException("System contract must be an interface: " + contract.getName());
        }
        if (points.isEmpty()) {
            throw new IllegalArgumentException("System " + id + " needs at least one point");
        }
        Set<String> names = new HashSet<>();
        Set<Class<?>> contracts = new HashSet<>();
        for (SystemPointDefinition<?, ?> point : points) {
            if (!names.add(point.name())) {
                throw new IllegalArgumentException("System " + id + " defines point " + point.name() + " twice");
            }
            if (!contracts.add(point.contract())) {
                throw new IllegalArgumentException(
                        "System " + id + " uses contract " + point.contract().getName() + " for two points");
            }
            if (!point.contract().isAssignableFrom(contract)) {
                throw new IllegalArgumentException("System contract " + contract.getName() + " of " + id
                        + " must extend the contract of point " + point.name() + ", "
                        + point.contract().getName());
            }
        }
        if (requires.contains(id)) {
            throw new IllegalArgumentException("System " + id + " cannot require itself");
        }
    }

    /** A system with one non-extendable point named {@value #MAIN_POINT} that requires no other system. */
    public SystemDefinition(
            SystemId id,
            String displayName,
            Class<T> contract,
            boolean replaceable,
            SystemProvider<T> defaultProvider,
            Function<T, Optional<String>> validator) {
        this(
                id,
                displayName,
                contract,
                replaceable,
                defaultProvider,
                validator,
                List.of(SystemPointDefinition.fixed(MAIN_POINT, contract, implementation -> Optional.empty())),
                List.of());
    }

    /** The point named {@code name}, if the system defines it. */
    public Optional<SystemPointDefinition<?, ?>> point(String name) {
        return points.stream().filter(point -> point.name().equals(name)).findFirst();
    }

    /** Whether the system has one point, so that the point and the whole system are the same. */
    public boolean singlePoint() {
        return points.size() == 1;
    }
}
