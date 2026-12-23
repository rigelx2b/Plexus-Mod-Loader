package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.bridge.HostClassCopies;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.neoforged.fml.jarcontents.JarContents;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;

/**
 * FML's mods folder, as Plexus Mod Loader sees it (ADR-0026): the NeoForge mods it found there and left in. The Fabric
 * and Plexus Mods in the same folder are not FML's, so FML never reports them as files it cannot read.
 */
final class PlexusModsLocator implements IModFileCandidateLocator {

    private final List<Path> modJars;
    private final Map<Path, Set<String>> hiddenPackages;

    private final Map<Path, Path> addedContent;

    PlexusModsLocator(List<Path> modJars, Map<Path, Set<String>> hiddenPackages, Map<Path, Path> addedContent) {
        this.addedContent = Map.copyOf(addedContent);
        this.modJars = List.copyOf(modJars);
        this.hiddenPackages = Map.copyOf(hiddenPackages);
    }

    /**
     * Each jar is a NeoForge mod Plexus Mod Loader read, so a jar FML cannot read is an error, as from FML's folder. A jar
     * FML already located is left to FML, as its own mods folder locator does: an early service jar (FML loaded it
     * before discovery and takes the mods nested in it from its JarJar), which FML would otherwise also see as a library
     * that hides the mod nested in it. A jar with {@code hiddenPackages} goes to FML without them (ADR-0051 35), so that its
     * module does not export packages the host's own modules export, and without the entries named there exactly (its
     * service provider files that name no class it has, ADR-0051 44). A jar with {@code addedContent} goes with that
     * folder as a second content root (ADR-0051 169).
     */
    @Override
    public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        for (Path jar : modJars) {
            Path path = jar.toAbsolutePath().normalize();
            if (context.isLocated(path)) {
                continue;
            }
            Set<String> hidden = hiddenPackages.getOrDefault(path, Set.of());
            Path added = addedContent.get(path);
            if (hidden.isEmpty() && added == null) {
                pipeline.addPath(path, ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.ERROR);
                continue;
            }
            JarContents contents;
            try {
                List<JarContents.FilteredPath> roots = new ArrayList<>();
                roots.add(
                        hidden.isEmpty()
                                ? new JarContents.FilteredPath(path)
                                : new JarContents.FilteredPath(
                                        path,
                                        entry -> !HostClassCopies.inPackages(trimmed(entry), hidden)
                                                && !hidden.contains(trimmed(entry))));
                if (added != null) {
                    roots.add(new JarContents.FilteredPath(added));
                }
                contents = JarContents.ofFilteredPaths(roots);
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to open " + path, e);
            }
            pipeline.addJarContent(contents, ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.ERROR);
        }
    }

    /** An entry name as {@link HostClassCopies} reads it: without a leading or trailing {@code /}. */
    private static String trimmed(String entry) {
        String name = entry.startsWith("/") ? entry.substring(1) : entry;
        return name.endsWith("/") ? name.substring(0, name.length() - 1) + "/x" : name;
    }

    @Override
    public String toString() {
        return "{Plexus Mod Loader's NeoForge mods (" + modJars.size() + ")}";
    }
}
