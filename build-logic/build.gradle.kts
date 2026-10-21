import java.util.Properties

plugins {
    `java-gradle-plugin`
    `maven-publish`
}

// Version and coordinates come from the main build so the published plugin matches the runtime.
val polyProperties = Properties().apply { file("../gradle.properties").inputStream().use(::load) }
group = polyProperties.getProperty("poly.group")
version = polyProperties.getProperty("poly.version")

java {
    withSourcesJar()
}

dependencies {
    implementation(libs.spotless.gradle.plugin)
    implementation(libs.gson)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(gradleTestKit())
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    val values = mapOf(
        "poly" to project.version.toString(),
        "java" to libs.versions.java.get(),
        "slf4j" to libs.versions.slf4j.get(),
    )
    inputs.properties(values)
    filesMatching("**/poly-plugin.properties") {
        expand(values)
    }
    // The supported Minecraft versions, for mod projects (ADR-0011).
    from("../gradle/minecraft-versions.properties") {
        into("dev/polyloader/devtools/gradle/minecraft")
    }
}

gradlePlugin {
    plugins {
        create("polyJavaConventions") {
            id = "poly.java-conventions"
            implementationClass = "dev.polyloader.devtools.gradle.PolyJavaConventionsPlugin"
        }
        create("polyMinecraftDev") {
            id = "poly.minecraft-dev"
            implementationClass = "dev.polyloader.devtools.gradle.minecraft.MinecraftDevPlugin"
        }
        create("polyMinecraftCompile") {
            id = "poly.minecraft-compile"
            implementationClass = "dev.polyloader.devtools.gradle.minecraft.MinecraftCompilePlugin"
        }
        create("polyMinecraftVersions") {
            id = "poly.minecraft-versions"
            implementationClass = "dev.polyloader.devtools.gradle.minecraft.MinecraftVersionsPlugin"
        }
        create("polyModTemplate") {
            id = "poly.mod-template"
            implementationClass = "dev.polyloader.devtools.gradle.mod.ModTemplatePlugin"
        }
        create("polyMod") {
            id = "dev.polyloader.mod"
            implementationClass = "dev.polyloader.devtools.gradle.minecraft.PolyModPlugin"
            displayName = "PolyLoader mod development"
            description = "Builds, validates, and runs PolyLoader Native mods against Minecraft through PolyLoader, and generates and checks their resource files."
        }
    }
}

publishing {
    publications.withType<MavenPublication>().matching { it.name == "pluginMaven" }.configureEach {
        artifactId = "poly-gradle-plugin"
    }
}
