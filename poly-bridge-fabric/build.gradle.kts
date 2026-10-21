plugins {
    id("poly.java-conventions")
}

description = "Fabric bridge: fabric.mod.json analysis, Fabric Loader API for bridged mods, entrypoint loading."

// Fabric Loader (Apache-2.0) itself never starts. Its public API (net.fabricmc.api, net.fabricmc.loader.api) and
// the version parser that API uses are packed into this jar with the licence; the bridge provides its own
// FabricLoaderImpl and DefaultLanguageAdapter, the only internal classes that API refers to (ADR-0016).
val fabricLoaderJar = configurations.create("fabricLoaderJar") {
    isCanBeConsumed = false
    isTransitive = false
}
dependencies {
    implementation(project(":poly-bridge-api"))
    implementation(libs.gson)
    compileOnly(libs.fabric.loader) { isTransitive = false }
    fabricLoaderJar(libs.fabric.loader)
}
// The closure of the public API's references (checked with javap), minus the two classes the bridge provides
// itself.
val fabricLoaderApiClasses = listOf(
    "net/fabricmc/api/**",
    "net/fabricmc/loader/api/**",
    "net/fabricmc/loader/util/**",
    // The pre-1.0 adapter interface, still implemented by language mods such as fabric-language-kotlin.
    "net/fabricmc/loader/language/LanguageAdapter*",
    "net/fabricmc/loader/impl/util/version/**",
    "net/fabricmc/loader/impl/util/ExceptionUtil*",
    "net/fabricmc/loader/impl/util/UrlUtil*",
    "net/fabricmc/loader/impl/util/UrlConversionException*",
    "net/fabricmc/loader/impl/util/SystemProperties*",
    "LICENSE_fabric-loader",
)
val fabricLoaderApi = tasks.register<Sync>("fabricLoaderApi") {
    // Declared as an input: Gradle does not rerun the copy when only the patterns change.
    inputs.property("classes", fabricLoaderApiClasses)
    from(provider { zipTree(fabricLoaderJar.singleFile) })
    include(fabricLoaderApiClasses)
    into(layout.buildDirectory.dir("fabric-loader-api"))
}
tasks.jar {
    from(fabricLoaderApi)
}
dependencies {
    // Tests see exactly the Fabric classes the bridge jar carries.
    testImplementation(files(fabricLoaderApi))
}

// The Fabric Loader API version on the class path; mods that require "fabricloader" are checked against it.
tasks.processResources {
    val fabricLoaderVersion = libs.versions.fabricLoader.get()
    inputs.property("fabricLoaderVersion", fabricLoaderVersion)
    filesMatching("dev/polyloader/compat/fabric/fabric-bridge.properties") {
        expand("fabricLoaderVersion" to fabricLoaderVersion)
    }
}
