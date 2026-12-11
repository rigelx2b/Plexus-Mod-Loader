package dev.plexusmodloader.compat.forge.fml;

import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraftforge.forgespi.language.IConfigurable;
import net.minecraftforge.forgespi.language.IModFileInfo;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.forgespi.locating.ForgeFeature;
import org.apache.maven.artifact.versioning.ArtifactVersion;

/**
 * Forge on NeoForge (ADR-0051, F-N2): FML's information about a MinecraftForge mod as Forge's SPI ({@code forgespi}) has
 * it, for Forge's own {@code FMLModContainer}. It answers the mod's ID, names, version, namespace, properties and
 * configuration from FML's, and the mod's file, dependencies and features from Forge's own {@code ModInfo} of it, which
 * the host built with Forge's parser ({@link ForgeModFiles}, ADR-0051 38). So the container reads the file's module name
 * (the module FML defined in its game layer, {@link ForgeModFiles#of}) and the jar's manifest ({@code Add-Opens}, {@code
 * Add-Exports}) from Forge's file, and a mod gets the same file and dependencies through its container as through
 * Forge's {@code ModList} and loading mod list.
 *
 * <p>Thread: immutable.
 */
final class ForgeModView implements IModInfo {

    private final net.neoforged.neoforgespi.language.IModInfo info;
    private final IModInfo forge;

    /** The view of FML's {@code info} of a Forge mod, with {@code forge}, Forge's own information about it. */
    ForgeModView(net.neoforged.neoforgespi.language.IModInfo info, IModInfo forge) {
        this.info = info;
        this.forge = forge;
    }

    @Override
    public IModFileInfo getOwningFile() {
        return forge.getOwningFile();
    }

    @Override
    public String getModId() {
        return info.getModId();
    }

    @Override
    public String getDisplayName() {
        return info.getDisplayName();
    }

    @Override
    public String getDescription() {
        return info.getDescription();
    }

    @Override
    public ArtifactVersion getVersion() {
        return info.getVersion();
    }

    @Override
    public List<? extends ModVersion> getDependencies() {
        return forge.getDependencies();
    }

    @Override
    public List<? extends ForgeFeature.Bound> getForgeFeatures() {
        return forge.getForgeFeatures();
    }

    @Override
    public String getNamespace() {
        return info.getNamespace();
    }

    @Override
    public Map<String, Object> getModProperties() {
        return info.getModProperties();
    }

    @Override
    public Optional<URL> getUpdateURL() {
        return info.getUpdateURL();
    }

    @Override
    public Optional<URL> getModURL() {
        return info.getModURL();
    }

    @Override
    public Optional<String> getLogoFile() {
        return info.getLogoFile();
    }

    @Override
    public boolean getLogoBlur() {
        return info.getLogoBlur();
    }

    @Override
    public IConfigurable getConfig() {
        return new Configurable(info.getConfig());
    }

    @Override
    public String toString() {
        return info.getModId() + " " + info.getVersion();
    }

    /** FML's configuration of the mod, as Forge's {@link IConfigurable}. */
    private record Configurable(net.neoforged.neoforgespi.language.IConfigurable config) implements IConfigurable {

        @Override
        public <T> Optional<T> getConfigElement(String... key) {
            return config.getConfigElement(key);
        }

        @Override
        public List<? extends IConfigurable> getConfigList(String... key) {
            return config.getConfigList(key).stream().map(Configurable::new).toList();
        }
    }
}
