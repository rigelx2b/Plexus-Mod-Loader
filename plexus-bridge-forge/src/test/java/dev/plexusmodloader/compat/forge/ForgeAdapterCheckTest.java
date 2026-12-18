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
