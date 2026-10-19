package dev.voidmodloader.runtime.discovery;

/**
 * Which loader a jar was built for, decided by the metadata file it contains (design doc §11 step
 * 5, "Compatibility Classification").
 */
public enum ModFileKind {
    /** Contains {@code void.mod.json}. */
    VML_NATIVE("void.mod.json"),
    /** Contains {@code fabric.mod.json}. */
    FABRIC("fabric.mod.json"),
    /** Contains {@code META-INF/neoforge.mods.toml}. */
    NEOFORGE("META-INF/neoforge.mods.toml"),
    /** Contains {@code META-INF/mods.toml} (MinecraftForge). */
    FORGE("META-INF/mods.toml"),
    /** No known mod metadata. */
    UNKNOWN("");

    private final String metadataPath;

    ModFileKind(String metadataPath) {
        this.metadataPath = metadataPath;
    }

    /** Path of the metadata file that identifies this kind inside a jar. */
    public String metadataPath() {
        return metadataPath;
    }
}
