package dev.polyloader.runtime.classloading;

import dev.polyloader.compat.bridge.BridgeClassTransformer;
import dev.polyloader.compat.bridge.GameClassBytes;
import dev.polyloader.internal.transform.engine.ClassTransformExecutor;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.security.CodeSigner;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.jar.JarFile;

/**
 * Loads the game jar and mod jars, running every class through the {@link ClassTransformExecutor}
 * before it is defined (ADR-0003).
 *
 * <p>Delegation: classes found in this loader's jars are defined here (child-first) so they can be
 * transformed. PolyLoader's own packages and Java platform packages always come from the parent, so mods
 * and PolyLoader share one copy of the PolyLoader API. Libraries (LWJGL, log4j, gson, …) are not in this loader's
 * jars and therefore also come from the parent; they are never transformed. The one exception to
 * the parent-only PolyLoader packages is the version game layer ({@value #GAME_LAYER_PREFIX}): its jar is
 * one of this loader's jars so it can link against game classes (ADR-0010). Libraries a bridge shares with its
 * mods (Mixin, MixinExtras) also always come from the parent, even when a mod jar carries a copy.
 *
 * <p>Bridge transformers ({@link BridgeClassTransformer}, such as Fabric's Mixin, ADR-0020) run after PolyLoader's
 * transformer on every class this loader defines, in installation order, and may create classes no jar holds.
 */
public final class GameClassLoader extends URLClassLoader implements GameClassBytes {

    static {
        registerAsParallelCapable();
    }

    private static final List<String> PARENT_ONLY_PREFIXES = List.of(
            "java.",
            "javax.",
            "jdk.",
            "sun.",
            "com.sun.",
            "dev.polyloader.api.",
            "dev.polyloader.bootstrap.",
            "dev.polyloader.game.",
            "dev.polyloader.internal.",
            "dev.polyloader.runtime.");

    /** Package prefix of version game layers, which this loader defines itself. */
    public static final String GAME_LAYER_PREFIX = "dev.polyloader.game.layer.";

    private final ClassTransformExecutor transformer;
    private final List<OwnedJar> jars;
    private final List<String> sharedLibraryPrefixes;
    private final List<BridgeClassTransformer> bridgeTransformers = new CopyOnWriteArrayList<>();
    private final java.util.function.Consumer<String> skippedRedirects;

    /** A jar this loader reads class files from directly, so it can also close it (Windows file locks). */
    private record OwnedJar(JarFile file, ProtectionDomain protectionDomain) {}

    /**
     * @param jars game jar first, then mod jars; the first jar containing a class wins
     * @param parent loader that holds PolyLoader and the game libraries
     * @param transformer validated transformation plan executor
     */
    public GameClassLoader(List<Path> jars, ClassLoader parent, ClassTransformExecutor transformer) {
        this(jars, parent, transformer, List.of(), message -> {});
    }

    /**
     * @param jars game jar first, then mod jars; the first jar containing a class wins
     * @param parent loader that holds PolyLoader and the game libraries
     * @param transformer validated transformation plan executor
     * @param sharedLibraryPrefixes package prefixes ({@code com.llamalad7.mixinextras.}) always taken from {@code
     *     parent}, from {@link dev.polyloader.compat.bridge.ModLoaderBridge#sharedLibraryPackages()}
     * @param skippedRedirects receives a warning for each call redirect a bridge transformer made impossible in a class
     */
    public GameClassLoader(
            List<Path> jars,
            ClassLoader parent,
            ClassTransformExecutor transformer,
            List<String> sharedLibraryPrefixes,
            java.util.function.Consumer<String> skippedRedirects) {
        super("poly-game", toUrls(jars), parent);
        this.transformer = transformer;
        this.sharedLibraryPrefixes = List.copyOf(sharedLibraryPrefixes);
        this.skippedRedirects = skippedRedirects;
        List<OwnedJar> owned = new ArrayList<>();
        try {
            for (Path jar : jars) {
                CodeSource codeSource = new CodeSource(jar.toUri().toURL(), (CodeSigner[]) null);
                owned.add(new OwnedJar(new JarFile(jar.toFile()), new ProtectionDomain(codeSource, null, this, null)));
            }
        } catch (IOException e) {
            owned.forEach(GameClassLoader::closeQuietly);
            throw new UncheckedIOException("Failed to open game or mod jar", e);
        }
        this.jars = List.copyOf(owned);
    }

    /**
     * Adds a bridge's transformation stage. It applies to classes defined from now on, so bridges install theirs
     * before any game or mod class is loaded.
     */
    public void installBridgeTransformer(BridgeClassTransformer bridgeTransformer) {
        bridgeTransformers.add(bridgeTransformer);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                if (!isParentOnly(name) && owningJar(classFilePath(name)) != null) {
                    loaded = findClass(name);
                } else {
                    loaded = generated(name);
                    if (loaded == null) {
                        loaded = getParent().loadClass(name);
                    }
                }
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        String path = classFilePath(name);
        OwnedJar jar = isParentOnly(name) ? null : owningJar(path);
        if (jar == null) {
            throw new ClassNotFoundException(name);
        }
        String internalName = name.replace('.', '/');
        byte[] bytes;
        if (bridgeTransformers.isEmpty()) {
            bytes = transformer.transform(internalName, read(jar, path));
        } else {
            // PolyLoader's call redirects come after the bridge's stage, so that its injections at those calls find
            // them (ADR-0020).
            bytes = transformer.transformLate(
                    internalName,
                    bridgeTransform(name, transformer.transformEarly(internalName, read(jar, path))),
                    skippedRedirects);
        }
        // A bridge transformer may have loaded this very class while reading it (Mixin initialisation).
        Class<?> already = findLoadedClass(name);
        if (already != null) {
            return already;
        }
        definePackageIfAbsent(name);
        return defineClass(name, bytes, 0, bytes.length, jar.protectionDomain());
    }

    /** A class a bridge transformer creates for a name no jar holds, defined here; {@code null} if none does. */
    private Class<?> generated(String name) {
        if (bridgeTransformers.isEmpty() || isPlatformOrPolyLoader(name)) {
            return null;
        }
        for (BridgeClassTransformer bridgeTransformer : bridgeTransformers) {
            byte[] bytes = bridgeTransformer.generate(name);
            if (bytes != null) {
                definePackageIfAbsent(name);
                return defineClass(name, bytes, 0, bytes.length);
            }
        }
        return null;
    }

    private byte[] bridgeTransform(String name, byte[] bytes) {
        byte[] result = bytes;
        for (BridgeClassTransformer bridgeTransformer : bridgeTransformers) {
            try {
                result = bridgeTransformer.transform(name, result);
            } catch (VirtualMachineError e) {
                throw e;
            } catch (RuntimeException | Error e) {
                // Mixin reports failures as Error (MixinTransformerError); Fabric's Knot wraps every one the same way.
                throw new BridgeTransformException(
                        "POLY-COMPAT-133 " + bridgeTransformer.name() + " could not transform " + name + ": "
                                + e.getMessage(),
                        e);
            }
        }
        return result;
    }

    @Override
    public Optional<byte[]> classBytes(String className) {
        String name = className.replace('/', '.');
        String path = classFilePath(name);
        OwnedJar jar = isParentOnly(name) ? null : owningJar(path);
        if (jar != null) {
            try {
                return Optional.of(transformer.inspect(name.replace('.', '/'), read(jar, path)));
            } catch (ClassNotFoundException e) {
                throw new UncheckedIOException(new IOException(e.getMessage(), e.getCause()));
            }
        }
        try (InputStream input = getParent().getResourceAsStream(path)) {
            return input == null ? Optional.empty() : Optional.of(input.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + path + " from PolyLoader's class path", e);
        }
    }

    @Override
    public boolean isDefined(String className) {
        return findLoadedClass(className.replace('/', '.')) != null;
    }

    @Override
    public void close() throws IOException {
        jars.forEach(GameClassLoader::closeQuietly);
        super.close();
    }

    private static byte[] read(OwnedJar jar, String path) throws ClassNotFoundException {
        try (InputStream input = jar.file().getInputStream(jar.file().getEntry(path))) {
            return input.readAllBytes();
        } catch (IOException e) {
            throw new ClassNotFoundException(
                    "Failed to read " + path + " from " + jar.file().getName(), e);
        }
    }

    private OwnedJar owningJar(String path) {
        for (OwnedJar jar : jars) {
            if (jar.file().getEntry(path) != null) {
                return jar;
            }
        }
        return null;
    }

    private void definePackageIfAbsent(String className) {
        int lastDot = className.lastIndexOf('.');
        if (lastDot < 0) {
            return;
        }
        String packageName = className.substring(0, lastDot);
        if (getDefinedPackage(packageName) == null) {
            try {
                definePackage(packageName, null, null, null, null, null, null, null);
            } catch (IllegalArgumentException alreadyDefinedConcurrently) {
                // Another thread defined it between the check and the call; that is fine.
            }
        }
    }

    private static void closeQuietly(OwnedJar jar) {
        try {
            jar.file().close();
        } catch (IOException ignored) {
            // Closing is best effort; the loader is being discarded either way.
        }
    }

    private boolean isParentOnly(String className) {
        if (isPlatformOrPolyLoader(className)) {
            return true;
        }
        for (String prefix : sharedLibraryPrefixes) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPlatformOrPolyLoader(String className) {
        if (className.startsWith(GAME_LAYER_PREFIX)) {
            return false;
        }
        for (String prefix : PARENT_ONLY_PREFIXES) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static String classFilePath(String className) {
        return className.replace('.', '/') + ".class";
    }

    private static URL[] toUrls(List<Path> jars) {
        return jars.stream()
                .map(jar -> {
                    try {
                        return jar.toUri().toURL();
                    } catch (MalformedURLException e) {
                        throw new UncheckedIOException(e);
                    }
                })
                .toArray(URL[]::new);
    }

    /**
     * A bridge transformer failed on a class ({@code POLY-COMPAT-133}). The message names the transformer and the
     * class; the cause is the transformer's own error, which for Mixin names the mixin and its mod.
     */
    public static final class BridgeTransformException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        BridgeTransformException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
