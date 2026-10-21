pluginManagement {
    // -PpolyLocalSdk: use a local PolyLoader build (./gradlew publishToMavenLocal and
    // ./gradlew -p build-logic publishToMavenLocal in PolyLoader) even for a version that is published.
    val localFirst = providers.gradleProperty("polyLocalSdk").isPresent
    repositories {
        if (localFirst) mavenLocal()
        // The PolyLoader SDK: the dev.polyloader.mod plugin and, through it, PolyLoader itself.
        maven("https://polyloader.dothome.co.kr/maven/") {
            name = "PolyLoader"
            content { includeGroupByRegex("dev\\.polyloader(\\..*)?") }
        }
        // A local PolyLoader build of a version the SDK repository does not have.
        if (!localFirst) mavenLocal()
        gradlePluginPortal()
    }
}

rootProject.name = "crystal-garden"
