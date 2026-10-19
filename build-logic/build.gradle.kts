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
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    val values = mapOf(
        "vml" to project.version.toString(),
        "java" to libs.versions.java.get(),
        "slf4j" to libs.versions.slf4j.get(),
    )
    inputs.properties(values)
    filesMatching("**/vml-plugin.properties") {
        expand(values)
    }
    // The supported Minecraft versions, for mod projects (ADR-0011).
    from("../gradle/minecraft-versions.properties") {
        into("dev/voidmodloader/devtools/gradle/minecraft")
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
        create("vmlMinecraftVersions") {
            id = "vml.minecraft-versions"
            implementationClass = "dev.voidmodloader.devtools.gradle.minecraft.MinecraftVersionsPlugin"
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
