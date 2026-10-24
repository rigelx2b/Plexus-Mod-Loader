package dev.polymodloader.devtools.gradle.minecraft;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Nested;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.work.DisableCachingByDefault;

/**
 * Measures wall-clock time from JVM start to exit of Mojang's game test server running the built-in
 * {@code always_pass} test, for vanilla (game jar on the class path, no Poly Mod Loader) and for Poly Mod Loader with the
 * configured mods. Runs are interleaved (vanilla, Poly Mod Loader, vanilla, …) after one discarded warm-up of
 * each, every run in a fresh directory, and the raw times are written next to the summary so the
 * numbers can be re-analysed (design doc §14.4).
 */
@DisableCachingByDefault(because = "Benchmarks must run every time")
public abstract class StartupBenchmarkTask extends DefaultTask {

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getLaunchSpecFile();

    @Classpath
    public abstract ConfigurableFileCollection getPolyRuntime();

    @InputFiles
    @PathSensitive(PathSensitivity.NONE)
    public abstract ConfigurableFileCollection getDevModJars();

    @Nested
    public abstract Property<JavaLauncher> getJavaLauncher();

    /**
     * Java agents for the Poly Mod Loader variant only ({@code -javaagent:<jar>}), such as Poly Mod Loader's own agent,
     * which NeoForge needs (ADR-0026) and the launcher profile starts.
     */
    @InputFiles
    @PathSensitive(PathSensitivity.NONE)
    public abstract ConfigurableFileCollection getPolyJavaAgents();

    @Input
    public abstract Property<Integer> getRuns();

    @Internal
    public abstract DirectoryProperty getWorkDirectory();

    @Internal
    public abstract DirectoryProperty getTransformCacheDirectory();

    @TaskAction
    public void run() throws IOException, InterruptedException {
        MinecraftLaunchSpec spec = MinecraftLaunchSpec.read(getLaunchSpecFile().get().getAsFile().toPath());
        Path work = getWorkDirectory().get().getAsFile().toPath();
        VerifiedGameRunTask.deleteRecursively(work);
        List<Double> vanilla = new ArrayList<>();
        List<Double> poly = new ArrayList<>();
        int runs = getRuns().get();
        for (int i = -1; i < runs; i++) {
            double vanillaSeconds = measure(vanillaCommand(spec, work.resolve("vanilla-" + i)), work.resolve("vanilla-" + i));
            double polySeconds = measure(polyCommand(spec, work.resolve("poly-" + i)), work.resolve("poly-" + i));
            if (i >= 0) {
                vanilla.add(vanillaSeconds);
                poly.add(polySeconds);
            }
        }
        String report = String.format(
                Locale.ROOT,
                "{\n  \"scenario\": \"game test server, minecraft:always_pass, fresh world\",\n"
                        + "  \"runsPerVariant\": %d,\n  \"warmupRunsDiscarded\": 1,\n"
                        + "  \"vanillaSeconds\": %s,\n  \"polySeconds\": %s,\n"
                        + "  \"vanillaMedian\": %.3f,\n  \"polyMedian\": %.3f,\n"
                        + "  \"vanillaStdDev\": %.3f,\n  \"polyStdDev\": %.3f,\n  \"java\": \"%s\"\n}\n",
                runs,
                vanilla,
                poly,
                median(vanilla),
                median(poly),
                stdDev(vanilla),
                stdDev(poly),
                getJavaLauncher().get().getMetadata().getJavaRuntimeVersion());
        Files.writeString(work.resolve("startup-benchmark.json"), report, StandardCharsets.UTF_8);
        getLogger().lifecycle(report);
    }

    private static final List<String> PROGRAM_ARGUMENTS =
            List.of("--universe", "universe", "--tests", "minecraft:always_pass");

    private List<String> vanillaCommand(MinecraftLaunchSpec spec, Path directory) throws IOException {
        return BenchmarkLaunch.vanilla(
                java(), BenchmarkLaunch.Target.GAME_TEST_SERVER, spec, directory, List.of(), PROGRAM_ARGUMENTS);
    }

    private List<String> polyCommand(MinecraftLaunchSpec spec, Path directory) throws IOException {
        return BenchmarkLaunch.poly(
                java(),
                BenchmarkLaunch.Target.GAME_TEST_SERVER,
                spec,
                directory,
                getPolyRuntime().getFiles(),
                getDevModJars().getFiles(),
                getTransformCacheDirectory().get().getAsFile(),
                BenchmarkLaunch.javaAgents(getPolyJavaAgents().getFiles()),
                PROGRAM_ARGUMENTS);
    }

    private static double measure(List<String> command, Path directory) throws IOException, InterruptedException {
        return BenchmarkLaunch.run(command, directory, "All 1 required tests passed", 10);
    }

    private String java() {
        return getJavaLauncher().get().getExecutablePath().getAsFile().getAbsolutePath();
    }

    private static double median(List<Double> values) {
        return BenchmarkLaunch.median(values);
    }

    private static double stdDev(List<Double> values) {
        return BenchmarkLaunch.stdDev(values);
    }
}
