package dev.voidmodloader.devtools.gradle;

import com.diffplug.gradle.spotless.SpotlessExtension;
import com.diffplug.gradle.spotless.SpotlessPlugin;
import java.util.List;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.MinimalExternalModuleDependency;
import org.gradle.api.artifacts.VersionCatalog;
import org.gradle.api.artifacts.VersionCatalogsExtension;
import org.gradle.api.plugins.JavaLibraryPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.api.tasks.javadoc.Javadoc;
import org.gradle.api.tasks.testing.Test;
import org.gradle.external.javadoc.StandardJavadocDocletOptions;
import org.gradle.jvm.toolchain.JavaLanguageVersion;

/**
 * Shared Java build rules for every VML module: Java toolchain, compiler strictness, JUnit, and
 * formatting checks wired into {@code check} (design doc §6.1, §7.4).
 */
public final class VmlJavaConventionsPlugin implements Plugin<Project> {

    @Override
    public void apply(Project project) {
        project.getPluginManager().apply(JavaLibraryPlugin.class);
        project.getPluginManager().apply(SpotlessPlugin.class);

        VersionCatalog libs = project.getExtensions()
                .getByType(VersionCatalogsExtension.class)
                .named("libs");

        project.setGroup(project.property("vml.group"));
        project.setVersion(project.property("vml.version"));

        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        int javaVersion = Integer.parseInt(requiredVersion(libs, "java"));
        java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(javaVersion));

        project.getTasks().withType(JavaCompile.class).configureEach(compile -> {
            compile.getOptions().setEncoding("UTF-8");
            compile.getOptions().getCompilerArgs().addAll(List.of("-Xlint:all", "-Werror"));
        });
        project.getTasks().withType(Javadoc.class).configureEach(javadoc -> {
            javadoc.getOptions().setEncoding("UTF-8");
            ((StandardJavadocDocletOptions) javadoc.getOptions()).addBooleanOption("Xdoclint:all,-missing", true);
        });

        project.getDependencies()
                .add("testImplementation", project.getDependencies().platform(library(libs, "junit-bom")));
        project.getDependencies().add("testImplementation", library(libs, "junit-jupiter"));
        project.getDependencies().add("testRuntimeOnly", library(libs, "junit-platform-launcher"));
        project.getTasks().withType(Test.class).configureEach(test -> {
            test.useJUnitPlatform();
            test.testLogging(logging -> logging.events("failed", "skipped"));
        });

        SpotlessExtension spotless = project.getExtensions().getByType(SpotlessExtension.class);
        spotless.java(format -> {
            format.target("src/**/*.java");
            format.palantirJavaFormat(requiredVersion(libs, "palantirJavaFormat"));
            format.removeUnusedImports();
            format.trimTrailingWhitespace();
            format.endWithNewline();
        });
    }

    private static Provider<MinimalExternalModuleDependency> library(VersionCatalog libs, String alias) {
        return libs.findLibrary(alias)
                .orElseThrow(() -> new IllegalStateException("Missing library alias in libs.versions.toml: " + alias));
    }

    private static String requiredVersion(VersionCatalog libs, String alias) {
        return libs.findVersion(alias)
                .orElseThrow(() -> new IllegalStateException("Missing version alias in libs.versions.toml: " + alias))
                .getRequiredVersion();
    }
}
