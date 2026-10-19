pluginManagement {
    repositories {
        // VML is not on a public repository yet: run `./gradlew publishToMavenLocal` and
        // `./gradlew -p build-logic publishToMavenLocal` in the VML repository first.
        mavenLocal()
        gradlePluginPortal()
    }
}

rootProject.name = "my-vml-mod"
