package dev.polyloader.devtools.gradle.minecraft;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.gradle.api.GradleException;

/**
 * Builds and runs the two variants every benchmark compares on Mojang's game test server: vanilla
 * (game jar on the class path, no PolyLoader) and PolyLoader with the development mods (design doc
 * §14.4). Both get the same extra JVM and program arguments.
 */
final class BenchmarkLaunch {

    private BenchmarkLaunch() {}

    /** The vanilla command: the game test server straight from the game jar. */
    static List<String> vanilla(
            String java, MinecraftLaunchSpec spec, Path directory, List<String> extraJvm, List<String> programArgs)
            throws IOException {
        List<String> command = new ArrayList<>();
        command.add(java);
        command.addAll(spec.jvmArguments());
        command.add("-Dlog4j.configurationFile="
                + GameLaunchArguments.developmentLogConfig(directory).getAbsolutePath());
        command.addAll(extraJvm);
        command.add("-cp");
        List<String> classpath = new ArrayList<>(spec.libraries());
        classpath.add(spec.gameJar());
        command.add(String.join(File.pathSeparator, classpath));
        command.add("net.minecraft.gametest.Main");
        command.addAll(programArgs);
        return command;
    }

    /** The PolyLoader command: the bootstrap with the development mods and a shared transform cache. */
    static List<String> poly(
            String java,
            MinecraftLaunchSpec spec,
            Path directory,
            Collection<File> polyRuntime,
            Collection<File> devModJars,
            File transformCache,
            List<String> extraJvm,
            List<String> programArgs)
            throws IOException {
        List<String> command = new ArrayList<>();
        command.add(java);
        command.addAll(GameLaunchArguments.jvmArguments(
                spec,
                "game_test_server",
                directory,
                devModJars,
                GameLaunchArguments.developmentLogConfig(directory),
                transformCache));
        command.addAll(extraJvm);
        command.add("-cp");
        List<String> classpath = new ArrayList<>();
        polyRuntime.forEach(file -> classpath.add(file.getAbsolutePath()));
        classpath.addAll(spec.libraries());
        command.add(String.join(File.pathSeparator, classpath));
        command.add(RunMinecraftTask.BOOTSTRAP_MAIN_CLASS);
        command.addAll(programArgs);
        return command;
    }

    /**
     * Runs {@code command} in {@code directory} and returns the wall-clock seconds.
     *
     * @throws GradleException when the run times out, exits with an error, or its output lacks {@code
     *     mustContain}
     */
    static double run(List<String> command, Path directory, String mustContain, int timeoutMinutes)
            throws IOException, InterruptedException {
        Files.createDirectories(directory.resolve("mods"));
        Path log = directory.resolve("output.log");
        long start = System.nanoTime();
        Process process = new ProcessBuilder(command)
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        if (!process.waitFor(timeoutMinutes, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new GradleException("Benchmark run timed out: " + directory);
        }
        double seconds = (System.nanoTime() - start) / 1e9;
        String output = Files.readString(log, StandardCharsets.UTF_8);
        if (process.exitValue() != 0 || !output.contains(mustContain)) {
            throw new GradleException("Benchmark run failed (exit " + process.exitValue() + ", expected '"
                    + mustContain + "' in the output): " + log);
        }
        return seconds;
    }

    static double median(List<Double> values) {
        List<Double> sorted = values.stream().sorted().toList();
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
    }

    static double stdDev(List<Double> values) {
        double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        return Math.sqrt(
                values.stream().mapToDouble(v -> (v - mean) * (v - mean)).sum() / Math.max(1, values.size() - 1));
    }
}
