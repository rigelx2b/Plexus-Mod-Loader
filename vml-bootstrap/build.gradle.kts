plugins {
    id("vml.java-conventions")
    id("vml.minecraft-dev")
}

description = "VML launcher entry point and Minecraft development run tasks."

dependencies {
    implementation(project(":vml-runtime-impl"))
    runtimeOnly(project(":vml-version-adapter-v26_2"))
    implementation(libs.slf4j.api)

    vmlDevMod(project(":examples:minimal-native-mod"))
}

tasks.named<dev.voidmodloader.devtools.gradle.minecraft.ServerBootSmokeTestTask>("serverBootSmokeTest") {
    expectedOutput.addAll(
        "[VML] Phase BOOTSTRAP",
        "[VML] Minecraft 26.2 (DEDICATED_SERVER) via adapter minecraft-26.2",
        "[VML] Phase DISCOVERY: 1 mod file(s)",
        "[VML] Loaded mod minimal_native_mod 0.1.0",
        "[VML] Transformation plan: 1 rule(s) accepted, 0 rejected",
        "[minimal_native_mod] Hello from minimal_native_mod 0.1.0 on DEDICATED_SERVER",
        "[VML] Phase GAME_LAUNCH: net.minecraft.server.Main",
        "You need to agree to the EULA in order to run the server",
    )
}
