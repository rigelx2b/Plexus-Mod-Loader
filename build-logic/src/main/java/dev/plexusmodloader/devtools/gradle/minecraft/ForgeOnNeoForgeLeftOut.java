package dev.plexusmodloader.devtools.gradle.minecraft;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Reads which Forge mods a run with {@code -Dplexus.forgeOnNeoForge.diagnose=all} left out (ADR-0051 27) and compares them
 * with the ones a scenario allows, each with its reason ({@link VerifiedGameRunTask#getForgeModsLeftOut()}). Without it a
 * corpus mod that stops fitting NeoForge's game is one more line in a run that passes.
 */
final class ForgeOnNeoForgeLeftOut {

    /** One mod's line, as the runtime's {@code ForgeOnNeoForgeDiagnosis.Finding.line()} writes it. */
    private static final Pattern FINDING =
            Pattern.compile("Forge on NeoForge diagnosis: (.+?\\.jar) (runs|is left out) \\| (.*)");
    /** FML's line for each mod file it takes, which a jar with a NeoForge entry of its own gets instead. */
    private static final Pattern FOUND = Pattern.compile("Found mod file \"([^\"]+)\"");

    private ForgeOnNeoForgeLeftOut() {}

    /**
     * What differs from the expectation that every Forge mod runs but those in {@code allowed}.
     *
     * @param output the game's output, with the diagnosis on
     * @param given the file names of the Forge jars the launch got; the output may name more, nested in them
     * @param allowed a glob of the file name of a mod that may be left out, and why
     */
    static List<String> problems(String output, Collection<String> given, Map<String, String> allowed) {
        Map<String, String> reasons = new TreeMap<>(allowed);
        List<String> problems = new ArrayList<>();
        reasons.forEach((glob, reason) -> {
            if (reason.isBlank()) {
                problems.add("no reason given for " + glob);
            }
        });
        List<String> named = new ArrayList<>();
        for (MatchResult finding : FINDING.matcher(output).results().toList()) {
            String jar = finding.group(1);
            named.add(jar);
            List<String> entries = reasons.keySet().stream()
                    .filter(glob -> FileSystems.getDefault()
                            .getPathMatcher("glob:" + glob)
                            .matches(Path.of(jar)))
                    .toList();
            boolean runs = finding.group(2).equals("runs");
            if (!runs && entries.isEmpty()) {
                problems.add("Forge mod left out without a listed reason: " + jar + " ("
                        + finding.group(3).strip() + ")");
            } else if (runs) {
                entries.forEach(glob -> problems.add(
                        "listed as left out, but runs: " + jar + " (" + glob + ": " + reasons.get(glob) + ")"));
            }
        }
        FOUND.matcher(output).results().map(found -> found.group(1)).forEach(named::add);
        given.stream()
                .filter(jar -> !named.contains(jar))
                .sorted()
                .forEach(jar -> problems.add("Forge mod neither run nor left out: " + jar));
        return problems;
    }
}
