package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** ADR-0051 54: a Forge mod that requires a mod constructed late is constructed late too. */
class NeoForgeLateDependentsTest {

    private static final Path LATE = Path.of("late.jar");
    private static final Path DIRECT = Path.of("direct.jar");
    private static final Path TRANSITIVE = Path.of("transitive.jar");
    private static final Path UNRELATED = Path.of("unrelated.jar");

    /** {@code requires}: each mod's required mods; a mod is declined when one it requires is not among the given. */
    private static Map<Path, List<String>> declined(List<Path> given, Map<Path, Set<Path>> requires) {
        Map<Path, List<String>> out = new LinkedHashMap<>();
        for (Path jar : given) {
            for (Path required : requires.getOrDefault(jar, Set.of())) {
                if (!given.contains(required)) {
                    out.put(jar, List.of("requires " + required));
                }
            }
        }
        return out;
    }

    @Test
    void directAndTransitiveDependentsJoinTheLateModAndOthersStayEarly() {
        Map<Path, Set<Path>> requires = Map.of(DIRECT, Set.of(LATE), TRANSITIVE, Set.of(DIRECT), UNRELATED, Set.of());
        List<Path> all = List.of(LATE, DIRECT, TRANSITIVE, UNRELATED);

        Map<Path, String> late =
                NeoForgeGameHost.withDependents(all, List.of(LATE), early -> declined(early, requires));

        assertEquals(List.of(LATE, DIRECT, TRANSITIVE), List.copyOf(late.keySet()));
        assertEquals("its construction reads the client's Minecraft", late.get(LATE));
        assertEquals("it requires a Forge mod constructed late (requires late.jar)", late.get(DIRECT));
        assertEquals("it requires a Forge mod constructed late (requires direct.jar)", late.get(TRANSITIVE));
    }

    @Test
    void withoutDependentsOnlyTheLateModsAreLate() {
        Map<Path, String> late = NeoForgeGameHost.withDependents(
                List.of(LATE, UNRELATED), List.of(LATE), early -> declined(early, Map.of()));

        assertEquals(List.of(LATE), List.copyOf(late.keySet()));
    }

    @Test
    void aDeclinedJarThatIsNotAmongTheEarlyModsIsIgnored() {
        Map<Path, String> late = NeoForgeGameHost.withDependents(
                List.of(LATE, UNRELATED), List.of(LATE), early -> Map.of(Path.of("elsewhere.jar"), List.of("x")));

        assertEquals(List.of(LATE), List.copyOf(late.keySet()));
    }
}
