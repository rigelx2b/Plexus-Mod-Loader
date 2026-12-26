package dev.plexusmodloader.compat.forge.fml;

import com.electronwill.nightconfig.toml.TomlFormat;
import cpw.mods.jarhandling.SecureJar;
import dev.plexusmodloader.compat.forge.NeoForgeLaunch;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraftforge.fml.loading.moddiscovery.ModFile;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import net.minecraftforge.fml.loading.moddiscovery.ModFileParser;
import net.minecraftforge.fml.loading.moddiscovery.ModInfo;
import net.minecraftforge.forgespi.language.IConfigurable;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.forgespi.language.ModFileScanData;
import net.minecraftforge.forgespi.locating.IModFile;
import net.minecraftforge.forgespi.locating.IModProvider;

/**
 * Forge on NeoForge (ADR-0051 38): Forge's own records of the Forge mods' files, for Forge's loading mod list. Forge's
 * launch, which builds them, does not run on NeoForge; the host builds them as it does, from each Forge mod jar handed to
 * FML: Forge's {@code ModFile} with Forge's own {@code mods.toml} parser ({@code ModFileParser.modsTomlParser}), which
 * makes Forge's {@code ModFileInfo} and {@code ModInfo} of it, and Forge's own scan of its classes ({@code
 * ModFile.compileContent}), started at once on another thread as Forge starts it. The jar is read through {@link
 * ForgeModJar}, without the packages FML does not get either (ADR-0051 35).
 *
 * <p>Forge's {@code ModList} reads these through Forge's loading mod list when it is initialised ({@link
 * ForgeModList#prepare}), so its mod file members ({@code getModFileById}, {@code getModFiles}, {@code getAllScanData})
 * answer with Forge's own objects. They cover the Forge mods the host runs and, as Forge's launch does, {@code
 * minecraft} and {@code forge} (ADR-0051 75), without a scan of their classes: not NeoForge's or other loaders' mods.
 *
 * <p>Thread: {@link #read} on the launching thread, before FML starts; the scans run on the common pool.
 */
final class ForgeModFiles {

    /** Forge's mod provider of the files: it lists their classes for Forge's scan, as Forge's own provider does. */
    private static final IModProvider PROVIDER = new IModProvider() {
        @Override
        public String name() {
            return "plexusmodloader";
        }

        @Override
        public void scanFile(IModFile file, Consumer<Path> classes) {
            ((ForgeModJar) file.getSecureJar()).classes().forEach(classes);
            // Forge's provider records the jar's signature status; the host's jars have no signature data
            // (ForgeModJar).
            file.setSecurityStatus(SecureJar.Status.NONE);
        }

        @Override
        public void initArguments(Map<String, ?> arguments) {}

        @Override
        public boolean isValid(IModFile file) {
            return true;
        }
    };

    /** Forge's information about each Forge mod {@link #read} read, by mod ID. */
    private static final Map<String, ModInfo> BY_ID = new ConcurrentHashMap<>();

    private ForgeModFiles() {}

    /** Forge's view of the values of a {@code mods.toml} that no file holds; {@code mods} are its {@code [[mods]]}. */
    private record Values(Map<String, String> values, List<Values> mods) implements IConfigurable {

        @Override
        @SuppressWarnings("unchecked")
        public <T> Optional<T> getConfigElement(String... key) {
            return key.length == 1 ? Optional.ofNullable((T) values.get(key[0])) : Optional.empty();
        }

        @Override
        public List<? extends IConfigurable> getConfigList(String... key) {
            return key.length == 1 && key[0].equals("mods") ? mods : List.of();
        }
    }

    /** What Forge's sorted loading state ({@code ModSorter.State}) holds: the files, and their mods in that order. */
    record Read(List<ModFile> files, List<ModInfo> mods) {}

    /**
     * Forge's files of the Forge mod {@code jars}, in that order, each without the classes of its {@code hidden}
     * packages.
     *
     * @throws IllegalStateException with {@code PLEXUS-COMPAT-230} when Forge's parser finds no {@code mods.toml} in a
     *     jar, rejects a jar's {@code mods.toml}, or two jars declare the same mod ID
     */
    static Read read(List<Path> jars, Map<Path, Set<String>> hidden, List<NeoForgeLaunch.ForgeLaunchFile> launchFiles) {
        // NightConfig picks the format of mods.toml by its extension, among the formats it has loaded.
        TomlFormat.instance();
        List<ModFile> files = new ArrayList<>();
        List<ModInfo> mods = new ArrayList<>();
        Map<String, Path> declared = new HashMap<>();
        for (NeoForgeLaunch.ForgeLaunchFile launchFile : launchFiles) {
            ModFile file = launchFile(launchFile);
            files.add(file);
            file.getModInfos().forEach(mod -> mods.add((ModInfo) mod));
        }
        for (Path jar : jars) {
            ForgeModJar secureJar = new ForgeModJar(jar, hidden.getOrDefault(jar, Set.of()));
            ModFile file;
            try {
                file = new ModFile(secureJar, PROVIDER, ModFileParser::modsTomlParser);
            } catch (RuntimeException e) {
                // Forge's parser rejects the mods.toml (its InvalidModFileException among them), as Forge's launch
                // would.
                throw new IllegalStateException(
                        "PLEXUS-COMPAT-230 Forge's mods.toml parser rejects " + jar.getFileName()
                                + ", which Forge on NeoForge handed to FML; stopping launch: " + e,
                        e);
            }
            if (file.getModFileInfo() == null || file.getModInfos().isEmpty()) {
                throw new IllegalStateException("PLEXUS-COMPAT-230 Forge's mods.toml parser found no mods in "
                        + jar.getFileName() + ", which Forge on NeoForge handed to FML; stopping launch");
            }
            for (IModInfo mod : file.getModInfos()) {
                Path other = declared.putIfAbsent(mod.getModId(), jar);
                if (other != null) {
                    throw new IllegalStateException(
                            "PLEXUS-COMPAT-230 Forge mod ID " + mod.getModId() + " is declared by "
                                    + other.getFileName() + " and " + jar.getFileName() + "; stopping launch");
                }
                mods.add((ModInfo) mod);
                BY_ID.put(mod.getModId(), (ModInfo) mod);
            }
            // FML defines the file as the module named by its first mod's ID (ADR-0051 F-N2).
            secureJar.name(file.getModInfos().getFirst().getModId());
            file.setFutureScanResult(
                    CompletableFuture.supplyAsync(file::compileContent).whenComplete(file::setScanResult));
            files.add(file);
        }
        return new Read(List.copyOf(files), List.copyOf(mods));
    }

    /**
     * The record of a file Forge's own launch adds, built as Forge's {@code MinecraftLocator} builds {@code minecraft}'s.
     * A mod's Mixin plugin looks its dependencies up in it: Inventory Profiles Next 2.3.8 turns all its mixins off when
     * {@code ModList.getModFileById("forge")} is {@code null}, and then stops the game at its first accessor.
     */
    private static ModFile launchFile(NeoForgeLaunch.ForgeLaunchFile launch) {
        ForgeModJar jar = new ForgeModJar(launch.jar(), Set.of());
        ModFile file = new ModFile(jar, PROVIDER, modFile -> {
            boolean minecraft = launch.id().equals("minecraft");
            Values mod = new Values(
                    Map.of("modId", launch.id(), "version", launch.version(), "displayName", launch.name()), List.of());
            Values root = new Values(
                    Map.of(
                            "modLoader",
                            minecraft ? "minecraft" : "javafml",
                            "loaderVersion",
                            minecraft ? "1" : "[24,]",
                            "license",
                            launch.license()),
                    List.of(mod));
            return new ModFileInfo((ModFile) modFile, root, info -> {}, List.of());
        });
        jar.name(launch.id());
        ModFileScanData noClasses = new ModFileScanData();
        file.setFutureScanResult(CompletableFuture.completedFuture(noClasses));
        file.setScanResult(noClasses, null);
        return file;
    }

    /**
     * Forge's own information about the Forge mod FML loads as {@code info}, whose file's jar now has the name of the
     * module FML defined for that file: its ID, as Forge's {@code FMLModContainer} finds the module by it.
     *
     * @throws IllegalStateException with {@code PLEXUS-COMPAT-230} when {@link #read} did not read that mod
     */
    static ModInfo of(net.neoforged.neoforgespi.language.IModInfo info) {
        ModInfo forge = BY_ID.get(info.getModId());
        if (forge == null) {
            throw new IllegalStateException("PLEXUS-COMPAT-230 Forge's parser did not read the Forge mod "
                    + info.getModId() + ", which FML loads; stopping launch");
        }
        ((ForgeModJar) forge.getOwningFile().getFile().getSecureJar())
                .name(info.getOwningFile().getFile().getId());
        return forge;
    }
}
