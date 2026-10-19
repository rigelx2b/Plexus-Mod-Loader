package dev.voidmodloader.devtools.gradle.minecraft;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** Builds the JVM and program arguments every VML game launch uses, so all run tasks agree. */
final class GameLaunchArguments {

    private GameLaunchArguments() {}

    /** Manifest JVM arguments plus the system properties {@code VmlLauncherMain} reads. */
    static List<String> jvmArguments(
            MinecraftLaunchSpec spec,
            String launchTarget,
            Path runDirectory,
            Collection<File> devModJars,
            File logConfig,
            File transformCacheDirectory) {
        List<String> arguments = new ArrayList<>(spec.jvmArguments());
        arguments.add("-Dvml.launchTarget=" + launchTarget);
        arguments.add("-Dvml.gameJar=" + spec.gameJar());
        arguments.add("-Dvml.modsDir=" + runDirectory.resolve("mods"));
        arguments.add("-Dvml.devModJars="
                + devModJars.stream().map(File::getAbsolutePath).collect(Collectors.joining(File.pathSeparator)));
        arguments.add("-Dlog4j.configurationFile=" + logConfig.getAbsolutePath());
        arguments.add("-Dvml.transformCacheDir=" + transformCacheDirectory.getAbsolutePath());
        return arguments;
    }

    /**
     * Program arguments: the manifest's arguments unless {@code overrides} is non-empty, then
     * {@code extra}. {@code ${game_directory}} is replaced with {@code runDirectory}.
     */
    static List<String> gameArguments(
            MinecraftLaunchSpec spec, List<String> overrides, List<String> extra, Path runDirectory) {
        List<String> source = new ArrayList<>(overrides.isEmpty() ? spec.gameArguments() : overrides);
        source.addAll(extra);
        List<String> resolved = new ArrayList<>();
        for (String argument : source) {
            resolved.add(argument.replace(MinecraftLaunchSpec.GAME_DIRECTORY_PLACEHOLDER, runDirectory.toString()));
        }
        return resolved;
    }
}
