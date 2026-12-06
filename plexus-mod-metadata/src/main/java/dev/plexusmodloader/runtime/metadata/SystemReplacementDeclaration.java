package dev.plexusmodloader.runtime.metadata;

import java.util.Objects;

/**
 * One entry of {@code replacesSystems} in {@code plexus.mod.json}.
 *
 * @param systemId ID of the system to replace, e.g. {@code plexus:game_brand}
 * @param providerClass fully qualified class implementing {@code SystemProvider}
 * @param override true when this mod intentionally overrides a replacement from a mod it depends on
 * @param point the replaced point, or an empty string to replace the whole system (ADR-0056)
 */
public record SystemReplacementDeclaration(String systemId, String providerClass, boolean override, String point) {

    public SystemReplacementDeclaration {
        Objects.requireNonNull(point, "point");
    }

    /** A replacement of the whole system. */
    public SystemReplacementDeclaration(String systemId, String providerClass, boolean override) {
        this(systemId, providerClass, override, "");
    }

    /** Whether this entry replaces the whole system rather than one point. */
    public boolean wholeSystem() {
        return point.isEmpty();
    }
}
