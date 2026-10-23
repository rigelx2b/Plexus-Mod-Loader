import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier

plugins {
    id("poly.java-conventions")
}

description = "End-user installer: adds a Poly Mod Loader profile to the Minecraft Launcher (PolyModLoader-<version>.jar and .exe)."

// The installer runs outside the game, on whatever Java the user has; Java 17 is common enough.
tasks.compileJava {
    options.release = 17
}

dependencies {
    implementation(libs.gson)
}

// The Poly Mod Loader runtime the installer copies into the launcher's libraries/ folder: the launcher main
// class, the runtime, every supported version's adapter and game layer, and the loader bridges.
val installerRuntime = configurations.create("installerRuntime") {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}
dependencies {
    installerRuntime(project(":poly-bootstrap"))
}

// Minecraft ships these at the same versions (ADR-0005; see gradle/libs.versions.toml), so the profile uses
// the game's copy. error_prone_annotations only carries gson's compile-time annotations.
val providedByMinecraft = setOf(
    "com.google.code.gson:gson",
    "org.slf4j:slf4j-api",
    "com.google.errorprone:error_prone_annotations",
)
val polyModLoaderVersion = version.toString()
val polyGroup = group.toString()
val isWindows = System.getProperty("os.name").startsWith("Windows")
val supportedMinecraft = dev.polymodloader.devtools.gradle.minecraft.MinecraftVersions.of(project).runnable()

val installerPayload = tasks.register<dev.polymodloader.devtools.gradle.release.InstallerPayloadTask>("installerPayload") {
    description = "Collects the Poly Mod Loader runtime jars and their index for the installer."
    val artifacts = installerRuntime.incoming.artifacts.resolvedArtifacts
    libraries.set(artifacts.map { resolved ->
        resolved.mapNotNull { artifact ->
            val coordinates = when (val id = artifact.id.componentIdentifier) {
                is ProjectComponentIdentifier -> "$polyGroup:${id.projectName}:$polyModLoaderVersion"
                is ModuleComponentIdentifier -> "${id.group}:${id.module}:${id.version}"
                else -> throw GradleException("Unexpected installer runtime component $id")
            }
            if (coordinates.substringBeforeLast(':') in providedByMinecraft) null
            else coordinates to artifact.file.absolutePath
        }.toMap()
    })
    libraryFiles.from(installerRuntime)
    this.polyVersion = polyModLoaderVersion
    this.minecraftVersions = supportedMinecraft
    mainClass = "dev.polymodloader.bootstrap.PolyLauncherMain"
    outputDirectory = layout.buildDirectory.dir("installer-payload")
}

// PolyModLoader-<version>.jar: the installer with gson and the payload inside; double-click or java -jar.
val installerJar = tasks.register<Jar>("installerJar") {
    group = "distribution"
    description = "Builds the end-user installer PolyModLoader-<version>.jar."
    archiveFileName = "PolyModLoader-$polyModLoaderVersion.jar"
    destinationDirectory = layout.buildDirectory.dir("distributions")
    from(sourceSets.main.map { it.output })
    from(configurations.runtimeClasspath.map { classpath -> classpath.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF", "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA", "module-info.class",
            "META-INF/versions/**/module-info.class")
    }
    from(installerPayload)
    from(rootProject.layout.projectDirectory.file("LICENSE")) { into("META-INF") }
    from(rootProject.layout.projectDirectory.file("THIRD_PARTY_NOTICES.md")) { into("META-INF") }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes(
            "Main-Class" to "dev.polymodloader.installer.InstallerMain",
            "Implementation-Title" to "Poly Mod Loader installer",
            "Implementation-Version" to polyModLoaderVersion,
        )
    }
}

// PolyModLoader-<version>.exe (Windows): a small native program with the installer jar inside. It runs the jar
// with the Java runtime the Minecraft Launcher downloads (or JAVA_HOME / PATH), so players need no Java of
// their own. Needs Rust (cargo) on the build machine; not part of `build`.
val nativeDirectory = layout.projectDirectory.dir("native-windows")
val cargoTarget = layout.buildDirectory.dir("cargo")
val installerExe = tasks.register<Exec>("installerExe") {
    group = "distribution"
    description = "Builds the Windows installer PolyModLoader-<version>.exe (needs Rust)."
    dependsOn(installerJar)
    onlyIf("runs on Windows") { isWindows }
    val jar = installerJar.flatMap { it.archiveFile }
    inputs.file(jar)
    inputs.dir(nativeDirectory)
    outputs.dir(cargoTarget)
    workingDir(nativeDirectory)
    commandLine("cargo", "build", "--release", "--locked", "--target-dir", cargoTarget.get().asFile.absolutePath)
    doFirst {
        environment("POLY_INSTALLER_JAR", jar.get().asFile.absolutePath)
        environment("POLY_VERSION", polyModLoaderVersion)
    }
}
// Declares only its own file as output: build/distributions also holds the installer jar.
val installerExeFile = layout.buildDirectory.file("distributions/PolyModLoader-$polyModLoaderVersion.exe")
val installerExeCopy = tasks.register("installerExeDistribution") {
    group = "distribution"
    description = "Copies PolyModLoader-<version>.exe into build/distributions."
    dependsOn(installerExe)
    val source = cargoTarget.map { it.file("release/polymodloader-installer.exe") }
    inputs.file(source)
    outputs.file(installerExeFile)
    doLast { source.get().asFile.copyTo(installerExeFile.get().asFile, overwrite = true) }
}

tasks.register("installerDistributions") {
    group = "distribution"
    description = "Builds PolyModLoader-<version>.jar and, on Windows, PolyModLoader-<version>.exe."
    dependsOn(installerJar)
    if (isWindows) {
        dependsOn(installerExeCopy)
    }
}

// Other projects (the launcher profile test) take the installer jar from here.
configurations.create("installerJarElements") {
    isCanBeConsumed = true
    isCanBeResolved = false
    outgoing.artifact(installerJar)
}

// The dedicated server path end to end: the installer jar installs a server (Mojang's server jar, network needed)
// into a fresh folder, then java -jar polymodloader-server.jar nogui starts it through Poly Mod Loader up to Minecraft's EULA
// check, which nobody accepts here. Headless; the Minecraft version is the newest the installer lists.
val serverJava = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
tasks.register("serverInstallTest") {
    group = "verification"
    description = "Installs a dedicated server with the installer jar and starts it up to the EULA check."
    dependsOn(installerJar)
    val jar = installerJar.flatMap { it.archiveFile }
    val java = serverJava.map { it.executablePath.asFile.absolutePath }
    val folder = layout.buildDirectory.dir("server install test/server")
    val newest = supportedMinecraft.last()
    val workDirectory = projectDir
    doLast {
        val server = folder.get().asFile
        server.deleteRecursively()
        fun run(directory: File, vararg command: String): String {
            val process = ProcessBuilder(*command).directory(directory).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            if (process.waitFor() != 0) {
                throw GradleException("${command.joinToString(" ")} failed:\n$output")
            }
            return output
        }
        run(workDirectory, java.get(), "-jar", jar.get().asFile.absolutePath, "install-server",
            "--dir", server.absolutePath, "--minecraft", newest, "--max-memory", "2G")
        val log = run(server, java.get(), "-Xmx2G", "-jar", "polymodloader-server.jar", "nogui")
        val expected = listOf(
            "[Poly Mod Loader] Phase BOOTSTRAP",
            "[Poly Mod Loader] Minecraft $newest (DEDICATED_SERVER)",
            "You need to agree to the EULA in order to run the server",
        )
        val missing = expected.filter { it !in log }
        if (missing.isNotEmpty() || !server.resolve("eula.txt").readText().contains("eula=false")) {
            throw GradleException("serverInstallTest: missing $missing in the server log:\n$log")
        }
        println("serverInstallTest passed (${expected.size} log lines, eula.txt left at eula=false)")
    }
}
