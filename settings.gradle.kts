pluginManagement {
    includeBuild("build-logic")
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

rootProject.name = "void-mod-loader"

include(
    "vml-runtime-api",
    "vml-lifecycle-api",
    "vml-event-api",
    "vml-system-api",
    "vml-system-registry",
    "vml-mod-metadata",
    "vml-transform-api",
    "vml-transform-engine",
    "vml-version-adapter-api",
    "vml-version-adapter-v26_2",
    "vml-runtime-impl",
    "vml-bootstrap",
    "examples:minimal-native-mod",
    "examples:custom-system-mod",
    "examples:transform-demo-mod",
)
