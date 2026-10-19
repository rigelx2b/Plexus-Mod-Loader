package dev.voidmodloader.runtime.dependency;

/** Stable error codes for problems between mods. */
public enum DependencyProblemCode {
    DUPLICATE_MOD_ID("VML-DEPENDENCY-001"),
    MISSING_DEPENDENCY("VML-DEPENDENCY-002"),
    DEPENDENCY_VERSION_MISMATCH("VML-DEPENDENCY-003"),
    DEPENDENCY_CYCLE("VML-DEPENDENCY-004"),
    CONFLICTING_MODS("VML-DEPENDENCY-005"),
    WRONG_ENVIRONMENT("VML-DEPENDENCY-006"),
    UNSUPPORTED_MINECRAFT_VERSION("VML-DEPENDENCY-007"),
    RESERVED_MOD_ID("VML-DEPENDENCY-008");

    private final String code;

    DependencyProblemCode(String code) {
        this.code = code;
    }

    /** The stable code, for example {@code VML-DEPENDENCY-002}. */
    public String code() {
        return code;
    }
}
