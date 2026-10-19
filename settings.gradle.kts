pluginManagement {
    includeBuild("build-logic")
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        exclusiveContent {
            forRepository { maven("https://maven.fabricmc.net/") { name = "FabricMC" } }
            filter { includeGroup("net.fabricmc") }
        }
    }
}

rootProject.name = "void-mod-loader"

include(
    "vml-runtime-api",
    "vml-lifecycle-api",
    "vml-event-api",
    "vml-game-api",
    "vml-system-api",
    "vml-system-registry",
    "vml-mod-metadata",
    "vml-transform-api",
    "vml-transform-engine",
    "vml-version-adapter-api",
    "vml-version-adapter-v26_2",
    "vml-game-v26_2",
    "vml-runtime-impl",
    "vml-bridge-api",
    "vml-bridge-fabric",
    "vml-bridge-forge",
    "vml-bootstrap",
    "examples:minimal-native-mod",
    "examples:custom-system-mod",
    "examples:transform-demo-mod",
    "examples:native-showcase-mod",
    "test-mods:fabric-entrypoint-only",
    "test-mods:neoforge-blocked",
    "test-mods:transform-conflict",
)
