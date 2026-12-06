package dev.plexusmodloader.runtime.system;

import dev.plexusmodloader.api.system.SystemId;
import java.util.Objects;

/**
 * One point of one system, the unit that replacements and extensions are resolved for (ADR-0056).
 *
 * @param system the system
 * @param point the point name
 */
public record SystemPointId(SystemId system, String point) {

    public SystemPointId {
        Objects.requireNonNull(system, "system");
        Objects.requireNonNull(point, "point");
    }

    @Override
    public String toString() {
        return system + "#" + point;
    }
}
