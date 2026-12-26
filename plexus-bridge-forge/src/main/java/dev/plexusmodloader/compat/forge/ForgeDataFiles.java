package dev.plexusmodloader.compat.forge;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * A Forge mod's data files under the names NeoForge reads (ADR-0051 169). Biome modifiers: Forge reads {@code
 * data/<namespace>/forge/biome_modifier/}, NeoForge {@code data/<namespace>/neoforge/biome_modifier/}. The files are
 * copied unchanged to a folder that FML gets as a second content root of the mod's jar.
 *
 * <p>The list of loot modifiers: NeoForge 26.1 and 26.1.1 apply the files their own list names ({@value #LIST}), as Forge
 * does with its own; later releases have no list. {@link #readsLootList} tells them apart. A jar that has NeoForge's list
 * itself keeps it.
 *
 * <p>Only a biome modifier whose {@code type} is a mod's own is copied. Forge's own types ({@code forge:add_features} and the
 * others) are not registered on NeoForge, where such a file would stop the world from loading; those are reported.
 *
 * <p>Thread: stateless; called while the game host starts.
 */
final class ForgeDataFiles {

    static final String LIST = "data/neoforge/loot_modifiers/global_loot_modifiers.json";

    private static final String LOOT_MANAGER = "net/neoforged/neoforge/common/loot/LootModifierManager.class";
    private static final String LIST_PATH = "loot_modifiers/global_loot_modifiers.json";
    private static final String DATA = "data/";
    private static final String FORGE = "/forge/biome_modifier/";
    private static final String NEOFORGE = "/neoforge/biome_modifier/";

    private ForgeDataFiles() {}

    /**
     * What {@link #extract} found in one jar.
     *
     * @param folder the content root with the copied files; empty when the jar has none
     * @param forgeTypes the entries left out because their type is Forge's own
     */
    record Extracted(Optional<Path> folder, List<String> forgeTypes) {
        Extracted {
            forgeTypes = List.copyOf(forgeTypes);
        }
    }

    /**
     * Whether NeoForge's loot modifier manager reads a list: its class file has the list's path as a constant.
     *
     * @throws IOException when the jar cannot be read or has no such class
     */
    static boolean readsLootList(Path neoForgeUniversal) throws IOException {
        try (JarFile jar = new JarFile(neoForgeUniversal.toFile())) {
            JarEntry entry = jar.getJarEntry(LOOT_MANAGER);
            if (entry == null) {
                throw new IOException(neoForgeUniversal + " has no " + LOOT_MANAGER);
            }
            try (InputStream input = jar.getInputStream(entry)) {
                return new String(input.readAllBytes(), StandardCharsets.ISO_8859_1).contains(LIST_PATH);
            }
        }
    }

    /**
     * Copies {@code jar}'s biome modifier files, and its list of loot modifiers when {@code lootList}, below {@code cache}, in a folder named by their content, so that a
     * folder never changes once written and a changed mod gets another.
     *
     * @throws IOException when the jar cannot be read or the folder not written
     */
    static Extracted extract(Path jar, boolean lootList, Path cache) throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        List<String> forgeTypes = new ArrayList<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            JarEntry list = file.getJarEntry(ForgeLootModifierFiles.LIST);
            if (lootList && list != null && file.getJarEntry(LIST) == null) {
                try (InputStream input = file.getInputStream(list)) {
                    files.put(LIST, input.readAllBytes());
                }
            }
            for (JarEntry entry : file.stream().toList()) {
                String name = entry.getName();
                Optional<String> moved = neoForgeName(name);
                if (entry.isDirectory() || moved.isEmpty()) {
                    continue;
                }
                byte[] bytes;
                try (InputStream input = file.getInputStream(entry)) {
                    bytes = input.readAllBytes();
                }
                if (forgeType(bytes)) {
                    forgeTypes.add(name);
                } else {
                    files.put(moved.get(), bytes);
                }
            }
        }
        if (files.isEmpty()) {
            return new Extracted(Optional.empty(), forgeTypes);
        }
        Path folder = cache.resolve(digest(files)).toAbsolutePath().normalize();
        for (Map.Entry<String, byte[]> entry : files.entrySet()) {
            Path target = folder.resolve(entry.getKey()).normalize();
            if (!target.startsWith(folder)) {
                throw new IOException("Entry " + entry.getKey() + " of " + jar + " is outside its folder");
            }
            if (!Files.isRegularFile(target) || Files.size(target) != entry.getValue().length) {
                Files.createDirectories(target.getParent());
                Path partial = Files.createTempFile(cache, "data", ".part");
                try {
                    Files.write(partial, entry.getValue());
                    Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(partial);
                }
            }
        }
        return new Extracted(Optional.of(folder), forgeTypes);
    }

    /** NeoForge's name for the biome modifier file {@code entry}; empty for any other entry. */
    static Optional<String> neoForgeName(String entry) {
        int namespaceEnd = entry.indexOf('/', DATA.length());
        if (!entry.startsWith(DATA)
                || !entry.endsWith(".json")
                || namespaceEnd < 0
                || !entry.startsWith(FORGE, namespaceEnd)) {
            return Optional.empty();
        }
        return Optional.of(
                entry.substring(0, namespaceEnd) + NEOFORGE + entry.substring(namespaceEnd + FORGE.length()));
    }

    /** Whether the file's type is Forge's own. A file that is no JSON is not: the game reports it, as under Forge. */
    private static boolean forgeType(byte[] bytes) {
        try {
            JsonElement json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            JsonElement type = json.isJsonObject() ? json.getAsJsonObject().get("type") : null;
            return type != null && type.isJsonPrimitive() && type.getAsString().startsWith("forge:");
        } catch (JsonParseException e) {
            return false;
        }
    }

    private static String digest(Map<String, byte[]> files) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            files.forEach((name, bytes) -> {
                digest.update(name.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
                digest.update(HexFormat.of().toHexDigits(bytes.length).getBytes(StandardCharsets.UTF_8));
                digest.update(bytes);
            });
            return HexFormat.of().formatHex(digest.digest(), 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Java has no SHA-256", e);
        }
    }
}
