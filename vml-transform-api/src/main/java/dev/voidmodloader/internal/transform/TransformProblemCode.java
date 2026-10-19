package dev.voidmodloader.internal.transform;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Stable error codes for transformation problems. */
@ApiStability(StabilityLevel.INTERNAL)
public enum TransformProblemCode {
    TARGET_CLASS_NOT_FOUND("VML-TRANSFORM-001"),
    TARGET_METHOD_NOT_FOUND("VML-TRANSFORM-002"),
    PRECONDITION_FAILED("VML-TRANSFORM-003"),
    CONFLICTING_RULES("VML-TRANSFORM-004"),
    VERIFICATION_FAILED("VML-TRANSFORM-005"),
    GAME_VERSION_MISMATCH("VML-TRANSFORM-006"),
    DUPLICATE_RULE_ID("VML-TRANSFORM-007");

    private final String code;

    TransformProblemCode(String code) {
        this.code = code;
    }

    /** The stable code, for example {@code VML-TRANSFORM-003}. */
    public String code() {
        return code;
    }
}
