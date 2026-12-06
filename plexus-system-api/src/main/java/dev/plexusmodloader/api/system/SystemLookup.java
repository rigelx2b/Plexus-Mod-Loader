package dev.plexusmodloader.api.system;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;

/**
 * Read access to the active implementation of each system. What a lookup returns already includes the extensions
 * that mods added to that point (ADR-0056).
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface SystemLookup {

    /**
     * Returns the active implementation of {@code contract}.
     *
     * @throws IllegalArgumentException when no system with that contract is registered, or when this lookup may not
     *     see it (a provider looking up a system that its own system does not require)
     */
    <T extends PlexusSystem> T get(Class<T> contract);

    /**
     * A lookup that refuses every contract, for a system that requires no other system.
     *
     * @param owner the system that holds the lookup, named in the error message
     */
    static SystemLookup none(SystemId owner) {
        return new SystemLookup() {
            @Override
            public <T extends PlexusSystem> T get(Class<T> contract) {
                throw new IllegalArgumentException(
                        "System " + owner + " does not require the system with contract " + contract.getName());
            }
        };
    }
}
