package dev.polyloader.devtools.gradle;

import com.diffplug.gradle.spotless.SpotlessExtension;
import com.diffplug.gradle.spotless.SpotlessPlugin;
import java.io.File;
import java.util.List;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.MinimalExternalModuleDependency;
import org.gradle.api.artifacts.VersionCatalog;
import org.gradle.api.artifacts.VersionCatalogsExtension;
import org.gradle.api.plugins.JavaLibraryPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.publish.PublishingExtension;
import org.gradle.api.publish.maven.MavenPublication;
import org.gradle.api.publish.maven.plugins.MavenPublishPlugin;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.api.tasks.javadoc.Javadoc;
import org.gradle.api.tasks.testing.Test;
import org.gradle.external.javadoc.StandardJavadocDocletOptions;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaLanguageVersion;

/**
 * Shared Java build rules for every PolyLoader module: Java toolchain, compiler strictness, JUnit, and
 * formatting checks wired into {@code check} (design doc §6.1, §7.4).
 */
public final class PolyJavaConventionsPlugin implements Plugin<Project> {

    @Override
    public void apply(Project project) {
        project.getPluginManager().apply(JavaLibraryPlugin.class);
        project.getPluginManager().apply(SpotlessPlugin.class);
        project.getPluginManager().apply(MavenPublishPlugin.class);

        VersionCatalog libs = project.getExtensions()
                .getByType(VersionCatalogsExtension.class)
                .named("libs");

        project.setGroup(project.property("poly.group"));
        project.setVersion(project.property("poly.version"));

        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        int javaVersion = Integer.parseInt(requiredVersion(libs, "java"));
        java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(javaVersion));
        java.withSourcesJar();
        java.withJavadocJar();

        // Every module is published as dev.polyloader:<module name> so mod projects can depend on
        // the API modules and run the game through the published runtime (dev.polyloader.mod plugin).
        PublishingExtension publishing = project.getExtensions().getByType(PublishingExtension.class);
        publishing.getPublications().create("maven", MavenPublication.class, publication -> {
            publication.from(project.getComponents().getByName("java"));
            publication.setArtifactId(project.getName());
        });

        // Every jar carries PolyLoader's license and the third-party notices (LICENSE section 4).
        project.getTasks().named("jar", Jar.class).configure(jar -> jar.from(
                project.files(
                        new File(project.getRootDir(), "LICENSE"),
                        new File(project.getRootDir(), "THIRD_PARTY_NOTICES.md")),
                spec -> spec.into("META-INF")));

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
        // JavaDoc errors fail the build: public API documentation is part of the API (design doc §5.9).
        project.getTasks().named("check").configure(check -> check.dependsOn(project.getTasks().named("javadoc")));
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
