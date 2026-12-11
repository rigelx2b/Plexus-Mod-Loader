package dev.plexusmodloader.compat.forge.fml;

import cpw.mods.jarhandling.SecureJar;
import dev.plexusmodloader.compat.bridge.HostClassCopies;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.module.ModuleDescriptor;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSigner;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.stream.Stream;

/**
 * Forge on NeoForge (ADR-0051): a Forge mod's jar as Forge's {@link SecureJar}, for Forge's own classes that read it.
 * Forge's implementation of it ({@code SecureJar.from}) opens the jar through securemodules' {@code union:} file
 * system, which it looks up among the JVM's installed file system providers; on NeoForge, securemodules is a loader
 * library and not one of them, so the host reads the jar through the JDK's zip file system instead.
 *
 * <p>It answers what Forge's {@code FMLModContainer} and Forge's mod file classes ({@code ModFile}, {@code
 * ModFileInfo}, ADR-0051 38) read: the manifest, the jar's path, its name, a path inside it and its root. It has no
 * signature data: {@link #getManifestSigners()} answers {@code null}, as Forge's does for an unsigned jar, and Forge's
 * verification methods throw {@link UnsupportedOperationException} naming the method, rather than answer with a
 * made-up value. Classes in {@code hiddenPackages}, packages of NeoForge's own jars that the mod carries copies of and
 * that FML does not get (ADR-0051 35), are left out of {@link #classes()}, the classes Forge's scan reads.
 *
 * <p>Thread: safe; the manifest and the zip file system are opened once, on first use, and stay open while the game
 * runs, as Forge keeps its mod jars open.
 */
final class ForgeModJar implements SecureJar, SecureJar.ModuleDataProvider {

    private final Path jar;
    private final Set<String> hiddenPackages;
    private volatile String name;
    private Manifest manifest;
    private FileSystem files;

    /**
     * The jar at {@code jar} whose classes in {@code hiddenPackages} (internal names, {@code a/b}) are left out of
     * {@link #classes()}; until its name is set ({@link #name(String)}), it is named by its file name.
     */
    ForgeModJar(Path jar, Set<String> hiddenPackages) {
        this.jar = jar;
        this.hiddenPackages = Set.copyOf(hiddenPackages);
    }

    /** Sets the jar's name: the name of the module FML defined for its file. */
    void name(String moduleName) {
        this.name = moduleName;
    }

    /**
     * The class files of the jar, outside {@code META-INF/} and the hidden packages, for Forge's scan of it.
     *
     * @throws UncheckedIOException when the jar cannot be read
     */
    Stream<Path> classes() {
        Path root = getRootPath();
        try (Stream<Path> walk = Files.walk(root)) {
            return walk
                    .filter(path -> path.toString().endsWith(".class"))
                    .filter(path -> {
                        String entry = root.relativize(path).toString();
                        return !entry.startsWith("META-INF/") && !HostClassCopies.inPackages(entry, hiddenPackages);
                    })
                    .toList()
                    .stream();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read the Forge mod " + jar, e);
        }
    }

    @Override
    public ModuleDataProvider moduleDataProvider() {
        return this;
    }

    @Override
    public synchronized Manifest getManifest() {
        if (manifest == null) {
            try (JarFile file = new JarFile(jar.toFile())) {
                Manifest read = file.getManifest();
                manifest = read != null ? read : new Manifest();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return manifest;
    }

    @Override
    public Path getPrimaryPath() {
        return jar;
    }

    @Override
    public String name() {
        String current = name;
        return current != null ? current : jar.getFileName().toString();
    }

    @Override
    public CodeSigner[] getManifestSigners() {
        return null;
    }

    @Override
    public Status verifyPath(Path path) {
        throw unsupported("verifyPath");
    }

    @Override
    public Status getFileStatus(String entry) {
        throw unsupported("getFileStatus");
    }

    @Override
    public Attributes getTrustedManifestEntries(String entry) {
        throw unsupported("getTrustedManifestEntries");
    }

    @Override
    public boolean hasSecurityData() {
        return false;
    }

    @Override
    public Set<String> getPackages() {
        throw unsupported("getPackages");
    }

    @Override
    public List<Provider> getProviders() {
        throw unsupported("getProviders");
    }

    /**
     * The path {@code first} and {@code rest} name inside the jar, from its root, as Forge's {@code
     * ModFile.findResource} asks for it; it need not exist.
     *
     * @throws UncheckedIOException when the jar cannot be opened
     */
    @Override
    public Path getPath(String first, String... rest) {
        Path path = getRootPath().resolve(first);
        for (String part : rest) {
            path = path.resolve(part);
        }
        return path;
    }

    /**
     * The root of the jar's zip file system.
     *
     * @throws UncheckedIOException when the jar cannot be opened
     */
    @Override
    public synchronized Path getRootPath() {
        if (files == null) {
            try {
                files = FileSystems.newFileSystem(jar);
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to open the Forge mod " + jar, e);
            }
        }
        return files.getPath("/");
    }

    @Override
    public ModuleDescriptor descriptor() {
        throw unsupported("descriptor");
    }

    @Override
    public URI uri() {
        return jar.toUri();
    }

    @Override
    public Optional<URI> findFile(String entry) {
        throw unsupported("findFile");
    }

    @Override
    public Optional<InputStream> open(String entry) {
        throw unsupported("open");
    }

    @Override
    public CodeSigner[] verifyAndGetSigners(String entry, byte[] bytes) {
        throw unsupported("verifyAndGetSigners");
    }

    @Override
    public String toString() {
        return jar.getFileName().toString();
    }

    private static UnsupportedOperationException unsupported(String method) {
        return new UnsupportedOperationException(method);
    }
}
