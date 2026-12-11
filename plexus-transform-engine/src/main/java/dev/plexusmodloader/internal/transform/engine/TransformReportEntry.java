package dev.plexusmodloader.internal.transform.engine;

import java.util.List;

/**
 * One transformed class in the transformation report (design doc §5.10, §12.3).
 *
 * @param className JVM internal name of the class
 * @param appliedRuleIds rules applied, in application order
 * @param sha256Before SHA-256 of the class file before transformation
 * @param sha256After SHA-256 of the class file after transformation
 * @param fromCache whether the result was reused from the transformation cache
 * @param ownerModIds the mods (or {@code plexus}) whose rules and access wideners changed the class, each once, in the
 *     order of {@code appliedRuleIds} (ADR-0055 point 3); the same for a result read from the cache
 */
public record TransformReportEntry(
        String className,
        List<String> appliedRuleIds,
        String sha256Before,
        String sha256After,
        boolean fromCache,
        List<String> ownerModIds) {

    public TransformReportEntry {
        appliedRuleIds = List.copyOf(appliedRuleIds);
        // A report written by an older version has no owners.
        ownerModIds = ownerModIds == null ? List.of() : List.copyOf(ownerModIds);
    }
}
