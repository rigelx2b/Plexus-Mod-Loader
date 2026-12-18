package dev.plexusmodloader.installer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Prism Launcher instance ZIP (ADR-0062): its files against the handwritten 26.3 fixture, the format rules Prism
 * Launcher applies when it imports and loads them, and the refusal of versions before 26.1.
 */
class PrismInstanceExporterTest {

    private static final String FIXTURE = "/dev/plexusmodloader/installer/prism/26.3/";

    /** Prism's component uid rule (OneSixVersionFormat.cpp, ADR-0062). */
    private static final Pattern UID = Pattern.compile("[a-zA-Z0-9-_]+(?:\\.[a-zA-Z0-9-_]+)*");

    /** Keys that would change what Prism takes from Minecraft's component, or that Prism rejects. */
    private static final List<String> FORBIDDEN_COMPONENT_KEYS = List.of(
            "id",
            "mainJar",
            "minecraftArguments",
            "+minecraftArguments",
            "-minecraftArguments",
            "assets",
            "type",
            "tweakers",
            "+tweakers",
            "-tweakers",
            "-libraries",
            "+libraries",
            "+agents");

    @TempDir
    Path folder;

    @Test
    void exportMatchesTheHandwrittenFixture() throws Exception {
        Path zip = folder.resolve("plexus-26.3.zip");
        List<String> progress = new ArrayList<>();
        new PrismInstanceExporter(payload()).export("26.3", zip, progress::add);

        Map<String, String> entries = entries(zip);
        assertEquals(
                List.of(
                        "instance.cfg",
                        "mmc-pack.json",
                        "patches/dev.plexusmodloader.json",
                        "patches/net.fabricmc.fabric-loader.json",
                        "patches/net.neoforged.json"),
                List.copyOf(entries.keySet()));
        assertEquals(fixture("instance.cfg"), entries.get("instance.cfg"));
        assertEquals(json(fixture("mmc-pack.json")), json(entries.get("mmc-pack.json")));
        for (String patch : List.of(
                "patches/dev.plexusmodloader.json",
                "patches/net.fabricmc.fabric-loader.json",
                "patches/net.neoforged.json")) {
            assertEquals(json(fixture(patch)), json(entries.get(patch)), patch);
        }
        assertEquals(List.of("Wrote the Prism Launcher instance " + zip.toAbsolutePath()), progress);
    }

    @Test
    void everySupportedVersionFollowsPrismFormatRules() throws Exception {
        for (String minecraft : List.of("26.1", "26.1.1", "26.1.2", "26.2", "26.3")) {
            PrismInstanceFiles files = PrismInstanceFiles.of(fullPayload(), minecraft);

            JsonObject pack = json(files.componentList());
            assertEquals(1, pack.get("formatVersion").getAsInt(), minecraft);
            var components = pack.getAsJsonArray("components");
            assertEquals(4, components.size(), minecraft);
            assertEquals(
                    "net.minecraft",
                    components.get(0).getAsJsonObject().get("uid").getAsString());
            assertEquals(
                    minecraft,
                    components.get(0).getAsJsonObject().get("version").getAsString());
            assertEquals(
                    List.of("net.fabricmc.fabric-loader", "net.neoforged"),
                    List.of(
                            components.get(1).getAsJsonObject().get("uid").getAsString(),
                            components.get(2).getAsJsonObject().get("uid").getAsString()));
            // Plexus Mod Loader last, so its mainClass is the one Prism launches.
            assertEquals(
                    "dev.plexusmodloader",
                    components.get(3).getAsJsonObject().get("uid").getAsString());

            assertEquals(
                    List.of("net.fabricmc.fabric-loader", "net.neoforged"),
                    List.copyOf(files.markers().keySet()));
            for (Map.Entry<String, String> entry : files.markers().entrySet()) {
                JsonObject marker = json(entry.getValue());
                // Only what Prism's "Add Empty" writes: nothing that could reach the launch or pull in the real loader.
                assertEquals(
                        List.of("formatVersion", "name", "uid", "version"),
                        List.copyOf(marker.keySet()),
                        entry.getKey());
                assertEquals(entry.getKey(), marker.get("uid").getAsString());
                assertEquals("plexus", marker.get("version").getAsString());
                assertTrue(marker.get("name").getAsString().endsWith("(via Plexus)"), entry.getKey());
            }
            assertFalse(files.markers().containsKey("org.quiltmc.quilt-loader"));
            assertFalse(files.markers().containsKey("net.minecraftforge"));

            JsonObject component = json(files.component());
            assertEquals(1, component.get("formatVersion").getAsInt());
            String uid = component.get("uid").getAsString();
            assertTrue(UID.matcher(uid).matches(), uid);
            assertEquals(PrismInstanceExporter.COMPONENT, "patches/" + uid + ".json");
            for (String key : FORBIDDEN_COMPONENT_KEYS) {
                assertFalse(component.has(key), minecraft + " component has " + key);
            }
            JsonObject requirement = component.getAsJsonArray("requires").get(0).getAsJsonObject();
            assertEquals("net.minecraft", requirement.get("uid").getAsString());
            assertEquals(minecraft, requirement.get("equals").getAsString());

            List<String> names = new ArrayList<>();
            for (JsonElement element : component.getAsJsonArray("libraries")) {
                JsonObject library = element.getAsJsonObject();
                names.add(library.get("name").getAsString());
                JsonObject artifact = library.getAsJsonObject("downloads").getAsJsonObject("artifact");
                // MojangVersionFormat requires these three; Prism checks the download by the SHA-1.
                assertTrue(artifact.get("sha1").getAsString().matches("[0-9a-f]{40}"), library.toString());
                assertTrue(artifact.get("size").getAsLong() > 0, library.toString());
                String url = artifact.get("url").getAsString();
                assertTrue(url.startsWith("https://"), url);
                assertTrue(url.endsWith("/" + artifact.get("path").getAsString()), url);
            }
            assertEquals(
                    fullPayload().libraries().stream()
                            .map(InstallerPayload.Library::name)
                            .toList(),
                    names);

            List<String> jvm = new ArrayList<>();
            component.getAsJsonArray("+jvmArgs").forEach(arg -> jvm.add(arg.getAsString()));
            assertEquals(
                    List.of(
                            "-Dplexus.launchTarget=client",
                            "-javaagent:${library_directory}/dev/plexusmodloader/plexus-bootstrap/2.5.0/"
                                    + "plexus-bootstrap-2.5.0.jar"),
                    jvm);
            assertFalse(jvm.stream().anyMatch(arg -> arg.contains("plexus.gameJar")));

            for (String line : files.instanceConfig().split("\n")) {
                if (line.contains("=")) {
                    String value = line.substring(line.indexOf('=') + 1);
                    assertFalse(value.matches(".*[;,=\"].*"), line);
                }
            }
            assertTrue(files.instanceConfig().contains("\nInstanceType=OneSix\n"));
        }
    }

    @Test
    void plexusJarsComeFromThePlexusRepositoryAndOthersFromMavenCentral() {
        assertEquals(
                "https://www.plexusmc.net/maven/dev/plexusmodloader/plexus-bootstrap/2.5.0/plexus-bootstrap-2.5.0.jar",
                PrismInstanceFiles.downloadUrl(bootstrap()));
        assertEquals(
                "https://www.plexusmc.net/maven/dev/plexusmodloader/mod/x/1/x-1.jar",
                PrismInstanceFiles.downloadUrl(new InstallerPayload.Library(
                        "dev.plexusmodloader.mod:x:1", "dev/plexusmodloader/mod/x/1/x-1.jar", "", 1)));
        assertEquals(
                "https://repo1.maven.org/maven2/org/ow2/asm/asm/9.11.1/asm-9.11.1.jar",
                PrismInstanceFiles.downloadUrl(asm()));
        assertEquals(
                "https://repo1.maven.org/maven2/dev/plexusmodloaderx/y/1/y-1.jar",
                PrismInstanceFiles.downloadUrl(new InstallerPayload.Library(
                        "dev.plexusmodloaderx:y:1", "dev/plexusmodloaderx/y/1/y-1.jar", "", 1)));
    }

    @Test
    void theZipHasNothingPrismWouldTakeForAnotherPackFormat() throws Exception {
        Path zip = folder.resolve("instance.zip");
        new PrismInstanceExporter(payload()).export("26.3", zip, line -> {});
        for (String name : entries(zip).keySet()) {
            assertFalse(
                    name.equals("manifest.json") || name.equals("modrinth.index.json") || name.startsWith("bin/"),
                    name);
            assertFalse(name.endsWith(".jar"), "the ZIP must not carry a jar: " + name);
        }
    }

    @Test
    void sameInputGivesTheSameBytes() throws Exception {
        Path first = folder.resolve("a.zip");
        Path second = folder.resolve("b.zip");
        new PrismInstanceExporter(payload()).export("26.3", first, line -> {});
        new PrismInstanceExporter(payload()).export("26.3", second, line -> {});
        assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second));
    }

    @Test
    void onlyVersionsFrom26Point1AreSupported() {
        assertEquals(
                List.of("26.1", "26.1.1", "26.1.2", "26.2", "26.3"),
                new PrismInstanceExporter(fullPayload()).supportedVersions());
    }

    @Test
    void versionsBefore26Point1AreRefusedWithTheSupportedList() {
        for (String legacy : List.of("1.20.1", "1.20.4", "1.21.1", "1.21.11")) {
            Path zip = folder.resolve(legacy + ".zip");
            InstallerException error = assertThrows(
                    InstallerException.class,
                    () -> new PrismInstanceExporter(fullPayload()).export(legacy, zip, line -> {}));
            assertTrue(
                    error.getMessage().contains("it supports 26.1, 26.1.1, 26.1.2, 26.2, 26.3."), error.getMessage());
            assertTrue(error.getMessage().contains("remapped"), error.getMessage());
            assertFalse(Files.exists(zip), legacy);
        }
    }

    @Test
    void unknownVersionIsRefused() {
        InstallerException error = assertThrows(
                InstallerException.class,
                () -> new PrismInstanceExporter(fullPayload()).export("26.4", folder.resolve("x.zip"), line -> {}));
        assertTrue(error.getMessage().contains("does not support Minecraft 26.4"), error.getMessage());
        assertFalse(error.getMessage().contains("remapped"), error.getMessage());
    }

    @Test
    void aPayloadWithoutTheAgentCannotBeExported() {
        InstallerPayload noAgent = new InstallerPayload(
                "2.5.0", List.of("26.3"), "dev.plexusmodloader.bootstrap.PlexusLauncherMain", List.of(asm()), path -> {
                    throw new IOException("not read");
                });
        assertThrows(IllegalArgumentException.class, () -> PrismInstanceFiles.of(noAgent, "26.3"));
    }

    @Test
    void commandLineWritesTheZip() throws Exception {
        Path zip = folder.resolve("out/plexus.zip");
        Result result = run("install-prism", "--minecraft", "26.3", "--output", zip.toString());
        assertEquals(0, result.exit(), result.err());
        assertTrue(Files.isRegularFile(zip));
        assertTrue(result.out().contains("Add Instance > Import"), result.out());
    }

    @Test
    void commandLineRefusesALegacyVersionWithExitCodeOne() {
        Path zip = folder.resolve("legacy.zip");
        Result result = run("install-prism", "--minecraft", "1.21.11", "--output", zip.toString());
        assertEquals(1, result.exit());
        assertTrue(result.err().contains("it supports 26.1, 26.1.1, 26.1.2, 26.2, 26.3."), result.err());
        assertFalse(Files.exists(zip));
    }

    @Test
    void commandLineNeedsAnOutput() {
        Result result = run("install-prism", "--minecraft", "26.3");
        assertEquals(2, result.exit());
        assertTrue(result.err().contains("--output"), result.err());
    }

    private record Result(int exit, String out, String err) {}

    private static Result run(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int exit = new InstallerCommandLine(
                        fullPayload(),
                        new PrintStream(out, true, StandardCharsets.UTF_8),
                        new PrintStream(err, true, StandardCharsets.UTF_8))
                .run(List.of(args));
        return new Result(exit, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    /** The fixture's three jars (real 2.5.0 values) and one version before 26.1. */
    private static InstallerPayload payload() {
        return payload(List.of("1.21.11", "26.3"));
    }

    /** The same jars with every version Plexus Mod Loader 2.5.0 supports. */
    private static InstallerPayload fullPayload() {
        return payload(List.of("1.20.1", "1.20.4", "1.21.1", "1.21.11", "26.1", "26.1.1", "26.1.2", "26.2", "26.3"));
    }

    private static InstallerPayload payload(List<String> versions) {
        return new InstallerPayload(
                "2.5.0",
                versions,
                "dev.plexusmodloader.bootstrap.PlexusLauncherMain",
                List.of(
                        bootstrap(),
                        new InstallerPayload.Library(
                                "dev.plexusmodloader:plexus-runtime-impl:2.5.0",
                                "dev/plexusmodloader/plexus-runtime-impl/2.5.0/plexus-runtime-impl-2.5.0.jar",
                                "934350f8f94de6718a7f80b066b9e90ae6bac436",
                                479778),
                        asm()),
                Optional.of(new InstallerPayload.Agent(
                        "dev.plexusmodloader:plexus-bootstrap:2.5.0",
                        "dev.plexusmodloader.bootstrap.SystemClassPathAgent")),
                path -> {
                    throw new IOException("the export reads no jar: " + path);
                });
    }

    private static InstallerPayload.Library bootstrap() {
        return new InstallerPayload.Library(
                "dev.plexusmodloader:plexus-bootstrap:2.5.0",
                "dev/plexusmodloader/plexus-bootstrap/2.5.0/plexus-bootstrap-2.5.0.jar",
                "a99a8172d0a2b88029b2bdb32eb13ec8f9f29ebe",
                15835);
    }

    private static InstallerPayload.Library asm() {
        return new InstallerPayload.Library(
                "org.ow2.asm:asm:9.11.1",
                "org/ow2/asm/asm/9.11.1/asm-9.11.1.jar",
                "edb29aa0c2da2918ce338fb7b218c21ea138dde2",
                131138);
    }

    private static Map<String, String> entries(Path zip) throws IOException {
        Map<String, String> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip), StandardCharsets.UTF_8)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                entries.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return entries;
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = PrismInstanceExporterTest.class.getResourceAsStream(FIXTURE + name)) {
            if (in == null) {
                throw new IOException("missing fixture " + FIXTURE + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }
}
