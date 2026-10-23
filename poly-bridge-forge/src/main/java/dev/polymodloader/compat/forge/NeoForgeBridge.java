package dev.polymodloader.compat.forge;

/** Diagnoses NeoForge mods ({@code META-INF/neoforge.mods.toml}). */
public final class NeoForgeBridge extends FmlModsTomlBridge {

    @Override
    public String loaderName() {
        return "NeoForge";
    }

    @Override
    public String metadataPath() {
        return "META-INF/neoforge.mods.toml";
    }
}
