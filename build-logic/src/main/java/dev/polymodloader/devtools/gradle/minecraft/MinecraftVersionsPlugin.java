package dev.polymodloader.devtools.gradle.minecraft;

import java.util.List;
import org.gradle.api.Plugin;
import org.gradle.api.Project;

/**
 * Root-project plugin for the supported Minecraft versions (ADR-0011): checks {@value
 * MinecraftVersions#FILE} and registers {@code newMinecraftVersion} and {@code minecraftVersions}.
 */
public final class MinecraftVersionsPlugin implements Plugin<Project> {

    @Override
    public void apply(Project project) {
        MinecraftVersions versions = MinecraftVersions.of(project);
        project.getTasks().register("newMinecraftVersion", NewMinecraftVersionTask.class, task -> {
            task.setGroup("poly minecraft");
            task.setDescription("Copies a supported Minecraft version's modules to start supporting a new version"
                    + " (-Pfrom=<version> -Pto=<version> [-Pjava=<version>]).");
            task.getRepositoryRoot().set(project.getLayout().getProjectDirectory());
            task.getLocalMinecraftFiles().set(LocalMinecraftFiles.directory(project));
            task.getFrom().set(project.getProviders().gradleProperty("from"));
            task.getTo().set(project.getProviders().gradleProperty("to"));
            task.getJavaVersion()
                    .set(project.getProviders().gradleProperty("java").map(Integer::parseInt));
        });
        project.getTasks().register("minecraftVersionDiff", MinecraftVersionDiffTask.class, task -> {
            task.setGroup("poly minecraft");
            task.setDescription("Reports what a supported version's modules use that another Minecraft version changed"
                    + " (-Pfrom=<supported version> -Pto=<version>), before newMinecraftVersion or a hotfix entry.");
            String from = project.getProviders()
                    .gradleProperty("from")
                    .getOrElse(versions.defaultVersion());
            if (!versions.supported().contains(from)) {
                throw new IllegalArgumentException("-Pfrom=" + from + " is not a supported Minecraft version "
                        + versions.supported() + "; its modules are what minecraftVersionDiff checks.");
            }
            task.getFrom().set(from);
            task.getTo().set(project.getProviders().gradleProperty("to"));
            for (String module : List.of(MinecraftVersions.adapterModule(from), MinecraftVersions.gameLayerModule(from))) {
                task.dependsOn(":" + module + ":classes");
                task.getModuleClasses().from(project.file(module + "/build/classes/java/main"));
            }
            task.getCacheDirectory()
                    .set(project.getLayout()
                            .dir(project.provider(() -> project.getGradle()
                                    .getGradleUserHomeDir()
                                    .toPath()
                                    .resolve("caches")
                                    .resolve("poly-minecraft")
                                    .toFile())));
            task.getLocalFilesDirectory().set(LocalMinecraftFiles.directory(project));
            task.getReportFile()
                    .set(project.getLayout()
                            .getBuildDirectory()
                            .file(task.getTo()
                                    .map(to -> "reports/minecraft-version-diff/" + from + "-to-" + to + ".md")));
        });
        project.getTasks().register("minecraftVersions", task -> {
            task.setGroup("poly minecraft");
            task.setDescription("Lists the supported Minecraft versions and their modules.");
            task.doLast(ignored -> {
                for (String version : versions.supported()) {
                    task.getLogger()
                            .lifecycle(
                                    "Minecraft {} (Java {}){}: {}, {}",
                                    version,
                                    versions.javaVersion(version),
                                    version.equals(versions.defaultVersion()) ? " [default]" : "",
                                    MinecraftVersions.adapterModule(version),
                                    MinecraftVersions.gameLayerModule(version));
                    for (String hotfix : versions.hotfixes().getOrDefault(version, List.of())) {
                        task.getLogger().lifecycle("Minecraft {}: hotfix, runs on the modules of {}", hotfix, version);
                    }
                }
            });
        });
    }
}
