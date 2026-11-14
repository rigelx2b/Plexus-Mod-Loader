package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.compat.bridge.GameHost;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Forge on NeoForge (ADR-0051, F-N2): the jars of Forge's own API that join NeoForge's loader libraries, so that NeoForge's
 * FML constructs a Forge mod with Forge's {@code FMLModContainer} and the mod's Forge classes are Forge's. They come from
 * the Forge release Plexus Mod Loader pins for the game version, downloaded and checked as for a Forge launch ({@link
 * ForgeInstallation#runtimeLibraries}); no Forge code is copied or rewritten. Their packages do not overlap NeoForge's
 * (checked against NeoForge 26.2.0.93's libraries, {@code docs/plans/FORGE_ON_NEOFORGE.md}).
 *
 * <p>Thread: one launch prepares at a time, as {@link ForgeInstallation}.
 */
final class ForgeOnNeoForgeLibraries {

    /**
     * File name prefixes of the jars taken: Forge's event bus 7, its SPI, FML's core and Java language provider, the
     * secure jar handling and unsafe access {@code FMLModContainer} uses.
     */
    static final List<String> PREFIXES =
            List.of("eventbus-", "forgespi-", "fmlcore-", "javafmllanguage-", "securemodules-", "unsafe-");

    private ForgeOnNeoForgeLibraries() {}

    /**
     * What a NeoForge host runs of the Forge mods the runtime handed over ({@link GameHost.Request#forgeModJars()}).
     *
     * @param libraries Forge's API jars for the loader library layer; empty when no Forge mod runs
     * @param kept the Forge mods FML loads
     * @param declined the Forge mods left out, each logged with why ({@code PLEXUS-COMPAT-229}); the runtime reports them
     */
    record Mods(List<Path> libraries, List<Path> kept, List<Path> declined) {
        Mods {
            libraries = List.copyOf(libraries);
            kept = List.copyOf(kept);
            declined = List.copyOf(declined);
        }
    }

    /**
     * Prepares the Forge mods of {@code request} for a NeoForge host: Forge's API jars, and each mod checked against its
     * {@code mods.toml} as MinecraftForge's FML would ({@link ForgeModRequirements}, with the Forge release Plexus Mod
     * Loader pins and the Maven version ranges of {@code mavenArtifact}): its Minecraft and other mods, its language
     * loader and version, and ({@link #languageReasons}) {@code javafml} with an {@code @Mod} class for each of its mods.
     * A mod that fails, or every mod when Forge's jars cannot be prepared or a pair of {@link ForgeEventPairs} does not
     * hold for NeoForge's {@code neoForgeUniversal} and Forge's universal jar ({@link ForgeEventPairCheck}), is declined
     * rather than stopping NeoForge, so that the NeoForge mods still run.
     */
    static Mods mods(GameHost.Request request, Path mavenArtifact, Path neoForgeUniversal) {
        List<Path> jars = request.forgeModJars();
        if (jars.isEmpty()) {
            return new Mods(List.of(), List.of(), List.of());
        }
        List<Path> libraries;
        String forgeVersion;
        try {
            ForgeInstallation.Release release = ForgeInstallation.release(request.gameVersion())
                    .orElseThrow(() -> new IOException(
                            "Plexus Mod Loader has no MinecraftForge release to take Forge's API from for Minecraft "
                                    + request.gameVersion()));
            libraries = select(
                    ForgeInstallation.runtimeLibraries(
                            release,
                            request.cacheDirectory().resolve("forge"),
                            ForgeInstallation.httpDownloader(),
                            request.log()),
                    release.forgeVersion());
            forgeVersion =
                    release.forgeVersion().substring(release.forgeVersion().indexOf('-') + 1);
            List<String> unpaired =
                    ForgeEventPairCheck.missing(ForgeEventPairs.GAME_EVENTS, neoForgeUniversal, libraries.getLast());
            if (!unpaired.isEmpty()) {
                return declineAll(request, jars, "game event pairs do not hold: " + String.join("; ", unpaired));
            }
        } catch (IOException e) {
            return declineAll(request, jars, e.getMessage());
        }
        ForgeModRequirements.Result result;
        try (URLClassLoader maven = new URLClassLoader(
                new URL[] {mavenArtifact.toUri().toURL()}, ForgeOnNeoForgeLibraries.class.getClassLoader())) {
            result = ForgeModRequirements.check(
                    jars, request.gameVersion(), forgeVersion, request.side(), ForgeModRequirements.maven(maven));
        } catch (IOException | ReflectiveOperationException e) {
            return declineAll(request, jars, e.toString());
        }
        List<Path> kept = new ArrayList<>();
        List<Path> declined = new ArrayList<>();
        for (ForgeModRequirements.Excluded excluded : result.excluded()) {
            declined.add(excluded.jar());
            request.log()
                    .accept("PLEXUS-COMPAT-229 Forge mod " + excluded.modId() + " ("
                            + excluded.jar().getFileName() + ") is NOT loaded: "
                            + String.join("; ", excluded.reasons()));
        }
        for (Path jar : result.kept()) {
            List<String> reasons = languageReasons(jar);
            if (reasons.isEmpty()) {
                kept.add(jar);
            } else {
                declined.add(jar);
                request.log()
                        .accept("PLEXUS-COMPAT-229 " + jar.getFileName() + " is NOT loaded: "
                                + String.join("; ", reasons));
            }
        }
        return new Mods(kept.isEmpty() ? List.of() : libraries, kept, declined);
    }

    private static Mods declineAll(GameHost.Request request, List<Path> jars, String reason) {
        for (Path jar : jars) {
            request.log().accept("PLEXUS-COMPAT-229 " + jar.getFileName() + " is NOT loaded: " + reason);
        }
        return new Mods(List.of(), List.of(), jars);
    }

    /**
     * What keeps Plexus Mod Loader's Forge language loader from constructing {@code jar}'s mods: a {@code modLoader}
     * other than {@code javafml} (such as another language provider's), and the mod IDs without an {@code @Mod} class
     * (a data-only jar).
     */
    static List<String> languageReasons(Path jar) {
        try {
            ForgeModRequirements.ModsToml toml = ForgeModRequirements.ModsToml.read(jar);
            if (toml == null) {
                return List.of(NeoForgeModRequirements.LEGACY_METADATA);
            }
            List<String> reasons = new ArrayList<>();
            if (!"javafml".equals(toml.modLoader())) {
                reasons.add("modLoader " + toml.modLoader());
            }
            List<String> missing = ForgeModRequirements.modIdsWithoutModClass(
                    jar, toml.versions().keySet());
            if (!missing.isEmpty()) {
                reasons.add("@Mod " + String.join(", ", missing));
            }
            return reasons;
        } catch (IOException | RuntimeException e) {
            return List.of(e.toString());
        }
    }

    /** One jar for each of {@link #PREFIXES}, and Forge's {@code universal} jar (its lifecycle events). */
    static List<Path> select(List<Path> libraries, String forgeVersion) throws IOException {
        List<Path> selected = new ArrayList<>();
        for (String prefix : PREFIXES) {
            selected.add(only(libraries, name -> name.startsWith(prefix), prefix + "*.jar"));
        }
        String universal = "forge-" + forgeVersion + "-universal.jar";
        selected.add(only(libraries, name -> name.equals(universal), universal));
        return List.copyOf(selected);
    }

    private static Path only(List<Path> libraries, Predicate<String> name, String what) throws IOException {
        List<Path> found = libraries.stream()
                .filter(jar -> name.test(jar.getFileName().toString()))
                .toList();
        if (found.size() != 1) {
            throw new IOException(
                    "MinecraftForge's libraries do not have exactly one " + what + " (" + found.size() + ")");
        }
        return found.getFirst();
    }
}
