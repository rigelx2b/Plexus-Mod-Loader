package dev.polyloader.compat.bridge;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import java.util.List;

/**
 * Result of analysing one foreign mod jar.
 *
 * @param loader loader name, e.g. {@code Fabric}
 * @param modId the mod's own ID
 * @param version the mod's version text
 * @param status overall status: {@link CompatibilityStatus#BLOCKED} if any finding blocks
 * @param findings every feature PolyLoader noticed
 * @param entrypoints entrypoints PolyLoader calls when the mod is loadable
 */
@ApiStability(StabilityLevel.INTERNAL)
public record BridgeAssessment(
        String loader,
        String modId,
        String version,
        CompatibilityStatus status,
        List<CompatibilityFinding> findings,
        List<BridgedEntrypoint> entrypoints) {

    public BridgeAssessment {
        findings = List.copyOf(findings);
        entrypoints = List.copyOf(entrypoints);
    }

    /** Builds an assessment whose status follows from the findings. */
    public static BridgeAssessment of(
            String loader,
            String modId,
            String version,
            List<CompatibilityFinding> findings,
            List<BridgedEntrypoint> entrypoints,
            CompatibilityStatus statusWhenNothingBlocks) {
        boolean blocked = findings.stream().anyMatch(CompatibilityFinding::blocking);
        return new BridgeAssessment(
                loader,
                modId,
                version,
                blocked ? CompatibilityStatus.BLOCKED : statusWhenNothingBlocks,
                findings,
                entrypoints);
    }
}
