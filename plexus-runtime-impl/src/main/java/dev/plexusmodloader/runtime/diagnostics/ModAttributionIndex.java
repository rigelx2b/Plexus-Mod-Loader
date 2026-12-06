package dev.plexusmodloader.runtime.diagnostics;

import dev.plexusmodloader.compat.bridge.BridgeLaunchContext;
import dev.plexusmodloader.runtime.lifecycle.RuntimeLoadedMods;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Every file Plexus Mod Loader hands to a class loader or a host loader, mapped to the file the player installed, the
 * loader and the mods declared in it (ADR-0055 point 1). Built once at discovery, before any mod code runs, and read
 * when a class or an error is attributed.
 *
 * <p>A host loader that extracts a mod's nested jar itself (NeoForge's FML into {@code .cache/jij/<hash>/}) defines its
 * classes from a copy no one reported. Such a copy is matched to the nested entry with the same content (SHA-256),
 * computed the first time a file is not found, so a missed copy is {@code UNKNOWN}, never a wrong mod.
 *
 * <p>Thread-safe once built.
 */
public final class ModAttributionIndex {

    /**
     * One file a class loader reads classes from.
     *
     * @param file the file, absolute and normalised
     * @param installedFile the file the player installed, by name (a nested jar as {@code container.jar!/entry})
     * @param loader the loader that runs its mods, in lower case ({@code plexus}, {@code fabric}, {@code minecraft})
     * @param modIds the mods it declares, in the order they were added
     */
    public record IndexedFile(Path file, String installedFile, String loader, List<String> modIds) {

        public IndexedFile {
            modIds = List.copyOf(modIds);
        }
    }

    /** A host's nested mod known only by its container and entry; the host extracts it where it chooses. */
    private record HostNestedEntry(Path container, String entry, String loader, List<String> modIds) {}

    /** A jar installed directly whose mods the host runs; a jar nested in it may hold them instead. */
    private record HostJar(Path jar, String loader, List<String> modIds) {}

    private static final String NESTED = "META-INF/jarjar/";
    private static final Pattern MOD_ID = Pattern.compile("modId\\s*=\\s*[\"']([^\"']+)[\"']");

    private final Map<Path, IndexedFile> byFile;
    private final List<HostNestedEntry> hostNested;
    private final List<HostJar> hostJars;
    /** Files not in {@link #byFile}, once looked up by content. */
    private final Map<Path, Optional<IndexedFile>> byContent = new ConcurrentHashMap<>();
    /** SHA-256 of each host nested entry, computed on the first miss. */
    private volatile Map<String, HostNestedEntry> hostNestedByHash;

    private ModAttributionIndex(
            Map<Path, IndexedFile> byFile, List<HostNestedEntry> hostNested, List<HostJar> hostJars) {
        this.byFile = Collections.unmodifiableMap(new LinkedHashMap<>(byFile));
        this.hostNested = List.copyOf(hostNested);
        this.hostJars = List.copyOf(hostJars);
    }

    /** A new, empty builder. */
    public static Builder builder() {
        return new Builder();
    }

    /** An index without files: every lookup answers empty. */
    public static ModAttributionIndex empty() {
        return builder().build();
    }

    /** The indexed files, in the order they were first added. */
    public List<IndexedFile> files() {
        return List.copyOf(byFile.values());
    }

    /**
     * The entry for {@code file}: the file itself when it was indexed, otherwise a host's copy of a nested jar with the
     * same content. Empty when neither.
     */
    public Optional<IndexedFile> find(Path file) {
        Path key = key(file);
        IndexedFile direct = byFile.get(key);
        if (direct != null) {
            return Optional.of(direct);
        }
        if (hostNested.isEmpty() && hostJars.isEmpty()) {
            return Optional.empty();
        }
        return byContent.computeIfAbsent(key, this::findByContent);
    }

    /** The entry for a class loader's code source location; empty for a location that is not a local file. */
    public Optional<IndexedFile> find(URL location) {
        return pathOf(location).flatMap(this::find);
    }

    /**
     * {@code location} as a local path: a {@code file:} URL, or a {@code jar:file:...!/} URL naming a whole local jar
     * (Forge's module locations on 26.x). Empty for another scheme ({@code jrt:}, a union file system) and for a
     * location inside a jar.
     */
    public static Optional<Path> pathOf(URL location) {
        if (location == null) {
            return Optional.empty();
        }
        try {
            if ("jar".equalsIgnoreCase(location.getProtocol())) {
                String spec = location.getFile();
                int separator = spec.indexOf("!/");
                if (separator < 0 || separator != spec.length() - 2) {
                    return Optional.empty();
                }
                URI jar = new URI(spec.substring(0, separator));
                return "file".equalsIgnoreCase(jar.getScheme()) ? Optional.of(Path.of(jar)) : Optional.empty();
            }
            if (!"file".equalsIgnoreCase(location.getProtocol())) {
                return Optional.empty();
            }
            return Optional.of(Path.of(location.toURI()));
        } catch (URISyntaxException | IllegalArgumentException | FileSystemNotFoundException e) {
            return Optional.empty();
        }
    }

    private Optional<IndexedFile> findByContent(Path file) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        Optional<String> hash = sha256(file);
        if (hash.isEmpty()) {
            return Optional.empty();
        }
        HostNestedEntry entry = hostNestedByHash().get(hash.get());
        return entry == null
                ? Optional.empty()
                : Optional.of(new IndexedFile(
                        file, nestedName(entry.container(), entry.entry()), entry.loader(), entry.modIds()));
    }

    private Map<String, HostNestedEntry> hostNestedByHash() {
        Map<String, HostNestedEntry> hashes = hostNestedByHash;
        if (hashes == null) {
            synchronized (this) {
                hashes = hostNestedByHash;
                if (hashes == null) {
                    Map<String, HostNestedEntry> computed = new LinkedHashMap<>();
                    for (HostNestedEntry entry : hostNested) {
                        entrySha256(entry.container(), entry.entry())
                                .ifPresent(hash -> computed.putIfAbsent(hash, entry));
                    }
                    for (HostJar jar : hostJars) {
                        nestedDeclaringItsMods(jar, computed);
                    }
                    hashes = Map.copyOf(computed);
                    hostNestedByHash = hashes;
                }
            }
        }
        return hashes;
    }

    /**
     * Adds to {@code hashes} each jar nested in {@code jar} ({@code META-INF/jarjar/}) that declares one of the mods the
     * host runs from {@code jar}, with those mods. Sodium's NeoForge build is a library jar whose mod, declared in
     * both, runs from the nested jar, which the host's mod list does not name.
     */
    private static void nestedDeclaringItsMods(HostJar jar, Map<String, HostNestedEntry> hashes) {
        try (JarFile outer = new JarFile(jar.jar().toFile())) {
            for (ZipEntry entry : Collections.list(outer.entries())) {
                if (!entry.getName().startsWith(NESTED) || !entry.getName().endsWith(".jar")) {
                    continue;
                }
                byte[] bytes;
                try (InputStream input = outer.getInputStream(entry)) {
                    bytes = input.readAllBytes();
                }
                List<String> mods = new ArrayList<>(declaredMods(bytes));
                mods.retainAll(jar.modIds());
                if (!mods.isEmpty()) {
                    String hash = digest(new ByteArrayInputStream(bytes));
                    hashes.putIfAbsent(hash, new HostNestedEntry(jar.jar(), entry.getName(), jar.loader(), mods));
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            // A jar that cannot be read leaves its nested copies UNKNOWN, never another mod's.
        }
    }

    /** The mod IDs a jar's {@code META-INF/neoforge.mods.toml} or {@code META-INF/mods.toml} declares. */
    private static Set<String> declaredMods(byte[] jar) throws IOException {
        Set<String> ids = new LinkedHashSet<>();
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry entry = input.getNextEntry(); entry != null; entry = input.getNextEntry()) {
                if (entry.getName().equals("META-INF/neoforge.mods.toml")
                        || entry.getName().equals("META-INF/mods.toml")) {
                    Matcher matcher = MOD_ID.matcher(new String(input.readAllBytes(), StandardCharsets.UTF_8));
                    while (matcher.find()) {
                        ids.add(matcher.group(1));
                    }
                }
            }
        }
        return ids;
    }

    /** {@code file}, absolute and normalised: the form both sides of a lookup use. */
    static Path key(Path file) {
        return file.toAbsolutePath().normalize();
    }

    /** {@code container.jar!/entry}, the name attribution shows for a nested jar. */
    static String nestedName(Path container, String entry) {
        return container.getFileName() + "!/" + entry;
    }

    private static Optional<String> sha256(Path file) {
        try (InputStream input = Files.newInputStream(file)) {
            return Optional.of(digest(input));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static Optional<String> entrySha256(Path container, String entryName) {
        try (JarFile jar = new JarFile(container.toFile())) {
            ZipEntry entry = jar.getEntry(entryName);
            if (entry == null) {
                return Optional.empty();
            }
            try (InputStream input = jar.getInputStream(entry)) {
                return Optional.of(digest(input));
            }
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static String digest(InputStream input) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required of every Java runtime", e);
        }
        byte[] buffer = new byte[64 * 1024];
        for (int read = input.read(buffer); read >= 0; read = input.read(buffer)) {
            digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** Collects the files; the same file added twice keeps its first installed name and loader and gains the mods. */
    public static final class Builder {

        private record Pending(String installedFile, String loader, Set<String> modIds) {}

        private final Map<Path, Pending> files = new LinkedHashMap<>();
        private final List<HostNestedEntry> hostNested = new ArrayList<>();
        private final List<HostJar> hostJars = new ArrayList<>();

        private Builder() {}

        /**
         * Adds {@code file}, which a class loader reads classes from.
         *
         * @param file the file handed to the class loader (a copy is fine)
         * @param installedFile the file the player installed, by name
         * @param loader the loader in lower case
         * @param modId a mod it declares; {@code null} for a file of no mod (a mod is added by a later call)
         * @return this builder
         */
        public Builder add(Path file, String installedFile, String loader, String modId) {
            Path key;
            try {
                key = key(file);
            } catch (InvalidPathException e) {
                return this;
            }
            Pending pending =
                    files.computeIfAbsent(key, ignored -> new Pending(installedFile, loader, new LinkedHashSet<>()));
            if (modId != null) {
                pending.modIds().add(modId);
            }
            return this;
        }

        /**
         * Adds a mod nested in {@code container} at {@code entry}, which a host loader extracts itself and so is known
         * by content only.
         *
         * @return this builder
         */
        public Builder addHostNested(Path container, String entry, String loader, String modId) {
            for (int i = 0; i < hostNested.size(); i++) {
                HostNestedEntry existing = hostNested.get(i);
                if (existing.container().equals(container) && existing.entry().equals(entry)) {
                    List<String> ids = new ArrayList<>(existing.modIds());
                    if (!ids.contains(modId)) {
                        ids.add(modId);
                    }
                    hostNested.set(i, new HostNestedEntry(container, entry, existing.loader(), ids));
                    return this;
                }
            }
            hostNested.add(new HostNestedEntry(container, entry, loader, List.of(modId)));
            return this;
        }

        /**
         * Adds a loaded mod of any loader by the file its classes are read from: a nested copy under its container's
         * name, a copy a bridge prepared (ADR-0037) under the name of the jar it stands for, and a host's nested mod
         * (whose jar is its container) by content.
         *
         * @param mod the mod, as {@link BridgeLaunchContext#mods()} lists it
         * @param preparedCopies each jar a bridge prepared, to the jar it stands for
         * @return this builder
         */
        public Builder addLoadedMod(BridgeLaunchContext.LoadedMod mod, Map<Path, Path> preparedCopies) {
            if (mod.jar() == null) {
                return this;
            }
            String loader = RuntimeLoadedMods.loader(mod);
            if (mod.containerJar() != null && mod.nestedEntry() != null) {
                if (key(mod.jar()).equals(key(mod.containerJar()))) {
                    return addHostNested(mod.containerJar(), mod.nestedEntry(), loader, mod.modId());
                }
                return add(mod.jar(), nestedName(mod.containerJar(), mod.nestedEntry()), loader, mod.modId());
            }
            if (mod.runByHost()) {
                addHostJar(mod.jar(), loader, mod.modId());
            }
            Path installed = preparedCopies.getOrDefault(mod.jar(), mod.jar());
            return add(mod.jar(), String.valueOf(installed.getFileName()), loader, mod.modId());
        }

        private void addHostJar(Path jar, String loader, String modId) {
            for (int i = 0; i < hostJars.size(); i++) {
                HostJar existing = hostJars.get(i);
                if (existing.jar().equals(jar)) {
                    if (!existing.modIds().contains(modId)) {
                        List<String> ids = new ArrayList<>(existing.modIds());
                        ids.add(modId);
                        hostJars.set(i, new HostJar(jar, existing.loader(), ids));
                    }
                    return;
                }
            }
            hostJars.add(new HostJar(jar, loader, List.of(modId)));
        }

        /**
         * Adds the file {@code type} was loaded from as {@code modId}'s, when it has one: Plexus Mod Loader's own jars
         * ({@code plexus}) found through one of their classes.
         *
         * @return this builder
         */
        public Builder addCodeSourceOf(Class<?> type, String loader, String modId) {
            ProtectionDomain domain = type.getProtectionDomain();
            CodeSource source = domain == null ? null : domain.getCodeSource();
            if (source != null) {
                pathOf(source.getLocation())
                        .ifPresent(path -> add(path, String.valueOf(path.getFileName()), loader, modId));
            }
            return this;
        }

        /** The index. */
        public ModAttributionIndex build() {
            Map<Path, IndexedFile> built = new LinkedHashMap<>();
            files.forEach((file, pending) -> built.put(
                    file,
                    new IndexedFile(file, pending.installedFile(), pending.loader(), List.copyOf(pending.modIds()))));
            return new ModAttributionIndex(built, hostNested, hostJars);
        }
    }
}
