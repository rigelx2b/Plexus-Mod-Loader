pluginManagement {
    repositories {
        // PolyLoader is not on a public repository yet: run `./gradlew publishToMavenLocal` and
        // `./gradlew -p build-logic publishToMavenLocal` in the PolyLoader repository first.
        mavenLocal()
        gradlePluginPortal()
    }
}

rootProject.name = "crystal-garden"
