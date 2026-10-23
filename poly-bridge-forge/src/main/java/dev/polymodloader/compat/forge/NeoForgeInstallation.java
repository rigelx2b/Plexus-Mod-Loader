package dev.polymodloader.compat.forge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.polymodloader.api.runtime.GameSide;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * NeoForge's files for one Minecraft version, put together on the player's PC the way NeoForge's installer does
 * (ADR-0026): the installer from NeoForge's Maven (checked against the SHA-1 Poly Mod Loader pins), the runtime
 * libraries its {@code version.json} lists and NeoForge's {@code universal.jar} from its {@code install_profile.json}
 * (each checked against the SHA-1 given there), and the game jar with NeoForge's patches applied ({@link
 * NeoForgePatchBundle}). The libraries folder has the installer's layout, which FML's production game locator reads
 * ({@code -DlibraryDirectory}). Everything is cached in one folder per NeoForge version; a later launch only checks
 * hashes. Poly Mod Loader itself ships none of these files.
 *
 * <p>Thread: one launch prepares at a time; the methods are not safe for concurrent use on the same folder.
 */
final class NeoForgeInstallation {

    static final String MAVEN = "https://maven.neoforged.net/releases/";

    /** The NeoForge release Poly Mod Loader uses for a Minecraft version ({@code neoforge-releases.properties}). */
    record Release(String minecraftVersion, String neoForgeVersion, String installerSha1) {

        URI installerUri() {
            return URI.create(MAVEN + "net/neoforged/neoforge/" + neoForgeVersion + "/neoforge-" + neoForgeVersion
                    + "-installer.jar");
        }
    }

    /**
     * The prepared files.
     *
     * @param libraryDirectory the folder with the installer's layout, for FML's {@code libraryDirectory}
     * @param patchedGame the game jar with NeoForge's patches, where FML's game locator looks for it ({@code
     *     net/neoforged/minecraft-<side>-patched/<version>/})
     * @param universal NeoForge's {@code universal.jar}, which FML's game locator finds next to it
     * @param libraries NeoForge's runtime libraries in {@code version.json} order
     * @param gameArguments the program arguments NeoForge's launcher profile adds ({@code --fml.neoForgeVersion} and
     *     the others FML's production game locator reads)
     */
    record Prepared(
            Release release,
            Path directory,
            Path libraryDirectory,
            Path patchedGame,
            Path universal,
            List<Path> libraries,
            List<String> gameArguments) {
        Prepared {
            libraries = List.copyOf(libraries);
            gameArguments = List.copyOf(gameArguments);
        }
    }

    private NeoForgeInstallation() {}

    /** The NeoForge release for {@code minecraftVersion}, or empty when Poly Mod Loader has none for it. */
    static Optional<Release> release(String minecraftVersion) {
        Properties releases = new Properties();
        try (InputStream in = NeoForgeInstallation.class.getResourceAsStream("neoforge-releases.properties")) {
            if (in == null) {
                return Optional.empty();
            }
            releases.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read neoforge-releases.properties", e);
        }
        String value = releases.getProperty(minecraftVersion);
        if (value == null) {
            return Optional.empty();
        }
        String[] parts = value.strip().split("\\s+");
        return Optional.of(new Release(minecraftVersion, parts[0], parts[1]));
    }

    /**
     * Downloads what is missing or damaged and builds the patched game jar when the vanilla jar changed.
     *
     * @param cacheRoot the folder that holds one folder per NeoForge version
     * @param side which game jar {@code vanillaGame} is
     * @param vanillaGame the game jar the patches apply to (the dedicated server's classes, or the client jar)
     * @param log receives one line per step
     * @throws IOException when a download fails, a file does not have the expected SHA-1, or a patch does not apply
     */
    static Prepared prepare(
            Release release,
            Path cacheRoot,
            GameSide side,
            Path vanillaGame,
            ForgeInstallation.Downloader downloader,
            Consumer<String> log)
            throws IOException {
        Path directory = cacheRoot.resolve(release.neoForgeVersion());
        Path libraryDirectory = directory.resolve("libraries");
        Files.createDirectories(libraryDirectory);
        Path installer = directory.resolve("neoforge-" + release.neoForgeVersion() + "-installer.jar");
        ForgeInstallation.ensure(
                installer, release.installerSha1(), file -> downloader.download(release.installerUri(), file), log);

        String sideName = side == GameSide.CLIENT ? "client" : "server";
        String patchedName = "minecraft-" + sideName + "-patched";
        Path patched = libraryDirectory
                .resolve("net/neoforged")
                .resolve(patchedName)
                .resolve(release.neoForgeVersion())
                .resolve(patchedName + "-" + release.neoForgeVersion() + ".jar");
        List<Path> libraries = new ArrayList<>();
        Path universal = null;
        List<String> gameArguments = new ArrayList<>();
        try (JarFile jar = new JarFile(installer.toFile())) {
            JsonObject version = ForgeInstallation.json(jar, "version.json");
            for (JsonElement element : version.getAsJsonArray("libraries")) {
                libraries.add(library(jar, element.getAsJsonObject(), libraryDirectory, downloader, log));
            }
            JsonObject profile = ForgeInstallation.json(jar, "install_profile.json");
            String universalName = "net.neoforged:neoforge:" + release.neoForgeVersion() + ":universal";
            for (JsonElement element : profile.getAsJsonArray("libraries")) {
                if (element.getAsJsonObject().get("name").getAsString().equals(universalName)) {
                    universal = library(jar, element.getAsJsonObject(), libraryDirectory, downloader, log);
                }
            }
            if (universal == null) {
                throw new IOException("NeoForge's installer does not list " + universalName);
            }
            for (JsonElement argument : version.getAsJsonObject("arguments").getAsJsonArray("game")) {
                gameArguments.add(argument.getAsString());
            }

            ZipEntry patches = jar.getEntry("data/client.lzma");
            if (patches == null) {
                throw new IOException("NeoForge's installer has no data/client.lzma");
            }
            Path stamp = patched.resolveSibling(patched.getFileName() + ".input");
            String input = ForgeInstallation.sha1(vanillaGame) + " " + release.installerSha1();
            if (!Files.isRegularFile(patched)
                    || !Files.isRegularFile(stamp)
                    || !Files.readString(stamp).strip().equals(input)) {
                NeoForgePatchBundle bundle;
                try (InputStream in = jar.getInputStream(patches)) {
                    bundle = NeoForgePatchBundle.read(in);
                }
                List<String> changed = bundle.patch(
                        vanillaGame,
                        patched,
                        side == GameSide.CLIENT ? NeoForgePatchBundle.Side.CLIENT : NeoForgePatchBundle.Side.SERVER);
                Files.writeString(stamp, input);
                log.accept("Built " + patched.getFileName() + " (" + changed.size() + " of " + bundle.size()
                        + " NeoForge patch entries for the " + sideName + ")");
            }
        }
        return new Prepared(
                release, directory, libraryDirectory, patched, universal, libraries, List.copyOf(gameArguments));
    }

    /** Downloads (or copies from the installer) one library entry of {@code version.json} or the install profile. */
    private static Path library(
            JarFile installer,
            JsonObject library,
            Path libraryDirectory,
            ForgeInstallation.Downloader downloader,
            Consumer<String> log)
            throws IOException {
        String name = library.get("name").getAsString();
        JsonObject artifact = library.getAsJsonObject("downloads").getAsJsonObject("artifact");
        String path = artifact.get("path").getAsString();
        String sha1 = artifact.get("sha1").getAsString();
        String url = artifact.has("url") ? artifact.get("url").getAsString() : "";
        Path target = libraryDirectory.resolve(path).normalize();
        if (!target.startsWith(libraryDirectory)) {
            throw new IOException("NeoForge library path " + path + " leaves the libraries folder");
        }
        ZipEntry bundled = installer.getEntry("maven/" + path);
        if (url.isEmpty() && bundled == null) {
            throw new IOException("NeoForge's installer names " + name + " but has neither a URL nor a copy");
        }
        ForgeInstallation.ensure(
                target,
                sha1,
                bundled != null
                        ? file -> ForgeInstallation.copy(installer, bundled, file)
                        : file -> downloader.download(URI.create(url), file),
                log);
        return target;
    }
}
