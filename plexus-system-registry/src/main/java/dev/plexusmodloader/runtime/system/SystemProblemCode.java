package dev.plexusmodloader.runtime.system;

/** Stable error codes for system registration, replacement and extension. */
public enum SystemProblemCode {
    CONFLICTING_REPLACEMENTS("PLEXUS-SYSTEM-001"),
    UNKNOWN_SYSTEM("PLEXUS-SYSTEM-002"),
    PROVIDER_FAILED("PLEXUS-SYSTEM-003"),
    NOT_REPLACEABLE("PLEXUS-SYSTEM-004"),
    INVALID_OVERRIDE("PLEXUS-SYSTEM-005"),
    // PLEXUS-SYSTEM-006 is reported by the version adapters' hooks: the game asked for a system before it was bound.
    UNKNOWN_POINT("PLEXUS-SYSTEM-007"),
    NOT_EXTENDABLE("PLEXUS-SYSTEM-008"),
    EXTENSION_ORDER_CYCLE("PLEXUS-SYSTEM-009"),
    EXTENSION_FAILED("PLEXUS-SYSTEM-010"),
    EXTENSION_DISABLED("PLEXUS-SYSTEM-011");

    private final String code;

    SystemProblemCode(String code) {
        this.code = code;
    }

    /** The stable code, for example {@code PLEXUS-SYSTEM-001}. */
    public String code() {
        return code;
    }
}
