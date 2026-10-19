package dev.voidmodloader.internal.transform;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A declarative class transformation rule (design doc §5.7, §12.3). Rules are data: they are
 * collected and validated into a plan before the target class is loaded, never executed ad hoc.
 *
 * @param ruleId unique ID in {@code namespace:path} form, e.g. {@code vml:client_brand}
 * @param ownerModId mod (or {@code vml}) that provides the rule
 * @param gameVersion exact Minecraft version the target was verified against
 * @param sides processes the rule applies to
 * @param target the method to transform
 * @param action what to change, including its bytecode precondition
 * @param failurePolicy what to do when the rule cannot be applied
 */
@ApiStability(StabilityLevel.INTERNAL)
public record TransformRuleDefinition(
        String ruleId,
        String ownerModId,
        String gameVersion,
        Set<GameSide> sides,
        MethodTarget target,
        MethodTransformAction action,
        TransformFailurePolicy failurePolicy) {

    private static final Pattern RULE_ID = Pattern.compile("[a-z][a-z0-9_]*:[a-z0-9_/]+");

    public TransformRuleDefinition {
        if (!RULE_ID.matcher(ruleId).matches()) {
            throw new IllegalArgumentException("Rule ID must look like namespace:path, got " + ruleId);
        }
        Objects.requireNonNull(ownerModId, "ownerModId");
        Objects.requireNonNull(gameVersion, "gameVersion");
        sides = Set.copyOf(sides);
        if (sides.isEmpty()) {
            throw new IllegalArgumentException("Rule " + ruleId + " must apply to at least one side");
        }
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(failurePolicy, "failurePolicy");
    }
}
