package dev.polyloader.runtime.compat;

import dev.polyloader.compat.bridge.BridgeAssessment;
import dev.polyloader.compat.bridge.BridgedDependency;
import dev.polyloader.compat.bridge.CompatibilityFinding;
import dev.polyloader.compat.bridge.ModLoaderBridge;
import dev.polyloader.runtime.discovery.ForeignModResolver.ForeignMod;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Decides which mods of other loaders load, given every installed mod of every loader (design doc §13).
 * A foreign mod loads only when each of its required dependencies is a loadable mod (of any loader) or part
 * of the environment ({@code minecraft}, {@code java}, the bridge's built-in IDs) in an accepted version,
 * nothing it {@code breaks} is present, no other loadable mod uses its ID, and its classes link against this
 * launch ({@link ModLinkVerifier}). Blocking one mod can block the mods that need it; that is repeated until
 * nothing changes, so every blocked mod says why, including "installed but blocked" chains.
 *
 * <p>Findings added here:
 *
 * <ul>
 *   <li>{@code POLY-COMPAT-114} (blocking): a required dependency is missing, not loaded, or the wrong version
 *       (also {@code minecraft} and {@code java})
 *   <li>{@code POLY-COMPAT-115} (blocking): a mod it declares to break is installed in a matching version
 *   <li>{@code POLY-COMPAT-116} (warning): a mod it declares a conflict with is installed
 *   <li>{@code POLY-COMPAT-117} (blocking): another installed mod uses the same ID
 * </ul>
 *
 * <p>Native mods are not decided here; {@link dev.polyloader.runtime.dependency.ModDependencyResolver} checks
 * them with the result of this class.
 */
public final class CrossLoaderModResolver {

    /** Checks the classes of one foreign mod against the jars that will be loaded with it. */
    @FunctionalInterface
    public interface LinkCheck {
        List<CompatibilityFinding> verify(ForeignMod mod, Collection<Path> otherJars);
    }

    /**
     * @param mods every foreign mod in input order, with its final assessment
     * @param loadable the foreign mods that load
     * @param loadableVersions every ID (provided ones included) of the loadable foreign mods to its version
     * @param unavailable every ID of an installed foreign mod that does not load, to the reason
     */
    public record Result(
            List<ForeignMod> mods,
            List<ForeignMod> loadable,
            Map<String, String> loadableVersions,
            Map<String, String> unavailable) {}

    /**
     * Resolves {@code foreign} together with the native mods.
     *
     * @param nativeVersions ID of each native mod to its version
     * @param nativeJars the native mod jars, which foreign mods may link against
     * @param gameVersion Minecraft version of this launch
     * @param javaVersion Java feature version of this launch, such as {@code 25}
     * @param linkCheck class checks for mods that pass the metadata checks; {@code null} skips them
     */
    public Result resolve(
            List<ForeignMod> foreign,
            Map<String, String> nativeVersions,
            Collection<Path> nativeJars,
            String gameVersion,
            String javaVersion,
            LinkCheck linkCheck) {
        List<ForeignMod> mods = new ArrayList<>(foreign);
        blockDuplicates(mods, nativeVersions);
        Map<Integer, ForeignMod> beforeDependencyChecks = new HashMap<>();
        while (true) {
            boolean changed;
            do {
                changed = false;
                Map<String, ForeignMod> providers = providers(mods);
                Map<String, String> unavailable = unavailable(mods);
                for (int i = 0; i < mods.size(); i++) {
                    ForeignMod mod = mods.get(i);
                    if (!mod.assessment().status().loadable()) {
                        continue;
                    }
                    List<CompatibilityFinding> problems =
                            dependencyProblems(mod, providers, unavailable, nativeVersions, gameVersion, javaVersion);
                    if (!problems.isEmpty()) {
                        beforeDependencyChecks.put(i, mod);
                        mods.set(i, mod.withFindings(problems));
                        changed = true;
                    }
                }
            } while (changed);
            if (linkCheck == null) {
                break;
            }
            boolean linkBlocked = false;
            Map<Integer, List<CompatibilityFinding>> notes = new HashMap<>();
            for (int i = 0; i < mods.size(); i++) {
                ForeignMod mod = mods.get(i);
                if (!mod.assessment().status().loadable()) {
                    continue;
                }
                List<Path> others = new ArrayList<>(nativeJars);
                for (ForeignMod other : mods) {
                    if (other != mod && other.assessment().status().loadable()) {
                        others.add(other.jar());
                    }
                }
                List<CompatibilityFinding> findings = linkCheck.verify(mod, others);
                if (findings.stream().anyMatch(CompatibilityFinding::blocking)) {
                    mods.set(i, mod.withFindings(findings));
                    linkBlocked = true;
                } else {
                    notes.put(i, findings);
                }
            }
            if (!linkBlocked) {
                notes.forEach(
                        (index, findings) -> mods.set(index, mods.get(index).withFindings(findings)));
                break;
            }
        }
        // A mod is blocked as soon as one dependency fails, possibly before another of its dependencies was
        // blocked too; give every such mod the full list of reasons, as of the final state.
        Map<String, ForeignMod> finalProviders = providers(mods);
        Map<String, String> finalUnavailable = unavailable(mods);
        beforeDependencyChecks.forEach((index, original) -> mods.set(
                index,
                original.withFindings(dependencyProblems(
                        original, finalProviders, finalUnavailable, nativeVersions, gameVersion, javaVersion))));
        addConflictWarnings(mods, nativeVersions);
        List<ForeignMod> loadable = mods.stream()
                .filter(mod -> mod.assessment().status().loadable())
                .toList();
        Map<String, String> versions = new TreeMap<>();
        for (ForeignMod mod : loadable) {
            for (String id : mod.assessment().allIds()) {
                versions.put(id, mod.assessment().version());
            }
        }
        return new Result(List.copyOf(mods), loadable, versions, unavailable(mods));
    }

    /** A loadable foreign mod whose ID (or provided ID) another installed mod also uses is blocked. */
    private static void blockDuplicates(List<ForeignMod> mods, Map<String, String> nativeVersions) {
        Map<String, List<Integer>> owners = new LinkedHashMap<>();
        for (int i = 0; i < mods.size(); i++) {
            if (mods.get(i).assessment().status().loadable()) {
                for (String id : mods.get(i).assessment().allIds()) {
                    List<Integer> indexes = owners.computeIfAbsent(id, key -> new ArrayList<>());
                    if (!indexes.contains(i)) {
                        indexes.add(i);
                    }
                }
            }
        }
        for (Map.Entry<String, List<Integer>> owner : owners.entrySet()) {
            String id = owner.getKey();
            List<Integer> indexes = owner.getValue();
            String reason;
            if (nativeVersions.containsKey(id)) {
                reason = "the ID '" + id + "' is also the ID of an installed PolyLoader Native mod; remove one of them";
            } else if (indexes.size() > 1) {
                reason = "the ID '" + id + "' is used by " + indexes.size() + " installed jars ("
                        + String.join(
                                ", ",
                                indexes.stream()
                                        .map(index -> mods.get(index)
                                                .jar()
                                                .getFileName()
                                                .toString())
                                        .toList())
                        + "); keep only one";
            } else {
                continue;
            }
            for (int index : indexes) {
                mods.set(
                        index,
                        mods.get(index)
                                .withFindings(List.of(
                                        new CompatibilityFinding("POLY-COMPAT-117", true, "duplicate ID", reason))));
            }
        }
    }

    private static List<CompatibilityFinding> dependencyProblems(
            ForeignMod mod,
            Map<String, ForeignMod> providers,
            Map<String, String> unavailable,
            Map<String, String> nativeVersions,
            String gameVersion,
            String javaVersion) {
        List<CompatibilityFinding> problems = new ArrayList<>();
        for (BridgedDependency dependency : mod.assessment().dependencies()) {
            if (dependency.kind() != BridgedDependency.Kind.REQUIRED
                    && dependency.kind() != BridgedDependency.Kind.BREAKS) {
                continue;
            }
            Provider provider =
                    provider(dependency.modId(), mod, providers, unavailable, nativeVersions, gameVersion, javaVersion);
            String name = displayName(dependency.modId());
            if (dependency.kind() == BridgedDependency.Kind.BREAKS) {
                if (provider.version() != null && dependency.accepts().test(provider.version())) {
                    problems.add(new CompatibilityFinding(
                            "POLY-COMPAT-115",
                            true,
                            "breaks",
                            "declares that it breaks " + name + " " + dependency.requirement() + ", and version "
                                    + provider.version() + " is installed; remove one of them"));
                }
                continue;
            }
            if (provider.version() == null) {
                problems.add(new CompatibilityFinding(
                        "POLY-COMPAT-114",
                        true,
                        "dependencies",
                        "requires " + name + " " + dependency.requirement() + ", "
                                + (provider.unavailableReason() == null
                                        ? "which is not installed"
                                        : "which is installed but not loaded: " + provider.unavailableReason())));
            } else if (!dependency.accepts().test(provider.version())) {
                problems.add(new CompatibilityFinding(
                        "POLY-COMPAT-114",
                        true,
                        "dependencies",
                        "requires " + name + " " + dependency.requirement() + ", but " + provider.version() + " is "
                                + (dependency.modId().equals("minecraft")
                                        ? "running (the mod was built for another Minecraft version)"
                                        : dependency.modId().equals("java") ? "running" : "installed")));
            }
        }
        return problems;
    }

    private static void addConflictWarnings(List<ForeignMod> mods, Map<String, String> nativeVersions) {
        Map<String, ForeignMod> providers = providers(mods);
        for (int i = 0; i < mods.size(); i++) {
            ForeignMod mod = mods.get(i);
            if (!mod.assessment().status().loadable()) {
                continue;
            }
            List<CompatibilityFinding> warnings = new ArrayList<>();
            for (BridgedDependency dependency : mod.assessment().dependencies()) {
                if (dependency.kind() != BridgedDependency.Kind.CONFLICTS) {
                    continue;
                }
                String version = nativeVersions.get(dependency.modId());
                ForeignMod other = providers.get(dependency.modId());
                if (version == null && other != null && other != mod) {
                    version = other.assessment().version();
                }
                if (version != null && dependency.accepts().test(version)) {
                    warnings.add(new CompatibilityFinding(
                            "POLY-COMPAT-116",
                            false,
                            "conflicts",
                            "declares a conflict with " + dependency.modId() + " " + dependency.requirement()
                                    + ", and version " + version + " is installed; both are loaded"));
                }
            }
            mods.set(i, mod.withFindings(warnings));
        }
    }

    private record Provider(String version, String unavailableReason) {}

    private static Provider provider(
            String id,
            ForeignMod mod,
            Map<String, ForeignMod> providers,
            Map<String, String> unavailable,
            Map<String, String> nativeVersions,
            String gameVersion,
            String javaVersion) {
        ModLoaderBridge bridge = mod.bridge();
        if (id.equals("minecraft")) {
            return new Provider(gameVersion, null);
        }
        if (id.equals("java")) {
            return new Provider(javaVersion, null);
        }
        if (bridge.builtInMods().containsKey(id)) {
            return new Provider(bridge.builtInMods().get(id), null);
        }
        if (bridge.unavailableBuiltInMods().containsKey(id)) {
            return new Provider(null, bridge.unavailableBuiltInMods().get(id));
        }
        if (nativeVersions.containsKey(id)) {
            return new Provider(nativeVersions.get(id), null);
        }
        ForeignMod other = providers.get(id);
        if (other != null && other != mod) {
            return new Provider(other.assessment().version(), null);
        }
        return new Provider(null, unavailable.get(id));
    }

    private static Map<String, ForeignMod> providers(List<ForeignMod> mods) {
        Map<String, ForeignMod> providers = new HashMap<>();
        for (ForeignMod mod : mods) {
            if (mod.assessment().status().loadable()) {
                for (String id : mod.assessment().allIds()) {
                    providers.putIfAbsent(id, mod);
                }
            }
        }
        return providers;
    }

    /** Every ID of an installed foreign mod that does not load, to a reason naming its blocking codes. */
    private static Map<String, String> unavailable(List<ForeignMod> mods) {
        Map<String, String> unavailable = new TreeMap<>();
        for (ForeignMod mod : mods) {
            BridgeAssessment assessment = mod.assessment();
            if (assessment.status().loadable()) {
                continue;
            }
            String reason = assessment.loader() + " mod " + assessment.modId() + " " + assessment.version() + " ("
                    + mod.jar().getFileName() + ") is " + assessment.status() + ": " + assessment.blockingCodes();
            for (String id : assessment.allIds()) {
                unavailable.putIfAbsent(id, reason);
            }
        }
        return unavailable;
    }

    private static String displayName(String id) {
        return switch (id) {
            case "minecraft" -> "Minecraft";
            case "java" -> "Java";
            default -> "'" + id + "'";
        };
    }
}
