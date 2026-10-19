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

// One version adapter and one game layer per supported Minecraft version (ADR-0011).
val minecraftVersions = java.util.Properties().apply {
    file("gradle/minecraft-versions.properties").inputStream().use(::load)
}
for (version in minecraftVersions.getProperty("supported").split(",").map(String::trim).filter(String::isNotEmpty)) {
    val id = version.replace('.', '_').replace('-', '_')
    for (module in listOf("vml-version-adapter-v$id", "vml-game-v$id")) {
        require(file(module).isDirectory) {
            "Minecraft $version is listed in gradle/minecraft-versions.properties but $module/ is missing; " +
                "create it with ./gradlew newMinecraftVersion -Pfrom=<version> -Pto=$version"
        }
        include(module)
    }
}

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
    "tools:api-reference",
)
