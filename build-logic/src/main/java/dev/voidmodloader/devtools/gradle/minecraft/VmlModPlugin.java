package dev.voidmodloader.devtools.gradle.minecraft;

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
 * Plugin for VML Native mod projects ({@code plugins { id("dev.voidmodloader.mod") }}).
 *
 * <ul>
 *   <li>Java toolchain matching the Minecraft version the mod runs on: VML's default, or the one set
 *       with {@code vmlMinecraft=<version>} in {@code gradle.properties}
 *   <li>{@code compileOnly} dependencies on the public VML API and SLF4J (both provided at run time)
 *   <li>{@code validateVoidModJson} — runs VML's own metadata validator; part of {@code check}
 *   <li>{@code runClient}, {@code runServer}, {@code worldCreateSaveTest}, {@code clientWorldReloadTest},
 *       {@code serverBootSmokeTest} — run the game through the published VML runtime with this mod
 * </ul>
 *
 * <p>VML artifacts are resolved from Maven Local until VML is published to a public repository
 * ({@code ./gradlew publishToMavenLocal} in the VML repository).
 */
public final class VmlModPlugin implements Plugin<Project> {

    @Override
    public void apply(Project project) {
        Properties versions = versions();
        String vmlVersion = versions.getProperty("vml");
        // The Minecraft version to run: gradle.properties vmlMinecraft=<version>, or VML's default.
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

        project.getDependencies().add("compileOnly", "dev.voidmodloader:vml-lifecycle-api:" + vmlVersion);
        project.getDependencies().add("compileOnly", "org.slf4j:slf4j-api:" + versions.getProperty("slf4j"));

        Configuration runtime = project.getConfigurations().create("vmlRuntime", configuration -> {
            configuration.setCanBeConsumed(false);
            configuration.setCanBeResolved(true);
        });
        project.getDependencies().add("vmlRuntime", "dev.voidmodloader:vml-bootstrap:" + vmlVersion);
        project.getDependencies()
                .add("vmlRuntime", "dev.voidmodloader:" + MinecraftVersions.adapterModule(gameVersion) + ":" + vmlVersion);

        Configuration validator = project.getConfigurations().create("vmlMetadataValidator", configuration -> {
            configuration.setCanBeConsumed(false);
            configuration.setCanBeResolved(true);
        });
        project.getDependencies().add("vmlMetadataValidator", "dev.voidmodloader:vml-mod-metadata:" + vmlVersion);

        JavaToolchainService toolchains = project.getExtensions().getByType(JavaToolchainService.class);
        TaskProvider<JavaExec> validate = project.getTasks().register("validateVoidModJson", JavaExec.class, task -> {
            task.setGroup("verification");
            task.setDescription("Validates src/main/resources/void.mod.json with VML's metadata reader.");
            task.setClasspath(validator);
            task.getMainClass().set("dev.voidmodloader.runtime.metadata.ModMetadataValidatorMain");
            task.args(project.file("src/main/resources/void.mod.json").getAbsolutePath());
            task.getInputs().file(project.file("src/main/resources/void.mod.json"));
            task.getJavaLauncher().set(toolchains.launcherFor(java.getToolchain()));
        });
        project.getTasks().named("check").configure(check -> check.dependsOn(validate));

        MinecraftRunTasks.register(
                project,
                runtime,
                project.files(project.getTasks().named("jar")),
                gameVersion,
                project.getLayout().getProjectDirectory().dir("run"));
    }

    private static Properties versions() {
        Properties properties = new Properties();
        try (InputStream input = VmlModPlugin.class.getResourceAsStream("vml-plugin.properties")) {
            if (input == null) {
                throw new IllegalStateException("vml-plugin.properties is missing from the VML Gradle plugin");
            }
            properties.load(input);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return properties;
    }
}
