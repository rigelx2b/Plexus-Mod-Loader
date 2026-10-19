import java.util.Properties

plugins {
    `java-gradle-plugin`
    `maven-publish`
}

// Version and coordinates come from the main build so the published plugin matches the runtime.
val vmlProperties = Properties().apply { file("../gradle.properties").inputStream().use(::load) }
group = vmlProperties.getProperty("vml.group")
version = vmlProperties.getProperty("vml.version")

java {
    withSourcesJar()
}

dependencies {
    implementation(libs.spotless.gradle.plugin)
    implementation(libs.gson)
}

tasks.processResources {
    val values = mapOf(
        "vml" to project.version.toString(),
        "minecraft" to libs.versions.minecraft.get(),
        "java" to libs.versions.java.get(),
        "slf4j" to libs.versions.slf4j.get(),
    )
    inputs.properties(values)
    filesMatching("**/vml-plugin.properties") {
        expand(values)
    }
}

gradlePlugin {
    plugins {
        create("vmlJavaConventions") {
            id = "vml.java-conventions"
            implementationClass = "dev.voidmodloader.devtools.gradle.VmlJavaConventionsPlugin"
        }
        create("vmlMinecraftDev") {
            id = "vml.minecraft-dev"
            implementationClass = "dev.voidmodloader.devtools.gradle.minecraft.MinecraftDevPlugin"
        }
        create("vmlMinecraftCompile") {
            id = "vml.minecraft-compile"
            implementationClass = "dev.voidmodloader.devtools.gradle.minecraft.MinecraftCompilePlugin"
        }
        create("vmlMod") {
            id = "dev.voidmodloader.mod"
            implementationClass = "dev.voidmodloader.devtools.gradle.minecraft.VmlModPlugin"
            displayName = "Void Mod Loader mod development"
            description = "Builds, validates, and runs VML Native mods against Minecraft through VML."
        }
    }
}

publishing {
    publications.withType<MavenPublication>().matching { it.name == "pluginMaven" }.configureEach {
        artifactId = "vml-gradle-plugin"
    }
}
