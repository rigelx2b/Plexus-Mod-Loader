package dev.plexusmodloader.devtools.gradle.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ForgeOnNeoForgeLeftOutTest {

    private static final String OUTPUT = """
            [10:00:00] [main/INFO] (Plexus Mod Loader) [Plexus Mod Loader] Forge on NeoForge diagnosis: runs-1.0+26.3.jar runs | scope: - | metadata: - | link: -
            [10:00:00] [main/INFO] (Plexus Mod Loader) [Plexus Mod Loader] Forge on NeoForge diagnosis: launcher-1.0.jar is left out | scope: a/Launcher ;; b/Other | metadata: - | link: -
            [10:00:00] [main/INFO] (Plexus Mod Loader) [Plexus Mod Loader] Forge on NeoForge diagnosis: 2 Forge mod file(s), 1 run, 1 pass every check themselves (ADR-0051 27)
            [10:00:01] [main/INFO] (ModDiscoverer) Found mod file "both-1.0.jar" [locator: {Plexus}, reader: mod manifest]
            """;
    private static final Map<String, String> LAUNCHER = Map.of("launcher-*.jar", "hooks into Forge's launcher");

    @Test
    void aListedModLeftOutAndTheRestRunningHasNoProblems() {
        assertEquals(
                List.of(),
                ForgeOnNeoForgeLeftOut.problems(
                        OUTPUT, List.of("runs-1.0+26.3.jar", "launcher-1.0.jar"), LAUNCHER));
    }

    /** The mod is named with the check's reasons, as in the log. */
    @Test
    void aModLeftOutThatIsNotListedIsAProblem() {
        assertEquals(
                List.of("Forge mod left out without a listed reason: launcher-1.0.jar"
                        + " (scope: a/Launcher ;; b/Other | metadata: - | link: -)"),
                ForgeOnNeoForgeLeftOut.problems(OUTPUT, List.of("runs-1.0+26.3.jar", "launcher-1.0.jar"), Map.of()));
    }

    /** A mod nested in a corpus jar has a line of its own and is not among the given jars. */
    @Test
    void aNestedModLeftOutIsAProblemToo() {
        assertEquals(
                1,
                ForgeOnNeoForgeLeftOut.problems(OUTPUT, List.of("runs-1.0+26.3.jar"), Map.of())
                        .size());
    }

    @Test
    void aListedModThatRunsIsAProblem() {
        assertEquals(
                List.of("listed as left out, but runs: runs-1.0+26.3.jar (runs-*.jar: too old)"),
                ForgeOnNeoForgeLeftOut.problems(
                        OUTPUT,
                        List.of("runs-1.0+26.3.jar", "launcher-1.0.jar"),
                        Map.of("runs-*.jar", "too old", "launcher-*.jar", "hooks into Forge's launcher")));
    }

    /** A jar that also has a NeoForge entry runs as a NeoForge mod and gets no diagnosis line. */
    @Test
    void aJarNeoForgeLoadsItselfIsNotMissing() {
        assertEquals(List.of(), ForgeOnNeoForgeLeftOut.problems(OUTPUT, List.of("both-1.0.jar"), LAUNCHER));
    }

    @Test
    void aGivenJarTheLogDoesNotNameIsAProblem() {
        assertEquals(
                List.of("Forge mod neither run nor left out: lost-1.0.jar"),
                ForgeOnNeoForgeLeftOut.problems(OUTPUT, List.of("lost-1.0.jar"), LAUNCHER));
    }

    /** An entry for a jar this launch does not have is no problem: the list names mods of other corpus selections. */
    @Test
    void anEntryWithoutAJarIsNoProblemButOneWithoutAReasonIs() {
        assertEquals(
                List.of("no reason given for absent-*.jar"),
                ForgeOnNeoForgeLeftOut.problems(
                        OUTPUT,
                        List.of(),
                        Map.of(
                                "absent-*.jar",
                                " ",
                                "gone-*.jar",
                                "needs a newer Forge",
                                "launcher-*.jar",
                                "hooks into Forge's launcher")));
    }
}
