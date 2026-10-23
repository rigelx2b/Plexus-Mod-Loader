package dev.polymodloader.compat.forge.fml;

import java.nio.file.Path;
import java.util.List;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;

/**
 * FML's mods folder, as Poly Mod Loader sees it (ADR-0026): the NeoForge mods it found there and left in. The Fabric
 * and Poly Mods in the same folder are not FML's, so FML never reports them as files it cannot read.
 */
final class PolyModsLocator implements IModFileCandidateLocator {

    private final List<Path> modJars;

    PolyModsLocator(List<Path> modJars) {
        this.modJars = List.copyOf(modJars);
    }

    /** Each jar is a NeoForge mod Poly Mod Loader read, so a jar FML cannot read is an error, as from FML's folder. */
    @Override
    public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        for (Path jar : modJars) {
            pipeline.addPath(jar, ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.ERROR);
        }
    }

    @Override
    public String toString() {
        return "{Poly Mod Loader's NeoForge mods (" + modJars.size() + ")}";
    }
}
