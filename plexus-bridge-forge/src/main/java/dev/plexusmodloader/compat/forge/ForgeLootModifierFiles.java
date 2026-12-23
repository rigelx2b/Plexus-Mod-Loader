package dev.plexusmodloader.compat.forge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Which loot modifier files of the Forge mods NeoForge must not read (ADR-0051 169). Both loaders read {@code
 * data/<namespace>/loot_modifiers/}, but Forge applies only the files that a {@value #LIST} names. NeoForge applies each
 * file from 26.1.2 on, so that it reports the list itself as a broken modifier; before, it applies the files its own
 * list names, which {@link ForgeDataFiles} makes from Forge's.
 *
 * <p>FML gets the jars without the list and without the files no Forge mod's list names. A data pack's own list is not
 * read.
 *
 * <p>Thread: stateless; called while the game host starts.
 */
final class ForgeLootModifierFiles {

    static final String LIST = "data/forge/loot_modifiers/global_loot_modifiers.json";

    private static final String DATA = "data/";
    private static final String FOLDER = "/loot_modifiers/";
    private static final String JSON = ".json";

    private ForgeLootModifierFiles() {}

    /**
     * By jar, the entries FML gets it without; only jars that have some.
     *
     * @throws IOException when a jar cannot be read
     */
    static Map<Path, Set<String>> unread(List<Path> jars) throws IOException {
        Set<String> listed = new HashSet<>();
        Map<Path, Set<String>> files = new LinkedHashMap<>();
        for (Path path : jars) {
            try (JarFile jar = new JarFile(path.toFile())) {
                Set<String> modifiers = new TreeSet<>();
                for (JarEntry entry : jar.stream().toList()) {
                    if (modifier(entry.getName())) {
                        modifiers.add(entry.getName());
                    }
                }
                JarEntry list = jar.getJarEntry(LIST);
                if (list != null) {
                    try (InputStream input = jar.getInputStream(list)) {
                        listed.addAll(entries(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                    }
                }
                files.put(path, modifiers);
            }
        }
        files.values().forEach(modifiers -> modifiers.removeAll(listed));
        files.values().removeIf(Set::isEmpty);
        return files;
    }

    private static boolean modifier(String entry) {
        int namespaceEnd = entry.indexOf('/', DATA.length());
        return entry.startsWith(DATA)
                && entry.endsWith(JSON)
                && namespaceEnd > 0
                && entry.startsWith(FOLDER, namespaceEnd);
    }

    /** The files the list {@code text} names; none when it is no such list, which Forge reports and skips too. */
    private static Set<String> entries(String text) {
        Set<String> files = new HashSet<>();
        try {
            JsonElement json = JsonParser.parseString(text);
            if (json instanceof JsonObject object && object.get("entries") instanceof JsonArray entries) {
                for (JsonElement entry : entries) {
                    if (entry.isJsonPrimitive()) {
                        String id = entry.getAsString();
                        int colon = id.indexOf(':');
                        String namespace = colon <= 0 ? "minecraft" : id.substring(0, colon);
                        files.add(DATA + namespace + FOLDER + id.substring(colon + 1) + JSON);
                    }
                }
            }
        } catch (JsonParseException e) {
            return Set.of();
        }
        return files;
    }
}
