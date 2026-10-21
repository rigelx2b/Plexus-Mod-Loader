package dev.polyloader.devtools.gradle.minecraft;

import dev.polyloader.devtools.gradle.mod.ModResourceTasks;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.plugins.JavaLibraryPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaToolchainService;

/**
 * Plugin for Poly Mod projects (mods built on PolyLoader's Native API) ({@code plugins { id("dev.polyloader.mod") }}).
 *
 * <ul>
 *   <li>Java toolchain matching the Minecraft version the mod runs on: PolyLoader's default, or the one set
 *       with {@code polyMinecraft=<version>} in {@code gradle.properties}
 *   <li>{@code compileOnly} dependencies on the public PolyLoader API and SLF4J (both provided at run time)
 *   <li>{@code validatePolyModJson} — runs PolyLoader's own metadata validator; part of {@code check}
 *   <li>{@code polyResources { item(..); block(..) }} and {@code generatePolyResources} — the standard model,
 *       block state, item definition, loot table, name and tool tag files of simple content
 *   <li>{@code checkPolyResources} — finds broken resource paths, JSON and references; part of {@code check}
 *   <li>{@code runClient}, {@code runServer}, {@code worldCreateSaveTest}, {@code clientWorldReloadTest},
 *       {@code serverBootSmokeTest} — run the game through the published PolyLoader runtime with this mod
 * </ul>
 *
 * <p>PolyLoader artifacts are resolved from Maven Local until PolyLoader is published to a public repository
 * ({@code ./gradlew publishToMavenLocal} in the PolyLoader repository).
 */
public final class PolyModPlugin implements Plugin<Project> {

    @Override
    public void apply(Project project) {
        Properties versions = versions();
        String polyVersion = versions.getProperty("poly");
        // The Minecraft version to run: gradle.properties polyMinecraft=<version>, or PolyLoader's default.
        MinecraftVersions minecraftVersions = MinecraftVersions.bundled();
        String gameVersion = minecraftVersions.selected(project);

        project.getPluginManager().apply(JavaLibraryPlugin.class);
        project.getRepositories().mavenLocal();
        project.getRepositories().mavenCentral();
        // The Fabric bridge needs Fabric Loader's API interfaces at run time; only that group comes
        // from FabricMC's repository.
        project.getRepositories().exclusiveContent(content -> content.forRepositories(project.getRepositories()
                        .maven(repository -> {
                            repository.setName("FabricMC");
                            repository.setUrl("https://maven.fabricmc.net/");
                        }))
                .filter(filter -> filter.includeGroup("net.fabricmc")));

        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        java.getToolchain()
                .getLanguageVersion()
                .set(JavaLanguageVersion.of(minecraftVersions.javaVersion(gameVersion)));

        project.getDependencies().add("compileOnly", "dev.polyloader:poly-lifecycle-api:" + polyVersion);
        project.getDependencies().add("compileOnly", "org.slf4j:slf4j-api:" + versions.getProperty("slf4j"));

        Configuration runtime = project.getConfigurations().create("polyRuntime", configuration -> {
            configuration.setCanBeConsumed(false);
            configuration.setCanBeResolved(true);
        });
        project.getDependencies().add("polyRuntime", "dev.polyloader:poly-bootstrap:" + polyVersion);
        project.getDependencies()
                .add(
                        "polyRuntime",
                        "dev.polyloader:"
                                + MinecraftVersions.adapterModule(minecraftVersions.modulesVersion(gameVersion))
                                + ":"
                                + polyVersion);

        Configuration validator = project.getConfigurations().create("polyMetadataValidator", configuration -> {
            configuration.setCanBeConsumed(false);
            configuration.setCanBeResolved(true);
        });
        project.getDependencies().add("polyMetadataValidator", "dev.polyloader:poly-mod-metadata:" + polyVersion);

        JavaToolchainService toolchains = project.getExtensions().getByType(JavaToolchainService.class);
        TaskProvider<JavaExec> validate = project.getTasks().register("validatePolyModJson", JavaExec.class, task -> {
            task.setGroup("verification");
            task.setDescription("Validates src/main/resources/poly.mod.json with PolyLoader's metadata reader.");
            task.setClasspath(validator);
            task.getMainClass().set("dev.polyloader.runtime.metadata.ModMetadataValidatorMain");
            task.args(project.file("src/main/resources/poly.mod.json").getAbsolutePath());
            task.getInputs().file(project.file("src/main/resources/poly.mod.json"));
            task.getJavaLauncher().set(toolchains.launcherFor(java.getToolchain()));
        });
        project.getTasks().named("check").configure(check -> check.dependsOn(validate));
        ModResourceTasks.register(project);

        MinecraftRunTasks.register(
                project,
                runtime,
                project.files(project.getTasks().named("jar")),
                gameVersion,
                project.getLayout().getProjectDirectory().dir("run"));
    }

    private static Properties versions() {
        Properties properties = new Properties();
        try (InputStream input = PolyModPlugin.class.getResourceAsStream("poly-plugin.properties")) {
            if (input == null) {
                throw new IllegalStateException("poly-plugin.properties is missing from the PolyLoader Gradle plugin");
            }
            properties.load(input);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return properties;
    }
}
