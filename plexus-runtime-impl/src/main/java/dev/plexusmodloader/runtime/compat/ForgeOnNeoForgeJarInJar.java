package dev.plexusmodloader.runtime.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;

/**
 * Forge on NeoForge (ADR-0051 30): the jars a Forge mod nests with Forge's jar-in-jar ({@code
 * META-INF/jarjar/metadata.json}). NeoForge's FML reads the same file from every mod file it found, the Forge mods the
 * host hands over among them, and loads the nested jars through its own readers. A nested plain library is loaded as
 * NeoForge loads any mod's nested library; a nested Forge mod would be taken for a library (its {@code mods.toml} is
 * not NeoForge's), and never constructed, so a jar that nests one is left out.
 *
 * <p>A nested jar counts as a plain library when it has no {@code mods.toml} or {@code neoforge.mods.toml}, no {@code
 * FMLModType} or {@code MixinConfigs} in its manifest, no jar-in-jar file of its own, and no service of a loader
 * ({@code META-INF/services/} named for {@code net.minecraftforge}, {@code net.neoforged}, {@code cpw.mods} or {@code
 * org.spongepowered}). Its classes are checked against the Forge API scope like the mod's own ({@link
 * ForgeOnNeoForgeScope#collect}).
 *
 * <p>Thread: stateless.
 */
public final class ForgeOnNeoForgeJarInJar {

    /** The jar-in-jar file, as Forge and NeoForge name it. */
    public static final String METADATA = "META-INF/jarjar/metadata.json";

    private static final List<String> LOADER_SERVICES =
            List.of("net.minecraftforge.", "net.neoforged.", "cpw.mods.", "org.spongepowered.");

    private ForgeOnNeoForgeJarInJar() {}

    /** A jar the metadata names: its identifier, version range and artifact version, and its path in the mod jar. */
    public record Nested(String group, String artifact, String range, String version, String path) {
        public Nested {
            Objects.requireNonNull(group, "group");
            Objects.requireNonNull(artifact, "artifact");
            Objects.requireNonNull(range, "range");
            Objects.requireNonNull(version, "version");
            Objects.requireNonNull(path, "path");
        }

        String id() {
            return group + ":" + artifact;
        }
    }

    /**
     * The jars {@code jar}'s metadata names, empty without metadata.
     *
     * @throws IOException when the metadata cannot be read or is not the format Forge writes
     */
    public static List<Nested> nested(JarFile jar) throws IOException {
        JarEntry entry = jar.getJarEntry(METADATA);
        if (entry == null) {
            return List.of();
        }
        String text;
        try (InputStream input = jar.getInputStream(entry)) {
            text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        List<Nested> nested = new ArrayList<>();
        try {
            JsonArray jars = JsonParser.parseString(text).getAsJsonObject().getAsJsonArray("jars");
            if (jars == null) {
                throw new IOException(METADATA + " has no \"jars\" array");
            }
            for (JsonElement element : jars) {
                JsonObject object = element.getAsJsonObject();
                JsonObject identifier = object.getAsJsonObject("identifier");
                JsonObject version = object.getAsJsonObject("version");
                nested.add(new Nested(
                        identifier.get("group").getAsString(),
                        identifier.get("artifact").getAsString(),
                        version.get("range").getAsString(),
                        version.get("artifactVersion").getAsString(),
                        object.get("path").getAsString()));
            }
        } catch (JsonParseException | IllegalStateException | ClassCastException | NullPointerException e) {
            throw new IOException(METADATA + " is not the format Forge writes: " + e, e);
        }
        return List.copyOf(nested);
    }

    /**
     * What keeps {@code jar}'s nested jars from loading on NeoForge as plain libraries, and the Forge classes and members
     * their classes use beyond the scope, added to {@code found} as {@link ForgeOnNeoForgeScope#unsupported} names
     * them. Nothing for a jar without metadata.
     *
     * @throws IOException when a nested jar or its classes cannot be read
     */
    static void scope(JarFile jar, Set<String> found) throws IOException {
        List<Nested> nested;
        try {
            nested = nested(jar);
        } catch (IOException e) {
            found.add(METADATA + " (" + e.getMessage() + ")");
            return;
        }
        for (Nested library : nested) {
            JarEntry entry = jar.getJarEntry(library.path());
            if (entry == null) {
                found.add(METADATA + " (" + library.path() + " is not in the jar)");
                continue;
            }
            byte[] bytes;
            try (InputStream input = jar.getInputStream(entry)) {
                bytes = input.readAllBytes();
            }
            if (isForgeMod(bytes)) {
                // ADR-0051 60: a nested Forge mod is handed over as a mod of its own (ForgeOnNeoForgeNestedMods), with
                // its own checks; what keeps it out keeps this jar out too.
                continue;
            }
            String notLibrary = notLibrary(bytes);
            if (notLibrary != null) {
                found.add(METADATA + " (" + library.path() + " " + notLibrary + ")");
                continue;
            }
            try (JarInputStream input = new JarInputStream(new ByteArrayInputStream(bytes))) {
                for (JarEntry inner = input.getNextJarEntry(); inner != null; inner = input.getNextJarEntry()) {
                    String name = inner.getName();
                    if (name.endsWith(".class")
                            && !name.startsWith("META-INF/")
                            && !name.endsWith("module-info.class")) {
                        ForgeOnNeoForgeScope.collect(input.readAllBytes(), found);
                    }
                }
            }
        }
    }

    /**
     * Whether the nested jar {@code bytes} is a Forge mod the host can take as one of its own (ADR-0051 60): a {@code
     * META-INF/mods.toml}, and no {@code neoforge.mods.toml}, {@code FMLModType}, {@code MixinConfigs}, jar-in-jar file
     * or loader service.
     */
    static boolean isForgeMod(byte[] bytes) throws IOException {
        boolean forgeMetadata = false;
        try (JarInputStream input = new JarInputStream(new ByteArrayInputStream(bytes))) {
            Manifest manifest = input.getManifest();
            if (manifest != null
                    && (manifest.getMainAttributes().getValue("FMLModType") != null
                            || manifest.getMainAttributes().getValue("MixinConfigs") != null)) {
                return false;
            }
            for (JarEntry entry = input.getNextJarEntry(); entry != null; entry = input.getNextJarEntry()) {
                String name = entry.getName();
                if (name.equals("META-INF/mods.toml")) {
                    forgeMetadata = true;
                } else if (name.equals("META-INF/neoforge.mods.toml") || name.equals(METADATA)) {
                    return false;
                } else if (name.startsWith("META-INF/services/")) {
                    String service = name.substring("META-INF/services/".length());
                    if (LOADER_SERVICES.stream().anyMatch(service::startsWith)) {
                        return false;
                    }
                }
            }
        }
        return forgeMetadata;
    }

    /** Why the nested jar {@code bytes} is not a plain library, or {@code null} when it is one. */
    static String notLibrary(byte[] bytes) throws IOException {
        try (JarInputStream input = new JarInputStream(new ByteArrayInputStream(bytes))) {
            Manifest manifest = input.getManifest();
            if (manifest != null) {
                String type = manifest.getMainAttributes().getValue("FMLModType");
                if (type != null) {
                    return "is an FML " + type + " jar";
                }
                if (manifest.getMainAttributes().getValue("MixinConfigs") != null) {
                    return "has Mixin configurations";
                }
            }
            for (JarEntry entry = input.getNextJarEntry(); entry != null; entry = input.getNextJarEntry()) {
                String name = entry.getName();
                if (name.equals("META-INF/mods.toml") || name.equals("META-INF/neoforge.mods.toml")) {
                    return "is a mod (" + name + "), which NeoForge would load as a library and never construct";
                }
                if (name.equals(METADATA)) {
                    return "nests jars itself";
                }
                if (name.startsWith("META-INF/services/")) {
                    String service = name.substring("META-INF/services/".length());
                    if (LOADER_SERVICES.stream().anyMatch(service::startsWith)) {
                        return "provides the loader service " + service;
                    }
                }
            }
        }
        return null;
    }

    /**
     * What keeps the plain libraries {@code jar} nests from joining the game next to the host's: a class the host
     * already has ({@code hostHas}, by class file name; two modules cannot hold one package), or the same library
     * nested by another jar of the launch with another range or version, where NeoForge's jar-in-jar selection may find
     * no version for both, which stops FML. Nothing for a jar without metadata.
     *
     * @param others the other jars of the launch that FML reads nested jars from, with the libraries each nests
     * @throws IOException when a nested jar cannot be read
     */
    static List<String> clashes(JarFile jar, Map<Path, List<Nested>> others, Predicate<String> hostHas)
            throws IOException {
        List<String> reasons = new ArrayList<>();
        for (Nested library : nested(jar)) {
            JarEntry entry = jar.getJarEntry(library.path());
            if (entry == null) {
                continue;
            }
            byte[] bytes;
            try (InputStream input = jar.getInputStream(entry)) {
                bytes = input.readAllBytes();
            }
            try (JarInputStream input = new JarInputStream(new ByteArrayInputStream(bytes))) {
                for (JarEntry inner = input.getNextJarEntry(); inner != null; inner = input.getNextJarEntry()) {
                    String name = inner.getName();
                    // Every modular jar has a module-info.class; it names the jar's module, not a class of a package.
                    if (name.endsWith(".class")
                            && !name.startsWith("META-INF/")
                            && !name.endsWith("module-info.class")
                            && hostHas.test(name)) {
                        reasons.add(library.path() + " has " + name + ", which the host has already");
                        break;
                    }
                }
            }
            others.forEach((other, libraries) -> {
                for (Nested same : libraries) {
                    if (same.id().equals(library.id())
                            && (!same.range().equals(library.range())
                                    || !same.version().equals(library.version()))) {
                        reasons.add(library.path() + " (" + library.id() + " " + library.range() + ", "
                                + library.version() + ") is nested by " + other.getFileName() + " as " + same.range()
                                + ", " + same.version() + ", and NeoForge's jar-in-jar selection between them is not"
                                + " checked");
                    }
                }
            });
        }
        return List.copyOf(reasons);
    }
}
