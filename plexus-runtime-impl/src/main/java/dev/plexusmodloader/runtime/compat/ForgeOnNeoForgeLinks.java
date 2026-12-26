package dev.plexusmodloader.runtime.compat;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.compat.bridge.CompatibilityFinding;
import dev.plexusmodloader.compat.bridge.GameHost;
import dev.plexusmodloader.compat.bridge.HostClassCopies;
import dev.plexusmodloader.compat.bridge.HostedLaunch;
import dev.plexusmodloader.compat.bridge.ModLoaderBridge;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * Forge on NeoForge (ADR-0051): whether the MinecraftForge mods handed to the NeoForge host link against the game it
 * runs, before they run. A Forge mod is compiled against Forge's patched game, and calls members Forge's patches add to
 * Minecraft classes ({@code Entity.canUpdate()} and the like); NeoForge's patched game lacks most of them, and such a
 * call would fail in the middle of a game. Each mod is checked as other loaders' mods are ({@link ModLinkVerifier}):
 * against NeoForge's patched game and the vanilla jar, the host's loader libraries (Forge's API jars among them), the
 * NeoForge mods and the other Forge mods, with members reached through the mod's own subclasses of game classes too
 * ({@link ModLinkVerifier#builtForAnotherPatch}). A mod class that overrides a method NeoForge's patch made {@code final}
 * is found as well ({@link HostPatchCheck#finalOverrides}), and so is a mixin that names what NeoForge's patched game
 * lacks ({@link ForgeOnNeoForgeMixins}), and an override of a Forge extension method that NeoForge's game does not have
 * and so never calls ({@link ForgeOnNeoForgeExtensions}, F-N5).
 *
 * <p>The Forge API jars must be among the jars checked against: otherwise every class that uses Forge's API counts as
 * another loader's code path, and its missing Minecraft members are noted instead of blocking.
 *
 * <p>Thread: the launch thread, once, after the host is created and before it prepares the game.
 */
public final class ForgeOnNeoForgeLinks {

    /** A class only Forge's universal jar has: the jar whose extension interfaces the F-N5 check reads. */
    private static final String FORGE_EXTENSION_PROBE = "net/minecraftforge/common/extensions/IForgeItem.class";

    private ForgeOnNeoForgeLinks() {}

    private static boolean hasEntry(Path jar, String entry) {
        if (jar == null || !Files.isRegularFile(jar)) {
            return false;
        }
        try (JarFile file = new JarFile(jar.toFile())) {
            return file.getEntry(entry) != null;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + jar, e);
        }
    }

    /** Packages of the JDK and of Plexus Mod Loader itself, which {@code platform} has but the game's libraries do not. */
    private static final List<String> NOT_GAME_LIBRARIES =
            List.of("java/", "javax/", "jdk/", "sun/", "com/sun/", "dev/plexusmodloader/");

    /**
     * The class file of {@code internalName} in the game's libraries ({@code platform}, which has them on Plexus Mod
     * Loader's class path), when neither the JDK, Plexus Mod Loader nor the host's loader libraries have it. Never
     * defines a class.
     */
    private static Optional<byte[]> gameLibraryClass(
            ClassLoader platform, String internalName, GameClassFiles loaderLibraries) {
        if (NOT_GAME_LIBRARIES.stream().anyMatch(internalName::startsWith)
                || loaderLibraries.read(internalName).isPresent()) {
            return Optional.empty();
        }
        String name = internalName + ".class";
        try (InputStream input = platform.getResourceAsStream(name)) {
            return input == null ? Optional.empty() : Optional.of(input.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + name + " from the game's libraries", e);
        }
    }

    /** Class files from jars, first jar first. Never defines a class. */
    private static final class GameClassFiles implements AutoCloseable {

        private final List<JarFile> jars = new ArrayList<>();

        GameClassFiles(List<Path> paths) throws IOException {
            try {
                for (Path path : paths) {
                    if (path != null && Files.isRegularFile(path)) {
                        jars.add(new JarFile(path.toFile()));
                    }
                }
            } catch (IOException e) {
                close();
                throw e;
            }
        }

        Optional<byte[]> read(String internalName) {
            String name = internalName + ".class";
            for (JarFile jar : jars) {
                ZipEntry entry = jar.getEntry(name);
                if (entry != null) {
                    try (InputStream input = jar.getInputStream(entry)) {
                        return Optional.of(input.readAllBytes());
                    } catch (IOException e) {
                        throw new UncheckedIOException("Failed to read " + name + " from " + jar.getName(), e);
                    }
                }
            }
            return Optional.empty();
        }

        @Override
        public void close() {
            for (JarFile jar : jars) {
                try {
                    jar.close();
                } catch (IOException e) {
                    // Read-only jars opened for this check; nothing was written to them.
                }
            }
        }
    }

    /**
     * What keeps each of {@code forgeMods} from running on {@code host}, by jar, in the order given; jars that link are
     * absent.
     *
     * @param hosted the host's launch, for the final override check
     * @param vanillaGameJar the vanilla game jar, for classes the host's jars do not hold
     * @param otherJars the NeoForge mods the host runs
     * @param forgeBridge the MinecraftForge bridge, whose runtime packages the check uses
     * @param platform the class loader with the JDK, the game's libraries and Plexus Mod Loader's own classes
     * @throws java.io.UncheckedIOException when a jar cannot be read
     */
    public static Map<Path, List<String>> check(
            GameHost host,
            HostedLaunch hosted,
            Path vanillaGameJar,
            GameSide side,
            List<Path> forgeMods,
            List<Path> otherJars,
            ModLoaderBridge forgeBridge,
            ClassLoader platform) {
        return check(host, hosted, vanillaGameJar, side, forgeMods, otherJars, forgeBridge, platform, warning -> {});
    }

    /**
     * As {@link #check(GameHost, HostedLaunch, Path, GameSide, List, List, ModLoaderBridge, ClassLoader)}, with what is
     * skipped but not a reason to leave a mod out (an access transformer line naming something the game does not have,
     * ADR-0051 51; a Mixin configuration with a plugin, ADR-0051 68) passed to {@code warnings}, one line each.
     *
     * @throws java.io.UncheckedIOException when a jar cannot be read
     */
    public static Map<Path, List<String>> check(
            GameHost host,
            HostedLaunch hosted,
            Path vanillaGameJar,
            GameSide side,
            List<Path> forgeMods,
            List<Path> otherJars,
            ModLoaderBridge forgeBridge,
            ClassLoader platform,
            java.util.function.Consumer<String> warnings) {
        List<Path> gameJars = new ArrayList<>();
        gameJars.add(host.gameJar());
        gameJars.addAll(host.classBytesJars());
        gameJars.addAll(host.resourceJars());
        gameJars.add(vanillaGameJar);
        gameJars = gameJars.stream().distinct().toList();
        List<Path> installed = new ArrayList<>(host.loaderJars());
        installed.addAll(otherJars);
        installed.addAll(forgeMods);
        Map<Path, List<String>> reasons = new LinkedHashMap<>();
        try (ModLinkVerifier verifier = new ModLinkVerifier(gameJars, platform, side)) {
            verifier.hostLoaderJars(host.loaderJars());
            verifier.builtForAnotherPatch(
                    "added by MinecraftForge patches absent from NeoForge, or the mod was built for another Minecraft version");
            // ADR-0051 50: calls the host rewrites to NeoForge's member of the same effect.
            verifier.answeredByHost(dev.plexusmodloader.compat.bridge.ForgePatchMembers.MEMBERS);
            // ADR-0051 72: the Forge mods' classes as the host defines them (Forge's fluid classes renamed).
            verifier.classBytesAsLoaded(host.forgeModClassBytes());
            // ADR-0051 91: the interfaces the Forge mods' mixins add to game classes.
            List<dev.plexusmodloader.compat.bridge.BridgedInterfaceInjection> supertypes = new ArrayList<>();
            for (Path jar : forgeMods) {
                try {
                    supertypes.addAll(ForgeOnNeoForgeMixins.supertypes(jar, side));
                } catch (IOException e) {
                    throw new UncheckedIOException("Failed to read " + jar, e);
                }
            }
            verifier.injectInterfaces(supertypes);
            for (Path jar : forgeMods) {
                List<Path> others =
                        installed.stream().filter(other -> !other.equals(jar)).toList();
                for (CompatibilityFinding finding : verifier.verify(jar, others, forgeBridge, List.of())) {
                    if (finding.blocking()) {
                        reasons.computeIfAbsent(jar, key -> new ArrayList<>()).add(finding.detail());
                    }
                }
            }
        }
        List<Path> patched = new ArrayList<>();
        patched.add(host.gameJar());
        patched.addAll(host.classBytesJars());
        patched.addAll(host.resourceJars());
        HostPatchCheck.finalOverrides(hosted, patched.stream().distinct().toList(), platform, forgeMods)
                .forEach((jar, lines) ->
                        reasons.computeIfAbsent(jar, key -> new ArrayList<>()).addAll(lines));
        // A mixin may target NeoForge's own classes or another mod's, as well as the game's; the loader libraries
        // (Forge's API jars among them) are outside FML's game layer, where its Mixin transforms, so only supertypes.
        // Forge's extension interfaces (F-N5), from Forge's universal jar among the loader libraries.
        List<ForgeOnNeoForgeExtensions.Extension> extensions = new ArrayList<>();
        for (Path library : host.loaderJars()) {
            if (hasEntry(library, FORGE_EXTENSION_PROBE)) {
                try {
                    extensions.addAll(ForgeOnNeoForgeExtensions.extensions(library));
                } catch (IOException e) {
                    throw new UncheckedIOException("Failed to read Forge's extension interfaces from " + library, e);
                }
            }
        }
        List<Path> mixinTargets = new ArrayList<>(patched);
        mixinTargets.add(vanillaGameJar);
        mixinTargets.addAll(otherJars);
        mixinTargets.addAll(forgeMods);
        // ADR-0051 30: the plain libraries each jar nests, for the jar-in-jar clash check.
        Map<Path, List<ForgeOnNeoForgeJarInJar.Nested>> nestedBy = new LinkedHashMap<>();
        for (Path jar : java.util.stream.Stream.concat(otherJars.stream(), forgeMods.stream())
                .distinct()
                .toList()) {
            try (JarFile file = new JarFile(jar.toFile())) {
                nestedBy.put(jar, ForgeOnNeoForgeJarInJar.nested(file));
            } catch (IOException e) {
                // A jar whose metadata cannot be read: the scope check names it for a Forge mod, and FML for its own.
                nestedBy.put(jar, List.of());
            }
        }
        // ADR-0051 35: classes in packages the host's own loader jars define, which FML gets hidden when they match.
        Set<String> hostPackages = HostClassCopies.packages(host.loaderJars());
        try (GameClassFiles classes =
                        new GameClassFiles(mixinTargets.stream().distinct().toList());
                GameClassFiles libraries = new GameClassFiles(host.loaderJars());
                GameClassFiles game = new GameClassFiles(gameJars)) {
            for (Path jar : forgeMods) {
                Map<Path, List<ForgeOnNeoForgeJarInJar.Nested>> others = new LinkedHashMap<>(nestedBy);
                others.remove(jar);
                List<String> clashes;
                try (JarFile file = new JarFile(jar.toFile())) {
                    clashes = ForgeOnNeoForgeJarInJar.clashes(file, others, name -> {
                        String internal = name.substring(0, name.length() - ".class".length());
                        return libraries.read(internal).isPresent()
                                || game.read(internal).isPresent()
                                || platform.getResource(name) != null;
                    });
                    Optional<String> mixinExtras = ForgeOnNeoForgeJarInJar.mixinExtras(file, patched);
                    if (mixinExtras.isPresent()) {
                        clashes = new ArrayList<>(clashes);
                        clashes.add(mixinExtras.get());
                    }
                }
                if (!clashes.isEmpty()) {
                    reasons.computeIfAbsent(jar, key -> new ArrayList<>())
                            .add(clashes.size() + " nested librar(ies) that do not fit next to " + hosted.hostName()
                                    + "'s: " + String.join("; ", clashes));
                }
                List<String> copies =
                        HostClassCopies.of(jar, hostPackages, libraries::read).mismatches();
                if (!copies.isEmpty()) {
                    reasons.computeIfAbsent(jar, key -> new ArrayList<>())
                            .add(copies.size() + " class(es) in packages " + hosted.hostName()
                                    + "'s own jars define, which differ from " + hosted.hostName() + "'s: "
                                    + String.join("; ", copies));
                }
                // ADR-0051 47: a mixin into a class of the game's libraries (authlib, Brigadier) is checked against
                // that
                // class too. MinecraftForge's Mixin does not change those classes and the mixin then does nothing, as
                // forgeLibraryMixin shows; it is not a reason to leave the mod out, only a mixin that does not fit is.
                List<String> unfit = ForgeOnNeoForgeMixins.unfit(
                        jar,
                        side,
                        name -> classes.read(name).or(() -> gameLibraryClass(platform, name, libraries)),
                        libraries::read,
                        host.foreignMixinRetargets(),
                        // ADR-0051 68: a configuration with a plugin is skipped, not a reason.
                        skipped -> warnings.accept(jar.getFileName() + ": " + skipped + " (ADR-0051 68)"));
                if (!unfit.isEmpty()) {
                    reasons.computeIfAbsent(jar, key -> new ArrayList<>())
                            .add(unfit.size() + " mixin part(s) that do not fit " + hosted.hostName()
                                    + "'s patched game: " + String.join("; ", unfit));
                }
                // FML's access transformers apply to the same classes as its Mixin.
                ForgeOnNeoForgeAccessTransformers.Lines atLines =
                        ForgeOnNeoForgeAccessTransformers.lines(jar, side, classes::read, libraries::read);
                List<String> lines = atLines.unfit();
                if (!lines.isEmpty()) {
                    reasons.computeIfAbsent(jar, key -> new ArrayList<>())
                            .add(lines.size() + " access transformer line(s) that do not fit " + hosted.hostName()
                                    + "'s patched game: " + String.join("; ", lines));
                }
                // ADR-0051 51: lines naming what the game does not have are skipped; each is reported once.
                for (String skipped : atLines.skipped()) {
                    warnings.accept(jar.getFileName() + ": " + skipped + "; skipped, as MinecraftForge's and "
                            + hosted.hostName() + "'s engines apply such a line to nothing (ADR-0051 51)");
                }
                List<ForgeOnNeoForgeExtensions.Unfit> overrides = ForgeOnNeoForgeExtensions.unfit(
                        jar,
                        extensions,
                        name -> classes.read(name)
                                // A mod class may extend one of Forge's API classes (ForgeFlowingFluid and the like).
                                .or(() -> libraries.read(name)));
                if (!overrides.isEmpty()) {
                    reasons.computeIfAbsent(jar, key -> new ArrayList<>())
                            .add(overrides.size() + " override(s) of Forge extension methods that " + hosted.hostName()
                                    + "'s game does not call: "
                                    + String.join(
                                            "; ",
                                            overrides.stream()
                                                    .map(ForgeOnNeoForgeExtensions.Unfit::toString)
                                                    .toList()));
                }
                // ADR-0051 72: a fluid type overriding what only Forge's FluidType has is never called once renamed.
                List<String> fluidOverrides = ForgeOnNeoForgeFluids.unfitOverrides(
                        jar,
                        host.forgeModClassBytes(),
                        name -> libraries.read(name).or(() -> game.read(name)));
                if (!fluidOverrides.isEmpty()) {
                    reasons.computeIfAbsent(jar, key -> new ArrayList<>())
                            .add(fluidOverrides.size() + " override(s) of Forge FluidType methods that "
                                    + hosted.hostName() + "'s FluidType does not have, so its game never calls them: "
                                    + String.join("; ", fluidOverrides));
                }
                // ADR-0051 53: a client whose host cannot construct Forge mods where MinecraftForge does leaves out the
                // mods whose construction reads the Minecraft that NeoForge has not made yet; a host that can
                // constructs them there instead (ADR-0051 54, ForgeOnNeoForgeConstruction.late).
                if (!host.constructsForgeModsLate()) {
                    ForgeOnNeoForgeConstruction.reason(jar, side, hosted.hostName())
                            .ifPresent(reason -> reasons.computeIfAbsent(jar, key -> new ArrayList<>())
                                    .add(reason));
                } else {
                    // ADR-0051 57: a mod constructed late adds its listeners after the new registry events passed.
                    ForgeOnNeoForgeConstruction.lateAfterNewRegistries(jar, side, hosted.hostName())
                            .ifPresent(reason -> reasons.computeIfAbsent(jar, key -> new ArrayList<>())
                                    .add(reason));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "Failed to check the mixins and access transformers of Forge mods against NeoForge's game", e);
        }
        Map<Path, List<String>> ordered = new LinkedHashMap<>();
        for (Path jar : forgeMods) {
            List<String> lines = reasons.get(jar);
            if (lines != null) {
                ordered.put(jar, List.copyOf(lines));
            }
        }
        return ordered;
    }
}
