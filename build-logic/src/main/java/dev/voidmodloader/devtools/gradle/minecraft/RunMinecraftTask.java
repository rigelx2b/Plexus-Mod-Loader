package dev.voidmodloader.devtools.gradle.minecraft;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import javax.inject.Inject;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.JavaExec;
import org.gradle.work.DisableCachingByDefault;

/**
 * Starts Minecraft through the VML bootstrap. The JVM class path holds VML plus Minecraft's
 * libraries; the game jar and mod jars are handed to VML, which loads them through its
 * transforming game class loader (ADR-0003).
 */
@DisableCachingByDefault(because = "Runs the game")
public abstract class RunMinecraftTask extends JavaExec {

    static final String BOOTSTRAP_MAIN_CLASS = "dev.voidmodloader.bootstrap.VmlLauncherMain";

    @InputFile
    public abstract RegularFileProperty getLaunchSpecFile();

    /** Game directory (worlds, options, logs). The user-managed {@code mods/} folder lives here. */
    @Internal
    public abstract DirectoryProperty getRunDirectory();

    /** Mod jars built in this repository, passed to VML directly instead of being copied. */
    @InputFiles
    public abstract ConfigurableFileCollection getDevModJars();

    /** Log4j configuration used for development runs. */
    @InputFile
    public abstract RegularFileProperty getLogConfigFile();

    /**
     * Dedicated servers refuse to start until the Minecraft EULA is accepted. VML never accepts
     * it on the user's behalf; when true this task fails early with instructions instead.
     */
    @Input
    public abstract Property<Boolean> getRequireAcceptedEula();

    @Inject
    protected abstract ObjectFactory getObjects();

    public RunMinecraftTask() {
        getMainClass().set(BOOTSTRAP_MAIN_CLASS);
        getRequireAcceptedEula().convention(false);
    }

    @Override
    public void exec() {
        MinecraftLaunchSpec spec = MinecraftLaunchSpec.read(getLaunchSpecFile().get().getAsFile().toPath());
        Path runDirectory = getRunDirectory().get().getAsFile().toPath();
        try {
            Files.createDirectories(runDirectory.resolve("mods"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (getRequireAcceptedEula().get() && !eulaAccepted(runDirectory)) {
            throw new GradleException("The Minecraft dedicated server requires accepting the Minecraft EULA "
                    + "(https://aka.ms/MinecraftEULA). Read it, then create " + runDirectory.resolve("eula.txt")
                    + " containing 'eula=true'. VML does not accept it for you.");
        }

        setClasspath(getClasspath().plus(getObjects().fileCollection().from(spec.libraries())));
        setWorkingDir(runDirectory.toFile());

        List<String> jvmArguments = new ArrayList<>(spec.jvmArguments());
        jvmArguments.add("-Dvml.side=" + spec.side());
        jvmArguments.add("-Dvml.gameJar=" + spec.gameJar());
        jvmArguments.add("-Dvml.modsDir=" + runDirectory.resolve("mods"));
        jvmArguments.add("-Dvml.devModJars="
                + getDevModJars().getFiles().stream()
                        .map(File::getAbsolutePath)
                        .collect(Collectors.joining(File.pathSeparator)));
        jvmArguments.add("-Dlog4j.configurationFile="
                + getLogConfigFile().get().getAsFile().getAbsolutePath());
        jvmArgs(jvmArguments);

        List<String> gameArguments = new ArrayList<>();
        for (String argument : spec.gameArguments()) {
            gameArguments.add(
                    argument.replace(MinecraftLaunchSpec.GAME_DIRECTORY_PLACEHOLDER, runDirectory.toString()));
        }
        args(gameArguments);
        super.exec();
    }

    private static boolean eulaAccepted(Path runDirectory) {
        Path eula = runDirectory.resolve("eula.txt");
        try {
            return Files.isRegularFile(eula)
                    && Files.readAllLines(eula, StandardCharsets.UTF_8).stream()
                            .map(String::strip)
                            .anyMatch("eula=true"::equalsIgnoreCase);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
