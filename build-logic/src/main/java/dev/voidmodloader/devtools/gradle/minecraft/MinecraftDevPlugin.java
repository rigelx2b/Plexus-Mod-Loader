package dev.voidmodloader.devtools.gradle.minecraft;

import java.util.List;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.VersionCatalogsExtension;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.LibraryElements;
import org.gradle.api.attributes.Usage;
import org.gradle.api.file.Directory;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaToolchainService;

/**
 * Adds Minecraft development tasks to the project that owns the VML bootstrap:
 *
 * <ul>
 *   <li>{@code prepareMinecraftClient} / {@code prepareMinecraftServer} — download and verify the
 *       game from Mojang into {@code <gradle user home>/caches/vml-minecraft}
 *   <li>{@code runClient} — start the client through VML in {@code run/client}
 *   <li>{@code runServer} — start the dedicated server through VML in {@code run/server}
 *   <li>{@code serverBootSmokeTest} — boot the server through VML up to the EULA check and verify
 *       the log
 *   <li>{@code worldCreateSaveTest} — create and save a world on the game test server
 *   <li>{@code clientWorldReloadTest} — reopen that saved world in the client
 * </ul>
 *
 * <p>Mods built in this repository are added with the {@code vmlDevMod} configuration.
 */
public final class MinecraftDevPlugin implements Plugin<Project> {

    private static final String GROUP = "vml minecraft";

    /** Level name Mojang's game test server uses inside its universe directory. */
    private static final String GAME_TEST_WORLD = "gametestworld";

    @Override
    public void apply(Project project) {
        ObjectFactory objects = project.getObjects();
        String defaultGameVersion = project.getExtensions()
                .getByType(VersionCatalogsExtension.class)
                .named("libs")
                .findVersion("minecraft")
                .orElseThrow(() -> new IllegalStateException("libs.versions.toml must define versions.minecraft"))
                .getRequiredVersion();

        Configuration devMods = project.getConfigurations().create("vmlDevMod", configuration -> {
            configuration.setTransitive(false);
            configuration.setCanBeConsumed(false);
            configuration.setCanBeResolved(true);
            configuration.attributes(attributes -> {
                attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
                attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
                attributes.attribute(
                        LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE,
                        objects.named(LibraryElements.class, LibraryElements.JAR));
            });
        });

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
                    task.getGameVersion().convention(defaultGameVersion);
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
                    task.getGameVersion().convention(defaultGameVersion);
                    task.getSide().set("server");
                    task.getCacheDirectory().set(cache);
                    task.getLaunchSpecFile()
                            .set(launchSpecs.flatMap(dir ->
                                    task.getGameVersion().map(version -> dir.file(version + "-server.json"))));
                });

        JavaToolchainService toolchains = project.getExtensions().getByType(JavaToolchainService.class);
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        SourceSet main = java.getSourceSets().getByName(SourceSet.MAIN_SOURCE_SET_NAME);
        Directory rootRun = project.getRootProject().getLayout().getProjectDirectory().dir("run");

        project.getTasks().register("runClient", RunMinecraftTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Starts the Minecraft client through VML in run/client.");
            configureRun(task, project, prepareClient, main, devMods, toolchains, java);
            task.getLaunchTarget().set("client");
            task.getRunDirectory().set(rootRun.dir("client"));
        });
        project.getTasks().register("runServer", RunMinecraftTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Starts the dedicated server through VML in run/server (requires an accepted EULA).");
            configureRun(task, project, prepareServer, main, devMods, toolchains, java);
            task.getLaunchTarget().set("dedicated_server");
            task.getRunDirectory().set(rootRun.dir("server"));
            task.getRequireAcceptedEula().set(true);
        });
        project.getTasks().register("serverBootSmokeTest", VerifiedGameRunTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Boots the dedicated server through VML up to the EULA check and verifies the log.");
            configureRun(task, project, prepareServer, main, devMods, toolchains, java);
            task.getLaunchTarget().set("dedicated_server");
            task.getRunDirectory()
                    .set(project.getLayout().getBuildDirectory().dir("vml/server-boot-smoke"));
            task.getRequireAcceptedEula().set(false);
        });
        TaskProvider<VerifiedGameRunTask> worldCreateSave = project.getTasks()
                .register("worldCreateSaveTest", VerifiedGameRunTask.class, task -> {
                    task.setGroup("verification");
                    task.setDescription("Creates a world on Mojang's game test server through VML, runs the built-in "
                            + "always_pass GameTest, and verifies the world was saved.");
                    configureRun(task, project, prepareServer, main, devMods, toolchains, java);
                    task.getLaunchTarget().set("game_test_server");
                    task.getGameArgumentOverrides()
                            .set(List.of("--universe", "universe", "--tests", "minecraft:always_pass"));
                    task.getRunDirectory()
                            .set(project.getLayout().getBuildDirectory().dir("vml/world-create-save"));
                    task.getExpectedFiles().add("universe/" + GAME_TEST_WORLD + "/level.dat");
                });
        project.getTasks().register("clientWorldReloadTest", ClientWorldReloadTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Opens the world saved by worldCreateSaveTest in the client through VML (opens a window).");
            task.dependsOn(worldCreateSave);
            task.getLaunchSpecFile().set(prepareClient.flatMap(PrepareMinecraftTask::getLaunchSpecFile));
            task.getClasspath().from(main.getRuntimeClasspath());
            task.getDevModJars().from(devMods);
            task.getLogConfigFile().set(project.getLayout().getProjectDirectory().file("src/dev/log4j2-dev.xml"));
            task.getJavaLauncher().set(toolchains.launcherFor(java.getToolchain()));
            task.getSourceWorld()
                    .set(worldCreateSave.flatMap(run ->
                            run.getRunDirectory().dir("universe/" + GAME_TEST_WORLD)));
            task.getWorldName().set("vml_roundtrip");
            task.getRunDirectory().set(project.getLayout().getBuildDirectory().dir("vml/client-world-reload"));
            task.getTimeoutSeconds().convention(180);
            task.getTransformCacheDirectory().set(project.getLayout().getBuildDirectory().dir("vml/transform-cache"));
        });
    }

    private static void configureRun(
            RunMinecraftTask task,
            Project project,
            TaskProvider<PrepareMinecraftTask> prepare,
            SourceSet main,
            Configuration devMods,
            JavaToolchainService toolchains,
            JavaPluginExtension java) {
        task.getLaunchSpecFile().set(prepare.flatMap(PrepareMinecraftTask::getLaunchSpecFile));
        task.setClasspath(main.getRuntimeClasspath());
        task.getDevModJars().from(devMods);
        task.getLogConfigFile().set(project.getLayout().getProjectDirectory().file("src/dev/log4j2-dev.xml"));
        task.getJavaLauncher().set(toolchains.launcherFor(java.getToolchain()));
        task.getTransformCacheDirectory().set(project.getLayout().getBuildDirectory().dir("vml/transform-cache"));
    }
}
