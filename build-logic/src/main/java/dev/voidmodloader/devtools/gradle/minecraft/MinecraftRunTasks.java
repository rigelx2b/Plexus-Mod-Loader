package dev.voidmodloader.devtools.gradle.minecraft;

import java.util.ArrayList;
import java.util.List;
import org.gradle.api.Project;
import org.gradle.api.artifacts.VersionCatalogsExtension;
import org.gradle.api.file.Directory;
import org.gradle.api.file.FileCollection;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaToolchainService;

/**
 * Registers the Minecraft download, run, and verification tasks. Shared by the in-repository
 * {@code vml.minecraft-dev} plugin and the published {@code dev.voidmodloader.mod} plugin; they
 * differ only in where the VML runtime class path and the mods come from.
 */
final class MinecraftRunTasks {

    private static final String GROUP = "vml minecraft";

    /** Level name Mojang's game test server uses inside its universe directory. */
    static final String GAME_TEST_WORLD = "gametestworld";

    private MinecraftRunTasks() {}

    /**
     * @param vmlRuntime VML bootstrap, runtime, and version adapter jars (the JVM class path)
     * @param devMods mod jars to load in development runs
     * @param gameVersion Minecraft version to download and run
     * @param runRoot directory holding {@code client/} and {@code server/} game directories
     */
    static void register(
            Project project, FileCollection vmlRuntime, FileCollection devMods, String gameVersion, Directory runRoot) {
        Provider<Directory> cache = project.getLayout()
                .dir(project.provider(() -> project.getGradle()
                        .getGradleUserHomeDir()
                        .toPath()
                        .resolve("caches")
                        .resolve("vml-minecraft")
                        .toFile()));
        Provider<Directory> launchSpecs = project.getLayout().getBuildDirectory().dir("vml/minecraft");

        TaskProvider<PrepareMinecraftTask> prepareClient = project.getTasks()
                .register("prepareMinecraftClient", PrepareMinecraftTask.class, task -> {
                    task.setGroup(GROUP);
                    task.setDescription("Downloads and verifies the Minecraft client, libraries, and assets.");
                    task.getGameVersion().convention(gameVersion);
                    task.getSide().set("client");
                    task.getCacheDirectory().set(cache);
                    task.getLaunchSpecFile()
                            .set(launchSpecs.flatMap(dir ->
                                    task.getGameVersion().map(version -> dir.file(version + "-client.json"))));
                });
        TaskProvider<PrepareMinecraftTask> prepareServer = project.getTasks()
                .register("prepareMinecraftServer", PrepareMinecraftTask.class, task -> {
                    task.setGroup(GROUP);
                    task.setDescription("Downloads, verifies, and unbundles the Minecraft dedicated server.");
                    task.getGameVersion().convention(gameVersion);
                    task.getSide().set("server");
                    task.getCacheDirectory().set(cache);
                    task.getLaunchSpecFile()
                            .set(launchSpecs.flatMap(dir ->
                                    task.getGameVersion().map(version -> dir.file(version + "-server.json"))));
                });

        JavaToolchainService toolchains = project.getExtensions().getByType(JavaToolchainService.class);
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        Provider<Directory> transformCache = project.getLayout().getBuildDirectory().dir("vml/transform-cache");

        project.getTasks().register("runClient", RunMinecraftTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Starts the Minecraft client through VML.");
            configure(task, prepareClient, vmlRuntime, devMods, toolchains, java, transformCache);
            task.getLaunchTarget().set("client");
            task.getRunDirectory().set(runRoot.dir("client"));
        });
        project.getTasks().register("runServer", RunMinecraftTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Starts the dedicated server through VML (requires an accepted EULA).");
            configure(task, prepareServer, vmlRuntime, devMods, toolchains, java, transformCache);
            task.getLaunchTarget().set("dedicated_server");
            task.getRunDirectory().set(runRoot.dir("server"));
            task.getRequireAcceptedEula().set(true);
        });
        project.getTasks().register("serverBootSmokeTest", VerifiedGameRunTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Boots the dedicated server through VML up to the EULA check and verifies the log.");
            configure(task, prepareServer, vmlRuntime, devMods, toolchains, java, transformCache);
            task.getLaunchTarget().set("dedicated_server");
            task.getRunDirectory().set(project.getLayout().getBuildDirectory().dir("vml/server-boot-smoke"));
            task.getRequireAcceptedEula().set(false);
        });
        TaskProvider<VerifiedGameRunTask> worldCreateSave = project.getTasks()
                .register("worldCreateSaveTest", VerifiedGameRunTask.class, task -> {
                    task.setGroup("verification");
                    task.setDescription("Creates a world on Mojang's game test server through VML, runs the built-in "
                            + "always_pass GameTest, and verifies the world was saved.");
                    configure(task, prepareServer, vmlRuntime, devMods, toolchains, java, transformCache);
                    task.getLaunchTarget().set("game_test_server");
                    task.getGameArgumentOverrides()
                            .set(List.of("--universe", "universe", "--tests", "minecraft:always_pass"));
                    task.getRunDirectory().set(project.getLayout().getBuildDirectory().dir("vml/world-create-save"));
                    task.getExpectedOutput().add("All 1 required tests passed");
                    task.getExpectedFiles().add("universe/" + GAME_TEST_WORLD + "/level.dat");
                });
        project.getTasks().register("gameTests", VerifiedGameRunTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Runs the mods' in-game tests (GameTestRegistrar) on Mojang's game test server through "
                    + "VML; -PvmlTests=<selector> picks tests, for example my_mod:*.");
            configure(task, prepareServer, vmlRuntime, devMods, toolchains, java, transformCache);
            task.getLaunchTarget().set("game_test_server");
            List<String> arguments = new ArrayList<>(List.of("--universe", "universe"));
            Object selector = project.findProperty("vmlTests");
            if (selector != null) {
                arguments.addAll(List.of("--tests", selector.toString()));
            }
            task.getGameArgumentOverrides().set(arguments);
            task.getRunDirectory().set(project.getLayout().getBuildDirectory().dir("vml/game-tests"));
            task.getExpectedOutput().add("required tests passed");
        });
        project.getTasks().register("startupBenchmark", StartupBenchmarkTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Measures game test server startup-to-exit time, vanilla versus VML (design doc §14.4).");
            task.getLaunchSpecFile().set(prepareServer.flatMap(PrepareMinecraftTask::getLaunchSpecFile));
            task.getVmlRuntime().from(vmlRuntime);
            task.getDevModJars().from(devMods);
            task.getJavaLauncher().set(toolchains.launcherFor(java.getToolchain()));
            task.getRuns().convention(5);
            task.getWorkDirectory().set(project.getLayout().getBuildDirectory().dir("vml/startup-benchmark"));
            task.getTransformCacheDirectory().set(transformCache);
        });
        project.getTasks().register("clientWorldReloadTest", ClientWorldReloadTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Opens the world saved by worldCreateSaveTest in the client through VML (opens a window).");
            task.dependsOn(worldCreateSave);
            task.getLaunchSpecFile().set(prepareClient.flatMap(PrepareMinecraftTask::getLaunchSpecFile));
            task.getClasspath().from(vmlRuntime);
            task.getDevModJars().from(devMods);
            task.getJavaLauncher().set(toolchains.launcherFor(java.getToolchain()));
            task.getSourceWorld()
                    .set(worldCreateSave.flatMap(run -> run.getRunDirectory().dir("universe/" + GAME_TEST_WORLD)));
            task.getWorldName().set("vml_roundtrip");
            task.getRunDirectory().set(project.getLayout().getBuildDirectory().dir("vml/client-world-reload"));
            task.getTimeoutSeconds().convention(180);
            task.getTransformCacheDirectory().set(transformCache);
            task.getExpectedOutput().add("joined the game");
        });
    }

    /**
     * Registers a headless scenario on Mojang's game test server with its own mod set. Used for the
     * mixed-loader matrix (design doc §15.4): every scenario gets a fresh directory and verifies its
     * own expected log lines.
     */
    static org.gradle.api.tasks.TaskProvider<VerifiedGameRunTask> registerGameTestScenario(
            Project project, String name, FileCollection vmlRuntime, FileCollection mods) {
        JavaToolchainService toolchains = project.getExtensions().getByType(JavaToolchainService.class);
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        TaskProvider<PrepareMinecraftTask> prepareServer =
                project.getTasks().named("prepareMinecraftServer", PrepareMinecraftTask.class);
        return project.getTasks().register(name, VerifiedGameRunTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Game test server scenario " + name + " through VML.");
            configure(
                    task,
                    prepareServer,
                    vmlRuntime,
                    mods,
                    toolchains,
                    java,
                    project.getLayout().getBuildDirectory().dir("vml/transform-cache"));
            task.getLaunchTarget().set("game_test_server");
            task.getGameArgumentOverrides().set(List.of("--universe", "universe", "--tests", "minecraft:always_pass"));
            task.getRunDirectory().set(project.getLayout().getBuildDirectory().dir("vml/scenarios/" + name));
            task.getExpectedOutput().add("All 1 required tests passed");
        });
    }

    /** The Minecraft version from the in-repository version catalog. */
    static String catalogGameVersion(Project project) {
        return project.getExtensions()
                .getByType(VersionCatalogsExtension.class)
                .named("libs")
                .findVersion("minecraft")
                .orElseThrow(() -> new IllegalStateException("libs.versions.toml must define versions.minecraft"))
                .getRequiredVersion();
    }

    private static void configure(
            RunMinecraftTask task,
            TaskProvider<PrepareMinecraftTask> prepare,
            FileCollection vmlRuntime,
            FileCollection devMods,
            JavaToolchainService toolchains,
            JavaPluginExtension java,
            Provider<Directory> transformCache) {
        task.getLaunchSpecFile().set(prepare.flatMap(PrepareMinecraftTask::getLaunchSpecFile));
        task.setClasspath(vmlRuntime);
        task.getDevModJars().from(devMods);
        task.getJavaLauncher().set(toolchains.launcherFor(java.getToolchain()));
        task.getTransformCacheDirectory().set(transformCache);
    }
}
