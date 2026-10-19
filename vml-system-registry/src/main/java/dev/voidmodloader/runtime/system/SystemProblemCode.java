package dev.voidmodloader.runtime.system;

/** Stable error codes for system registration and replacement. */
public enum SystemProblemCode {
    CONFLICTING_REPLACEMENTS("VML-SYSTEM-001"),
    UNKNOWN_SYSTEM("VML-SYSTEM-002"),
    PROVIDER_FAILED("VML-SYSTEM-003"),
    NOT_REPLACEABLE("VML-SYSTEM-004"),
    INVALID_OVERRIDE("VML-SYSTEM-005");

    private final String code;

    SystemProblemCode(String code) {
        this.code = code;
    }

    /** The stable code, for example {@code VML-SYSTEM-001}. */
    public String code() {
        return code;
    }
}
