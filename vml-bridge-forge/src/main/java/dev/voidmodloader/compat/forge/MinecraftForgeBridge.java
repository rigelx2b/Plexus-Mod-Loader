package dev.voidmodloader.compat.forge;

/** Diagnoses MinecraftForge mods ({@code META-INF/mods.toml}). */
public final class MinecraftForgeBridge extends FmlModsTomlBridge {

    @Override
    public String loaderName() {
        return "MinecraftForge";
    }

    @Override
    public String metadataPath() {
        return "META-INF/mods.toml";
    }
}
