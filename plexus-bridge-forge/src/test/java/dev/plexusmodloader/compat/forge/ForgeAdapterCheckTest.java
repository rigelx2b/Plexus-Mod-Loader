package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.runtime.compat.ForgeOnNeoForgeScope;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The packed adapters of Forge's API (ADR-0051 81), and the Forge call their block break event rewrites. */
class ForgeAdapterCheckTest {

    @TempDir
    Path directory;

    private Path adapters() throws IOException {
        Path jar = directory.resolve("forge-adapters.jar");
        try (InputStream input = Files.newInputStream(Path.of(System.getProperty("plexus.forgeAdapters")))) {
            Files.copy(input, jar);
        }
        return jar;
    }

    @Test
    void theRuntimeAllowsEveryClassAnAdapterMakesWork() throws IOException {
        List<ForgeAdapterCheck.Adapter> index = ForgeAdapterCheck.index(adapters());
        assertFalse(index.isEmpty());
        for (ForgeAdapterCheck.Adapter adapter : index) {
            for (String forge : adapter.forgeClasses()) {
                assertTrue(ForgeOnNeoForgeScope.allowed(forge), adapter.name() + ": " + forge);
            }
        }
    }

    @Test
    void anAdapterWithoutItsGameAndApisIsUnfitForEachOfItsForgeClasses() throws IOException {
        Path jar = adapters();
        ForgeAdapterCheck.Result result = ForgeAdapterCheck.check(jar, List.of(), GameSide.DEDICATED_SERVER);
        assertEquals(List.of(), result.fitting());
        for (ForgeAdapterCheck.Adapter adapter : ForgeAdapterCheck.index(jar)) {
            if (adapter.runsOn(GameSide.DEDICATED_SERVER)) {
                assertTrue(result.unfit().keySet().containsAll(adapter.forgeClasses()), adapter.name());
            }
        }
    }

    /**
     * ADR-0051 160: where a Forge class has an adapter for each shape of the loaders' APIs, one and only one of them
     * finds the loaders' classes and members on each pinned release; two would pass each event on twice. The jars here
     * have no game classes, so what an adapter lacks of the game does not count.
     */
    @Test
    void oneAdapterOfEachShapeFitsEachPinnedRelease() throws IOException {
        List<Path> jars = Stream.of(System.getProperty("plexus.forgeEventJars").split(File.pathSeparator))
                .map(Path::of)
                .toList();
        Path adapters = adapters();
        for (String release : List.of("26.1", "26.1.1", "26.1.2", "26.2", "26.3")) {
            List<Path> pinned = jars.stream()
                    .filter(jar -> jar.getFileName().toString().startsWith("forge-" + release + "-")
                            || jar.getFileName()
                                    .toString()
                                    .startsWith("neoforge-"
                                            + (release.chars()
                                                                    .filter(c -> c == '.')
                                                                    .count()
                                                            == 1
                                                    ? release + ".0"
                                                    : release)
                                            + "."))
                    .toList();
            assertEquals(2, pinned.size(), release);
            ForgeAdapterCheck.Result result = ForgeAdapterCheck.check(adapters, pinned, GameSide.CLIENT);
            for (String forge : List.of(
                    "net/minecraftforge/event/level/BlockEvent$BreakEvent",
                    "net/minecraftforge/event/entity/player/PlayerInteractEvent$EntityInteractSpecific",
                    "net/minecraftforge/client/extensions/common/IClientFluidTypeExtensions",
                    "net/minecraftforge/client/event/RegisterPictureInPictureRendererEvent")) {
                List<String> fitting = Stream.of(result.unfit().get(forge).split("; "))
                        .filter(adapter -> Stream.of(adapter.substring(adapter.indexOf(" lacks ") + 7)
                                        .split(", "))
                                // Inherited from the event bus library, which is not among these jars.
                                .filter(name -> !name.endsWith(".isCanceled()Z") && !name.endsWith(".setCanceled(Z)V"))
                                .noneMatch(name -> name.startsWith("net/neoforged/neoforge/")
                                        || name.startsWith("net/minecraftforge/client/")
                                        || name.startsWith("net/minecraftforge/event/")))
                        .toList();
                assertEquals(
                        1,
                        fitting.size(),
                        release + " " + forge + ": " + result.unfit().get(forge));
            }
        }
    }

    @Test
    void everyPinnedForgeReleaseHasTheCallTheBreakEventRuleRewrites() throws IOException {
        List<Path> forge = Stream.of(System.getProperty("plexus.forgeEventJars").split(File.pathSeparator))
                .map(Path::of)
                .filter(jar -> jar.getFileName().toString().startsWith("forge-"))
                .toList();
        assertEquals(5, forge.size());
        ForgeNetworkRules.Redirect call = new ForgeNetworkRules.Redirect(
                "test", ForgeBlockBreakRule.CONSTRUCTOR, ForgeBlockBreakRule.EXPERIENCE, "experience");
        for (Path path : forge) {
            try (JarFile jar = new JarFile(path.toFile());
                    InputStream input = jar.getInputStream(
                            jar.getJarEntry(ForgeBlockBreakRule.CONSTRUCTOR.ownerInternalName() + ".class"))) {
                assertEquals(
                        1,
                        ForgeNetworkRules.calls(input.readAllBytes(), call),
                        path.getFileName().toString());
            }
        }
    }
}
