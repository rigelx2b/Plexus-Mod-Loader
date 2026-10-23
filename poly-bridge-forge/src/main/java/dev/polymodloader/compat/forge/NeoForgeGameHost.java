package dev.polymodloader.compat.forge;

import dev.polymodloader.api.runtime.GameSide;
import dev.polymodloader.compat.bridge.BridgeClassTransformer;
import dev.polymodloader.compat.bridge.GameClassBytes;
import dev.polymodloader.compat.bridge.GameHost;
import dev.polymodloader.compat.bridge.GameModuleLayers;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.module.Configuration;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReader;
import java.lang.module.ModuleReference;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.JarFile;

/**
 * NeoForge on Poly Mod Loader (ADR-0026): prepares NeoForge's files ({@link NeoForgeInstallation}), defines the layer
 * of NeoForge's loader libraries in the game class loader with Poly Mod Loader's host ({@code neoforge-host.jar}) and
 * the checked patch of {@code FMLLoader} ({@link NeoForgeLoaderPatch}), and runs FML's own startup there ({@code
 * PolyFml.start}). The game class loader defines the game layer FML computes; FML sees exactly the NeoForge mods Poly
 * Mod Loader found.
 *
 * <p>Not yet: NeoForge mods together with Fabric mods (one Mixin; ADR-0026 5), other loaders' mods in FML's mod list.
 *
 * <p>Thread: created and used by the launching thread only.
 */
final class NeoForgeGameHost implements GameHost {

    private static final String HOST_JAR = "/META-INF/polymodloader/neoforge-host.jar";
    private static final String HOST_CLASS = "dev.polymodloader.compat.forge.fml.PolyFml";
    private static final String MIXIN_BOOTSTRAP = "org/spongepowered/asm/launch/MixinBootstrap.class";

    private final GameHost.Request request;
    private final NeoForgeInstallation.Prepared files;
    private final List<Path> modules;
    private final List<Path> onClassPath;
    private final Path hostJar;
    private final List<Path> modJars;
    private NeoForgeLaunch launch;

    private NeoForgeGameHost(
            GameHost.Request request,
            NeoForgeInstallation.Prepared files,
            List<Path> modules,
            List<Path> onClassPath,
            Path hostJar,
            List<Path> modJars) {
        this.request = request;
        this.files = files;
        this.modules = List.copyOf(modules);
        this.onClassPath = List.copyOf(onClassPath);
        this.hostJar = hostJar;
        this.modJars = List.copyOf(modJars);
    }

    /**
     * Prepares NeoForge's files for {@code request}'s Minecraft version, to run {@code modJars} (the NeoForge mods Poly
     * Mod Loader found).
     *
     * @throws IOException when Poly Mod Loader has no NeoForge release for that version, Fabric mods run in the same
     *     launch, or the files cannot be downloaded, checked or patched
     */
    static NeoForgeGameHost create(GameHost.Request request, List<Path> modJars) throws IOException {
        if (request.sharedMixin()) {
            throw new IOException("NeoForge mods do not run together with Fabric mods yet (ADR-0026), and Fabric mods"
                    + " are in this launch");
        }
        if (request.jdkModuleAccess().isEmpty()) {
            throw new IOException("NeoForge's FML needs java.lang.invoke opened to it, as NeoForge's launcher profile"
                    + " does with --add-opens; that takes Poly Mod Loader's Java agent, and this launch was started"
                    + " without it");
        }
        NeoForgeInstallation.Release release = NeoForgeInstallation.release(request.gameVersion())
                .orElseThrow(() -> new IOException(
                        "Poly Mod Loader has no NeoForge release for Minecraft " + request.gameVersion()));
        NeoForgeInstallation.Prepared files = NeoForgeInstallation.prepare(
                release,
                request.cacheDirectory().resolve("neoforge"),
                request.side(),
                request.vanillaGameJar(),
                ForgeInstallation.httpDownloader(),
                request.log());
        List<Path> modules = new ArrayList<>();
        List<Path> onClassPath = new ArrayList<>();
        ClassLoader classPath = NeoForgeGameHost.class.getClassLoader();
        for (Path library : files.libraries()) {
            try (JarFile jar = new JarFile(library.toFile())) {
                // FML's Mixin service is found by class name from Mixin's own class loader, so Mixin is a module
                // next to FML although Poly Mod Loader's class path has the same release.
                if (jar.getEntry(MIXIN_BOOTSTRAP) == null && onClassPath(jar, classPath)) {
                    onClassPath.add(library);
                } else {
                    modules.add(library);
                }
            }
        }
        return new NeoForgeGameHost(request, files, modules, onClassPath, extractHostJar(files.directory()), modJars);
    }

    @Override
    public String name() {
        return "NeoForge " + files.release().neoForgeVersion();
    }

    @Override
    public Path gameJar() {
        return files.patchedGame();
    }

    /**
     * None: FML finds the patched game and NeoForge's {@code universal.jar} in its library folder, and would take a copy
     * the game class loader shows as a development setup.
     */
    @Override
    public List<Path> resourceJars() {
        return List.of();
    }

    @Override
    public void prepare(GameModuleLayers layers, GameClassBytes classes) throws Exception {
        AtomicReference<NeoForgeLoaderPatch.Result> patch = new AtomicReference<>();
        ModuleLayer libraryLayer;
        try (URLClassLoader hierarchyJars =
                new URLClassLoader(urls(modules), NeoForgeGameHost.class.getClassLoader())) {
            ClassHierarchyResolver hierarchy = ClassHierarchyResolver.ofResourceParsing(hierarchyJars)
                    .orElse(ClassHierarchyResolver.defaultResolver());
            libraryLayer = defineLibraryLayer(layers, hierarchy, patch);
            openJdk(libraryLayer.modules());
            Module host = libraryLayer.modules().stream()
                    .filter(module -> module.getPackages().contains("dev.polymodloader.compat.forge.fml"))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("neoforge-host.jar is not in the library layer"));
            request.log()
                    .accept(name() + ": " + libraryLayer.modules().size() + " library module(s), " + onClassPath.size()
                            + " librar(y/ies) shared with the game");
            Class<?> fml = Class.forName(host, HOST_CLASS);
            if (fml == null) {
                throw new IllegalStateException("neoforge-host.jar has no " + HOST_CLASS);
            }
            ClassLoader gameClassLoader = host.getClassLoader();
            List<String> arguments = new ArrayList<>(request.gameArguments());
            arguments.addAll(files.gameArguments());
            try {
                launch = (NeoForgeLaunch) fml.getMethod("start", NeoForgeLaunch.Request.class)
                        .invoke(
                                null,
                                new NeoForgeLaunch.Request(
                                        request.side() == GameSide.CLIENT ? "CLIENT" : "DEDICATED_SERVER",
                                        request.side() != GameSide.CLIENT,
                                        request.gameDirectory(),
                                        arguments,
                                        files.libraryDirectory(),
                                        Set.of(request.vanillaGameJar().toAbsolutePath()),
                                        modJars,
                                        libraryLayer,
                                        layers,
                                        classes,
                                        gameClassLoader,
                                        this::openJdk,
                                        request.log()));
            } catch (InvocationTargetException e) {
                NeoForgeLoaderPatch.Result result = patch.get();
                if (result != null && !result.complete()) {
                    throw new IllegalStateException(
                            "POLY-COMPAT-215 FML's FMLLoader is not the code Poly Mod Loader checked (" + name()
                                    + "); missing: " + result.missing(),
                            e.getCause());
                }
                if (e.getCause() instanceof Exception cause) {
                    throw cause;
                }
                throw e;
            }
        }
    }

    /**
     * NeoForge's loader libraries (those Poly Mod Loader's class path does not have) and the host as modules of the
     * game class loader, defined as they are except {@code FMLLoader} ({@link NeoForgeLoaderPatch}). NeoForge runs these
     * libraries from the class path, so each is an automatic module here ({@link #automatic}), and every module reads
     * Poly Mod Loader's class path, where the libraries it shares with Minecraft are.
     */
    private ModuleLayer defineLibraryLayer(
            GameModuleLayers layers,
            ClassHierarchyResolver hierarchy,
            AtomicReference<NeoForgeLoaderPatch.Result> patch) {
        List<Path> jars = new ArrayList<>(modules);
        jars.add(hostJar);
        Map<String, ModuleReference> references = new HashMap<>();
        for (ModuleReference reference :
                ModuleFinder.of(jars.toArray(Path[]::new)).findAll()) {
            references.put(reference.descriptor().name(), reference);
        }
        Map<String, ModuleReference> rewritten = new HashMap<>();
        for (Map.Entry<String, ModuleReference> entry : references.entrySet()) {
            ModuleReference reference = automatic(entry.getValue());
            rewritten.put(entry.getKey(), NeoForgeLoaderPatch.patching(reference, hierarchy, result -> {
                patch.set(result);
                if (result.complete()) {
                    request.log().accept("FML's FMLLoader: " + result.changed() + " (ADR-0026)");
                } else {
                    request.log()
                            .accept("POLY-COMPAT-215 FML's FMLLoader is not the code Poly Mod Loader checked (" + name()
                                    + "); missing: " + result.missing());
                }
            }));
        }
        ModuleFinder finder = new ModuleFinder() {
            @Override
            public Optional<ModuleReference> find(String name) {
                return Optional.ofNullable(rewritten.get(name));
            }

            @Override
            public Set<ModuleReference> findAll() {
                return Set.copyOf(rewritten.values());
            }
        };
        Configuration configuration =
                ModuleLayer.boot().configuration().resolveAndBind(finder, ModuleFinder.of(), rewritten.keySet());
        ModuleLayer.Controller controller = layers.define(configuration, List.of(ModuleLayer.boot()), false);
        Module classPath = NeoForgeGameHost.class.getClassLoader().getUnnamedModule();
        for (Module module : controller.layer().modules()) {
            controller.addReads(module, classPath);
            controller.addReads(module, module.getClassLoader().getUnnamedModule());
        }
        return controller.layer();
    }

    /**
     * {@code reference} as an automatic module, as a jar on the class path behaves: it reads and exports everything,
     * and its {@code module-info} (if any) no longer requires or uses what is not here, such as ModLauncher's services
     * that Mixin's names. It provides what its {@code module-info} and its {@code META-INF/services} name.
     */
    static ModuleReference automatic(ModuleReference reference) {
        ModuleDescriptor descriptor = reference.descriptor();
        if (descriptor.isAutomatic()) {
            return reference;
        }
        ModuleDescriptor.Builder builder = ModuleDescriptor.newAutomaticModule(descriptor.name());
        descriptor.version().ifPresent(builder::version);
        builder.packages(descriptor.packages());
        Map<String, List<String>> provides = new HashMap<>();
        descriptor
                .provides()
                .forEach(p -> provides.computeIfAbsent(p.service(), s -> new ArrayList<>())
                        .addAll(p.providers()));
        try (ModuleReader reader = reference.open()) {
            for (String name : reader.list().toList()) {
                if (!name.startsWith("META-INF/services/") || name.endsWith("/")) {
                    continue;
                }
                String service = name.substring("META-INF/services/".length());
                Optional<InputStream> input = reader.open(name);
                if (input.isEmpty()) {
                    continue;
                }
                try (InputStream stream = input.get()) {
                    for (String line : new String(stream.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                        String provider = line.replaceFirst("#.*", "").strip();
                        int lastDot = provider.lastIndexOf('.');
                        List<String> providers = provides.computeIfAbsent(service, s -> new ArrayList<>());
                        if (lastDot > 0
                                && descriptor.packages().contains(provider.substring(0, lastDot))
                                && !providers.contains(provider)) {
                            providers.add(provider);
                        }
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read the services of module " + descriptor.name(), e);
        }
        provides.forEach((service, providers) -> {
            if (!providers.isEmpty()) {
                builder.provides(service, providers);
            }
        });
        ModuleDescriptor automatic = builder.build();
        return new ModuleReference(automatic, reference.location().orElse(null)) {
            @Override
            public ModuleReader open() throws IOException {
                return reference.open();
            }
        };
    }

    /** Opens {@code java.base}'s {@code java.lang.invoke} to {@code modules}, as NeoForge's launcher profile does. */
    private void openJdk(Set<Module> modules) {
        request.jdkModuleAccess().orElseThrow().open(Object.class.getModule(), "java.lang.invoke", modules);
    }

    @Override
    public Optional<BridgeClassTransformer> classTransformer() {
        return Optional.ofNullable(launch).map(NeoForgeLaunch::classTransformer);
    }

    @Override
    public void launch() throws Throwable {
        if (launch == null) {
            throw new IllegalStateException("NeoForge was not prepared");
        }
        launch.launch(mainClass(request.launchTarget()));
    }

    /** The game's main class for Poly Mod Loader's launch target, as FML's own entry points call it. */
    static String mainClass(String polyTarget) {
        return switch (polyTarget) {
            case "client" -> "net.minecraft.client.main.Main";
            case "game_test_server" -> "net.minecraft.gametest.Main";
            default -> "net.minecraft.server.Main";
        };
    }

    private static URL[] urls(List<Path> jars) throws IOException {
        URL[] urls = new URL[jars.size()];
        for (int i = 0; i < urls.length; i++) {
            urls[i] = jars.get(i).toUri().toURL();
        }
        return urls;
    }

    /** Whether Poly Mod Loader's class path already has this jar's classes (checked with its first class). */
    private static boolean onClassPath(JarFile jar, ClassLoader classPath) {
        var entries = jar.entries();
        while (entries.hasMoreElements()) {
            String name = entries.nextElement().getName();
            if (name.endsWith(".class") && !name.startsWith("META-INF/") && !name.equals("module-info.class")) {
                return classPath.getResource(name) != null;
            }
        }
        return false;
    }

    /** Copies Poly Mod Loader's {@code neoforge-host.jar} next to NeoForge's files, replacing an older copy. */
    private static Path extractHostJar(Path directory) throws IOException {
        byte[] bytes;
        try (InputStream in = NeoForgeGameHost.class.getResourceAsStream(HOST_JAR)) {
            if (in == null) {
                throw new IOException("Poly Mod Loader's NeoForge bridge has no " + HOST_JAR);
            }
            bytes = in.readAllBytes();
        }
        Path target = directory.resolve("polymodloader-neoforge-host.jar");
        if (Files.isRegularFile(target) && Arrays.equals(Files.readAllBytes(target), bytes)) {
            return target;
        }
        Path partial = directory.resolve("polymodloader-neoforge-host.jar.partial");
        Files.write(partial, bytes);
        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return target;
    }
}
