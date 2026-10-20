package dev.polyloader.devtools.gradle.minecraft;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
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
import org.gradle.api.tasks.TaskAction;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.work.DisableCachingByDefault;

/**
 * Measures wall-clock time from JVM start to exit of Mojang's game test server running the built-in
 * {@code always_pass} test, for vanilla (game jar on the class path, no PolyLoader) and for PolyLoader with the
 * configured mods. Runs are interleaved (vanilla, PolyLoader, vanilla, …) after one discarded warm-up of
 * each, every run in a fresh directory, and the raw times are written next to the summary so the
 * numbers can be re-analysed (design doc §14.4).
 */
@DisableCachingByDefault(because = "Benchmarks must run every time")
public abstract class StartupBenchmarkTask extends DefaultTask {

    @InputFile
    public abstract RegularFileProperty getLaunchSpecFile();

    @Classpath
    public abstract ConfigurableFileCollection getPolyRuntime();

    @InputFiles
    public abstract ConfigurableFileCollection getDevModJars();

    @Nested
    public abstract Property<JavaLauncher> getJavaLauncher();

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

    private List<String> vanillaCommand(MinecraftLaunchSpec spec, Path directory) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(java());
        command.addAll(spec.jvmArguments());
        command.add("-Dlog4j.configurationFile="
                + GameLaunchArguments.developmentLogConfig(directory).getAbsolutePath());
        command.add("-cp");
        List<String> classpath = new ArrayList<>(spec.libraries());
        classpath.add(spec.gameJar());
        command.add(String.join(File.pathSeparator, classpath));
        command.add("net.minecraft.gametest.Main");
        command.addAll(List.of("--universe", "universe", "--tests", "minecraft:always_pass"));
        return command;
    }

    private List<String> polyCommand(MinecraftLaunchSpec spec, Path directory) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(java());
        command.addAll(GameLaunchArguments.jvmArguments(
                spec,
                "game_test_server",
                directory,
                getDevModJars().getFiles(),
                GameLaunchArguments.developmentLogConfig(directory),
                getTransformCacheDirectory().get().getAsFile()));
        command.add("-cp");
        List<String> classpath = new ArrayList<>();
        getPolyRuntime().getFiles().forEach(file -> classpath.add(file.getAbsolutePath()));
        classpath.addAll(spec.libraries());
        command.add(String.join(File.pathSeparator, classpath));
        command.add(RunMinecraftTask.BOOTSTRAP_MAIN_CLASS);
        command.addAll(List.of("--universe", "universe", "--tests", "minecraft:always_pass"));
        return command;
    }

    private static double measure(List<String> command, Path directory) throws IOException, InterruptedException {
        Files.createDirectories(directory.resolve("mods"));
        Path log = directory.resolve("output.log");
        long start = System.nanoTime();
        Process process = new ProcessBuilder(command)
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        if (!process.waitFor(10, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new GradleException("Benchmark run timed out: " + directory);
        }
        double seconds = (System.nanoTime() - start) / 1e9;
        String output = Files.readString(log, StandardCharsets.UTF_8);
        if (process.exitValue() != 0 || !output.contains("All 1 required tests passed")) {
            throw new GradleException("Benchmark run failed (exit " + process.exitValue() + "): " + log);
        }
        return seconds;
    }

    private String java() {
        return getJavaLauncher().get().getExecutablePath().getAsFile().getAbsolutePath();
    }

    private static double median(List<Double> values) {
        List<Double> sorted = values.stream().sorted().toList();
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
    }

    private static double stdDev(List<Double> values) {
        double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        return Math.sqrt(values.stream().mapToDouble(v -> (v - mean) * (v - mean)).sum() / Math.max(1, values.size() - 1));
    }
}
