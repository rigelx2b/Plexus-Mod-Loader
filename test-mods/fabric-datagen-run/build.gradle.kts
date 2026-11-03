plugins {
    id("plexus.java-conventions")
    id("plexus.minecraft-compile") apply false
}

description = "Fabric mod whose fabric-datagen entrypoint real Fabric API's data generation runs at a dedicated server start."

// Fabric API's recipe provider changed between 26.2 and 26.3, so its stand-in and the mod's recipe provider come from
// a version directory: v26_3 for a 26.3 build, v26_2 for every other version, as for the other test mods that compile
// against 26.2 (plexusCompileMinecraft=26.2) and whose metadata the root build points at the version a build runs. Real
// Fabric API data generation runs on 26.2 and 26.3 only (fabricDatagenRun in plexus-bootstrap); the other versions
// build and package the same mod, so the matrix of builds covers every supported and experimental version.
val minecraftVersions = dev.plexusmodloader.devtools.gradle.minecraft.MinecraftVersions.of(project)
val compileMinecraft = minecraftVersions.modulesVersion(minecraftVersions.selected(project)).let {
    if (it == "26.3") it else "26.2"
}
extra["plexusCompileMinecraft"] = compileMinecraft
apply(plugin = "plexus.minecraft-compile")
val versionDirectory = "v" + dev.plexusmodloader.devtools.gradle.minecraft.MinecraftVersions.moduleId(compileMinecraft)

dependencies {
    "compileOnly"(libs.fabric.loader) { isTransitive = false }
}

// Stand-ins for the Fabric API classes the mod uses; never packaged. Fabric API itself comes from the mod corpus at run
// time, as from a player's mods folder. The stubs see the game classes too.
val stubs = sourceSets.create("stubs") {
    java.srcDir("src/stubs-$versionDirectory/java")
}
configurations.named(stubs.compileOnlyConfigurationName) {
    extendsFrom(configurations.compileOnly.get())
}
sourceSets.main {
    java.srcDir("src/$versionDirectory/java")
    compileClasspath += stubs.output
}

// The game jar references JetBrains annotations that are not on the class path; javac warns about
// every use (classfile lint), which -Werror would turn into errors.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-classfile")
}
