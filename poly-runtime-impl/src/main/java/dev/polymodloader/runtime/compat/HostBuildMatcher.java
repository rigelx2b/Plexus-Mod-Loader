package dev.polymodloader.runtime.compat;

import dev.polymodloader.compat.bridge.BridgeLaunchContext;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Finds the host's build of a mod built for another loader too (ADR-0026 37): a loader that runs the game (NeoForge or
 * MinecraftForge through FML) loads its build of a mod, and the Fabric or Quilt build of the same mod must not run
 * beside it. The two builds share their packages, so in one game the other build's classes are the host build's
 * classes, and its entrypoints run the host build's code a second time (Cloth Config registers its example config
 * twice and stops the game).
 *
 * <p>The same mod is recognised by, in this order: the same mod ID; the same ID as the other loader spells it (FML mod
 * IDs cannot have {@code -} or {@code .}, so Fabric's {@code cloth-config} is NeoForge's {@code cloth_config}); one of
 * the mod's provided IDs, either spelling; or at least half of the mod's classes in one host build's jar. In the 26.2
 * corpus every Fabric jar that shares classes with a NeoForge jar is that mod's own build, and the three whose IDs
 * differ (Cloth Config, Reese's Sodium Options, Sodium Extra) share 97 to 100 percent of their classes.
 *
 * <p>Host jars are read once, on the first class comparison. Not thread-safe; the runtime calls it during discovery.
 */
public final class HostBuildMatcher {

    /** Why a mod is taken for the host build's mod, strongest first. */
    public enum Evidence {
        /** The same mod ID. */
        SAME_ID,
        /** The same ID as the other loader spells it: {@code -} and {@code .} become {@code _}. */
        SAME_ID_SPELLING,
        /** One of the mod's provided IDs, either spelling. */
        PROVIDED_ID,
        /** At least half of the mod's classes are in the host build's jar. */
        SAME_CLASSES
    }

    /**
     * The host's build of a mod.
     *
     * @param hostMod the host's mod that is the same mod (for a jar with several mods, its first)
     * @param evidence why it is taken for the same mod
     * @param sharedClasses the mod's classes that the host build's jar has too; 0 unless {@code SAME_CLASSES}
     * @param classes the mod's classes; 0 unless {@code SAME_CLASSES}
     */
    public record Match(BridgeLaunchContext.LoadedMod hostMod, Evidence evidence, int sharedClasses, int classes) {

        public Match {
            Objects.requireNonNull(hostMod, "hostMod");
            Objects.requireNonNull(evidence, "evidence");
        }

        /** How the match was made, for logs: {@code "cloth_config (the same ID as NeoForge spells it)"}. */
        public String describe() {
            String why = switch (evidence) {
                case SAME_ID -> "the same mod ID";
                case SAME_ID_SPELLING -> "the same ID as " + hostMod.loader() + " spells it";
                case PROVIDED_ID -> "an ID the mod provides";
                case SAME_CLASSES -> sharedClasses + " of its " + classes + " classes are in that jar";
            };
            return hostMod.modId() + " (" + why + ")";
        }

        /**
         * The left-out mod's IDs ({@code modId} and {@code providedIds}), each to the host build's version: the
         * dependencies on them that the host's build meets.
         */
        public Map<String, String> standIns(String modId, Collection<String> providedIds) {
            Map<String, String> ids = new LinkedHashMap<>();
            ids.put(modId, hostMod.version());
            providedIds.forEach(id -> ids.putIfAbsent(id, hostMod.version()));
            return Map.copyOf(ids);
        }
    }

    private final List<BridgeLaunchContext.LoadedMod> hostMods;
    /** Each host build's classes (internal names with {@code .class}), keyed by its first mod; read on first use. */
    private Map<BridgeLaunchContext.LoadedMod, Set<String>> hostClasses;

    public HostBuildMatcher(List<BridgeLaunchContext.LoadedMod> hostMods) {
        this.hostMods = List.copyOf(hostMods);
    }

    /** {@code id} as FML spells mod IDs: lower case, with {@code _} for {@code -} and {@code .}. */
    static String spelling(String id) {
        return id.toLowerCase(Locale.ROOT).replace('-', '_').replace('.', '_');
    }

    /**
     * The host's build of the mod {@code modId} (providing {@code providedIds}) whose jar is {@code jar}, or empty
     * when the host runs no build of it.
     *
     * @throws UncheckedIOException when {@code jar} or a host jar cannot be read
     */
    public Optional<Match> find(String modId, Collection<String> providedIds, Path jar) {
        for (BridgeLaunchContext.LoadedMod mod : hostMods) {
            if (mod.modId().equals(modId)) {
                return Optional.of(new Match(mod, Evidence.SAME_ID, 0, 0));
            }
        }
        String spelled = spelling(modId);
        for (BridgeLaunchContext.LoadedMod mod : hostMods) {
            if (mod.modId().equals(spelled)) {
                return Optional.of(new Match(mod, Evidence.SAME_ID_SPELLING, 0, 0));
            }
        }
        for (String provided : providedIds) {
            for (BridgeLaunchContext.LoadedMod mod : hostMods) {
                if (mod.modId().equals(provided) || mod.modId().equals(spelling(provided))) {
                    return Optional.of(new Match(mod, Evidence.PROVIDED_ID, 0, 0));
                }
            }
        }
        Set<String> classes = classes(jar);
        if (classes.isEmpty()) {
            return Optional.empty();
        }
        Match best = null;
        for (Map.Entry<BridgeLaunchContext.LoadedMod, Set<String>> build :
                hostClasses().entrySet()) {
            int shared = 0;
            for (String name : classes) {
                if (build.getValue().contains(name)) {
                    shared++;
                }
            }
            if (shared * 2 >= classes.size() && (best == null || shared > best.sharedClasses())) {
                best = new Match(build.getKey(), Evidence.SAME_CLASSES, shared, classes.size());
            }
        }
        return Optional.ofNullable(best);
    }

    private Map<BridgeLaunchContext.LoadedMod, Set<String>> hostClasses() {
        if (hostClasses == null) {
            Map<String, BridgeLaunchContext.LoadedMod> firstOfBuild = new LinkedHashMap<>();
            for (BridgeLaunchContext.LoadedMod mod : hostMods) {
                if (mod.jar() != null) {
                    firstOfBuild.putIfAbsent(mod.jar() + "!/" + mod.nestedEntry(), mod);
                }
            }
            hostClasses = new HashMap<>();
            for (BridgeLaunchContext.LoadedMod mod : firstOfBuild.values()) {
                hostClasses.put(
                        mod,
                        mod.nestedEntry() == null ? classes(mod.jar()) : nestedClasses(mod.jar(), mod.nestedEntry()));
            }
        }
        return hostClasses;
    }

    private static Set<String> classes(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            List<String> names = new ArrayList<>();
            zip.stream().map(ZipEntry::getName).forEach(names::add);
            return ownClasses(names);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read the classes of " + jar, e);
        }
    }

    private static Set<String> nestedClasses(Path container, String entry) {
        try (ZipFile zip = new ZipFile(container.toFile())) {
            ZipEntry nested = zip.getEntry(entry);
            if (nested == null) {
                throw new IOException(entry + " is not in it");
            }
            List<String> names = new ArrayList<>();
            try (InputStream in = zip.getInputStream(nested);
                    ZipInputStream inner = new ZipInputStream(in)) {
                for (ZipEntry next = inner.getNextEntry(); next != null; next = inner.getNextEntry()) {
                    names.add(next.getName());
                }
            }
            return ownClasses(names);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read the classes of " + container + "!/" + entry, e);
        }
    }

    /** The class files among {@code names}, without those under {@code META-INF/} and {@code module-info}. */
    private static Set<String> ownClasses(List<String> names) {
        Set<String> classes = new HashSet<>();
        for (String name : names) {
            if (name.endsWith(".class") && !name.startsWith("META-INF/") && !name.equals("module-info.class")) {
                classes.add(name);
            }
        }
        return classes;
    }
}
