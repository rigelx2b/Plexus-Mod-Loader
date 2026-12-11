package dev.plexusmodloader.runtime.compat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Forge on NeoForge diagnosis (ADR-0051 27): every check run on every Forge mod of the launch, so that each mod is named
 * with all its reasons and not only those of the first check it fails. Without it, a mod the Forge API scope check leaves
 * out ({@link ForgeOnNeoForgeScope}) never reaches the host's {@code mods.toml} check or the link and Mixin checks
 * ({@link ForgeOnNeoForgeLinks}), and what else keeps it from running stays unknown.
 *
 * <p>Opt-in with {@code -Dplexus.forgeOnNeoForge.diagnose=all}, for measuring the corpus. It changes nothing that runs:
 * the runtime makes the same choices with or without it, and only logs one more line per Forge mod. The checks are run
 * with every Forge mod present, so a mod that requires another Forge mod of the launch is checked as if that one ran.
 *
 * <p>Thread: the launch thread, once, after the Forge mods to run are chosen.
 */
public final class ForgeOnNeoForgeDiagnosis {

    /** The system property that turns the diagnosis on, with the value {@code all}. */
    public static final String PROPERTY = "plexus.forgeOnNeoForge.diagnose";

    private ForgeOnNeoForgeDiagnosis() {}

    /** Whether the diagnosis was asked for ({@link #PROPERTY}). */
    public static boolean enabled() {
        return "all".equals(System.getProperty(PROPERTY, "off"));
    }

    /**
     * One Forge mod's reasons by check.
     *
     * @param runs whether the launch runs it
     * @param scope what it uses beyond the Forge API the host runs ({@link ForgeOnNeoForgeScope#unsupported})
     * @param metadata what the host's checks of its {@code mods.toml} and files find
     * @param link what the link, Mixin, access transformer and extension checks find
     */
    public record Finding(Path jar, boolean runs, List<String> scope, List<String> metadata, List<String> link) {
        public Finding {
            scope = List.copyOf(scope);
            metadata = List.copyOf(metadata);
            link = List.copyOf(link);
        }

        /**
         * Whether no check found a reason in this mod itself. A mod that requires another Forge mod left out still does
         * not run: the checks ran with every Forge mod present.
         */
        public boolean fits() {
            return scope.isEmpty() && metadata.isEmpty() && link.isEmpty();
        }

        /**
         * The log line: the jar, whether it runs, and each check with its reasons, separated by {@code " | "} and the
         * reasons of one check by {@code " ;; "}, so that a script can split them.
         */
        public String line() {
            return "Forge on NeoForge diagnosis: " + jar.getFileName() + " " + (runs ? "runs" : "is left out")
                    + " | scope: " + joined(scope) + " | metadata: " + joined(metadata) + " | link: " + joined(link);
        }

        private static String joined(List<String> reasons) {
            return reasons.isEmpty() ? "-" : String.join(" ;; ", reasons);
        }
    }

    /**
     * The findings for {@code jars}, in their order.
     *
     * @param runs the jars the launch runs
     * @param scope by jar, what {@link ForgeOnNeoForgeScope#split} left it out with; absent when it was in scope
     * @param metadata by jar, the host's findings ({@code GameHost.diagnoseForgeMods})
     * @param link by jar, the findings of {@link ForgeOnNeoForgeLinks#check} run on all of {@code jars}
     */
    public static List<Finding> findings(
            List<Path> jars,
            List<Path> runs,
            Map<Path, List<String>> scope,
            Map<Path, List<String>> metadata,
            Map<Path, List<String>> link) {
        List<Finding> findings = new ArrayList<>();
        for (Path jar : jars) {
            findings.add(new Finding(
                    jar,
                    runs.contains(jar),
                    scope.getOrDefault(jar, List.of()),
                    metadata.getOrDefault(jar, List.of()),
                    link.getOrDefault(jar, List.of())));
        }
        return List.copyOf(findings);
    }
}
