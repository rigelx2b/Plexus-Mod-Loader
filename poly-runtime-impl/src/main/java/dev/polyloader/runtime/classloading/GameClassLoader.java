package dev.polyloader.runtime.classloading;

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
 * one of this loader's jars so it can link against game classes (ADR-0010).
 */
public final class GameClassLoader extends URLClassLoader {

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

    /** A jar this loader reads class files from directly, so it can also close it (Windows file locks). */
    private record OwnedJar(JarFile file, ProtectionDomain protectionDomain) {}

    /**
     * @param jars game jar first, then mod jars; the first jar containing a class wins
     * @param parent loader that holds PolyLoader and the game libraries
     * @param transformer validated transformation plan executor
     */
    public GameClassLoader(List<Path> jars, ClassLoader parent, ClassTransformExecutor transformer) {
        super("poly-game", toUrls(jars), parent);
        this.transformer = transformer;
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

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                if (!isParentOnly(name) && owningJar(classFilePath(name)) != null) {
                    loaded = findClass(name);
                } else {
                    loaded = getParent().loadClass(name);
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
        byte[] original;
        try (InputStream input = jar.file().getInputStream(jar.file().getEntry(path))) {
            original = input.readAllBytes();
        } catch (IOException e) {
            throw new ClassNotFoundException(
                    "Failed to read " + path + " from " + jar.file().getName(), e);
        }
        byte[] bytes = transformer.transform(name.replace('.', '/'), original);
        definePackageIfAbsent(name);
        return defineClass(name, bytes, 0, bytes.length, jar.protectionDomain());
    }

    @Override
    public void close() throws IOException {
        jars.forEach(GameClassLoader::closeQuietly);
        super.close();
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

    private static boolean isParentOnly(String className) {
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
}
