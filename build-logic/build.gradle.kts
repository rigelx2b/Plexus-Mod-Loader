plugins {
    `java-gradle-plugin`
}

dependencies {
    implementation(libs.spotless.gradle.plugin)
    implementation(libs.gson)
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
    }
}
