package dev.voidmodloader.runtime.metadata;

/** Stable error codes for {@code void.mod.json} problems (design doc §7.2, §10). */
public enum MetadataProblemCode {
    INVALID_JSON("VML-METADATA-001", Severity.ERROR),
    MISSING_FIELD("VML-METADATA-002", Severity.ERROR),
    WRONG_TYPE("VML-METADATA-003", Severity.ERROR),
    UNSUPPORTED_SCHEMA_VERSION("VML-METADATA-004", Severity.ERROR),
    INVALID_MOD_ID("VML-METADATA-005", Severity.ERROR),
    INVALID_VERSION("VML-METADATA-006", Severity.ERROR),
    INVALID_ENVIRONMENT("VML-METADATA-007", Severity.ERROR),
    INVALID_ENTRYPOINT("VML-METADATA-008", Severity.ERROR),
    INVALID_VERSION_RANGE("VML-METADATA-009", Severity.ERROR),
    FEATURE_NOT_SUPPORTED_YET("VML-METADATA-010", Severity.ERROR),
    UNKNOWN_FIELD("VML-METADATA-011", Severity.WARNING),
    MISSING_CAPABILITY("VML-METADATA-012", Severity.ERROR),
    UNKNOWN_CAPABILITY("VML-METADATA-013", Severity.WARNING),
    INVALID_SYSTEM_REPLACEMENT("VML-METADATA-014", Severity.ERROR),
    INVALID_TRANSFORM_DECLARATION("VML-METADATA-015", Severity.ERROR);

    /** Whether a problem blocks loading the mod. */
    public enum Severity {
        ERROR,
        WARNING
    }

    private final String code;
    private final Severity severity;

    MetadataProblemCode(String code, Severity severity) {
        this.code = code;
        this.severity = severity;
    }

    /** The stable code, for example {@code VML-METADATA-005}. */
    public String code() {
        return code;
    }

    public Severity severity() {
        return severity;
    }
}
