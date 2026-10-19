package dev.voidmodloader.compat.bridge;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * One feature of a foreign mod and what VML can do about it.
 *
 * @param code stable code, e.g. {@code VML-COMPAT-101}
 * @param blocking whether this feature alone prevents loading
 * @param feature short feature name, e.g. {@code mixins}
 * @param detail what was found, with names and counts
 */
@ApiStability(StabilityLevel.INTERNAL)
public record CompatibilityFinding(String code, boolean blocking, String feature, String detail) {

    @Override
    public String toString() {
        return code + (blocking ? " [blocking] " : " [limited] ") + feature + ": " + detail;
    }
}
