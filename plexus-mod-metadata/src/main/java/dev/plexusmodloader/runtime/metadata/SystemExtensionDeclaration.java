package dev.plexusmodloader.runtime.metadata;

import java.util.List;
import java.util.Objects;

/**
 * One entry of {@code extendsSystems} in {@code plexus.mod.json} (ADR-0056).
 *
 * @param systemId ID of the extended system, e.g. {@code plexus:game_brand}
 * @param point the extended point
 * @param extensionClass fully qualified class implementing the point's extension contract
 * @param before mod IDs whose extensions at the same point must run after this one
 * @param after mod IDs whose extensions at the same point must run before this one
 */
public record SystemExtensionDeclaration(
        String systemId, String point, String extensionClass, List<String> before, List<String> after) {

    public SystemExtensionDeclaration {
        Objects.requireNonNull(systemId, "systemId");
        Objects.requireNonNull(point, "point");
        Objects.requireNonNull(extensionClass, "extensionClass");
        before = List.copyOf(before);
        after = List.copyOf(after);
    }
}
