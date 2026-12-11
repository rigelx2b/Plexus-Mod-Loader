package dev.plexusmodloader.installer;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * {@code java -jar PlexusModLoader-<version>.jar install|install-server|uninstall [--dir <folder>] [--minecraft <version>]
 * [--no-profile] [--max-memory <size>] [--min-memory <size>]} and {@code install-prism --minecraft <version>
 * --output <zip>} (ADR-0062). Exit codes: 0 done, 1 failed, 2 wrong arguments.
 */
final class InstallerCommandLine {

    private final InstallerPayload payload;
    private final PrintStream out;
    private final PrintStream err;
    private final ServerInstaller.Downloader downloader;

    InstallerCommandLine(InstallerPayload payload, PrintStream out, PrintStream err) {
        this(payload, out, err, ServerInstaller.httpDownloader());
    }

    /** {@code downloader} fetches Mojang's files for a server or an obfuscated version; tests answer locally. */
    InstallerCommandLine(
            InstallerPayload payload, PrintStream out, PrintStream err, ServerInstaller.Downloader downloader) {
        this.payload = payload;
        this.out = out;
        this.err = err;
        this.downloader = downloader;
    }

    String usage() {
        return """
                Plexus Mod Loader %1$s installer

                Usage:
                  java -jar PlexusModLoader-%1$s.jar                      open the installer window
                  java -jar PlexusModLoader-%1$s.jar install [options]         install into the Minecraft Launcher
                  java -jar PlexusModLoader-%1$s.jar install-server [options]  install a dedicated server: downloads
                                                                       Mojang's server and writes run.bat, run.sh
                                                                       and plexusmodloader-server.jar
                  java -jar PlexusModLoader-%1$s.jar uninstall [options]       remove the Plexus Mod Loader version and profile
                  java -jar PlexusModLoader-%1$s.jar install-prism --minecraft <version> --output <zip>
                                                                       write a Prism Launcher instance to import
                                                                       (Minecraft %5$s)

                Options:
                  --dir <folder>          the launcher folder (default %2$s);
                                          for install-server the server folder (default: this folder)
                  --minecraft <version>   Minecraft version: %3$s (default %4$s)
                  --no-profile            install the version but do not add a launcher profile
                  --max-memory <size>     the game's maximum memory (-Xmx), such as 4G or 4096M;
                                          default: the launcher's own setting (for a server, Java's)
                  --min-memory <size>     the game's starting memory (-Xms), such as 1G
                  --output <zip>          for install-prism the ZIP file to write
                  --help, --version
                """.formatted(
                        payload.plexusVersion(),
                        MinecraftDirectories.defaultDirectory(),
                        String.join(", ", payload.minecraftVersions()),
                        payload.newestMinecraftVersion(),
                        String.join(", ", new PrismInstanceExporter(payload).supportedVersions()));
    }

    int run(List<String> args) {
        if (args.isEmpty() || args.contains("--help") || args.contains("-h")) {
            out.print(usage());
            return args.isEmpty() ? 2 : 0;
        }
        if (args.contains("--version")) {
            out.println(payload.plexusVersion());
            return 0;
        }
        String command = args.get(0);
        Path directory = command.equals("install-server")
                ? Path.of("").toAbsolutePath()
                : MinecraftDirectories.defaultDirectory();
        String minecraft = payload.newestMinecraftVersion();
        boolean profile = true;
        String maximumMemory = null;
        String minimumMemory = null;
        Path output = null;
        for (int i = 1; i < args.size(); i++) {
            String option = args.get(i);
            switch (option) {
                case "--dir", "--minecraft", "--max-memory", "--min-memory", "--xmx", "--xms", "--output" -> {
                    if (i + 1 >= args.size()) {
                        err.println(option + " needs a value");
                        return 2;
                    }
                    String value = args.get(++i);
                    switch (option) {
                        case "--dir" -> directory = Path.of(value);
                        case "--minecraft" -> minecraft = value;
                        case "--max-memory", "--xmx" -> maximumMemory = value;
                        case "--output" -> output = Path.of(value);
                        default -> minimumMemory = value;
                    }
                }
                case "--no-profile" -> profile = false;
                default -> {
                    err.println("Unknown option " + option);
                    err.print(usage());
                    return 2;
                }
            }
        }
        JavaMemory memory;
        try {
            memory = JavaMemory.parse(maximumMemory, minimumMemory);
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            return 2;
        }
        LauncherProfileInstaller installer = new LauncherProfileInstaller(payload, Clock.systemUTC(), downloader);
        try {
            switch (command) {
                case "install" -> {
                    MinecraftDirectories.runningLauncher()
                            .ifPresent(launcher -> err.println("Warning: the Minecraft Launcher is running (" + launcher
                                    + "). Close it before installing, or it may drop the new profile when it exits."));
                    List<String> warnings = installer.install(directory, minecraft, profile, memory, out::println);
                    warnings.forEach(warning -> err.println("Warning: " + warning));
                    out.println("Plexus Mod Loader " + payload.plexusVersion() + " for Minecraft " + minecraft
                            + " is installed. Choose the profile \"Plexus Mod Loader " + minecraft
                            + "\" in the Minecraft Launcher.");
                }
                case "install-server" -> {
                    List<String> warnings = new ServerInstaller(payload, downloader)
                            .install(directory, minecraft, memory, out::println);
                    warnings.forEach(warning -> err.println("Warning: " + warning));
                    out.println("Plexus Mod Loader " + payload.plexusVersion() + " server for Minecraft " + minecraft
                            + " is installed in " + directory.toAbsolutePath() + ". Start it with run.bat, run.sh or"
                            + " java -jar " + ServerInstaller.LAUNCH_JAR + " nogui.");
                }
                case "install-prism" -> {
                    if (output == null) {
                        err.println("install-prism needs --output <zip>, the file to write");
                        return 2;
                    }
                    new PrismInstanceExporter(payload).export(minecraft, output, out::println);
                    out.println("Plexus Mod Loader " + payload.plexusVersion() + " for Minecraft " + minecraft
                            + " is ready for Prism Launcher: import " + output.toAbsolutePath()
                            + " with Add Instance > Import. Prism downloads Minecraft and the Plexus Mod Loader"
                            + " libraries on the first start.");
                }
                case "uninstall" -> {
                    installer.uninstall(directory, minecraft, out::println);
                    out.println("Plexus Mod Loader " + payload.plexusVersion() + " for Minecraft " + minecraft
                            + " is removed.");
                }
                default -> {
                    err.println("Unknown command " + command);
                    err.print(usage());
                    return 2;
                }
            }
            return 0;
        } catch (InstallerException e) {
            err.println("Error: " + e.getMessage());
            partialMatchHint(minecraft).ifPresent(err::println);
            return 1;
        } catch (IOException e) {
            err.println("Error: could not write a file: " + e);
            return 1;
        }
    }

    /**
     * For a version this installer does not support, the supported versions it is part of ({@code 1.21} gives
     * {@code 1.21.11, 1.21.1}, newest first), so the player can pass a full one. Empty when the version is supported or nothing
     * contains it. The command's behaviour does not change: the error is still reported and the exit code is still 1.
     */
    private Optional<String> partialMatchHint(String minecraft) {
        if (minecraft.isBlank() || payload.minecraftVersions().contains(minecraft)) {
            return Optional.empty();
        }
        List<String> matches = new VersionFilter(payload.minecraftVersions(), payload.newestMinecraftVersion())
                .matchingVersions(minecraft);
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("Did you mean " + String.join(", ", matches)
                + "? Give the full version, for example --minecraft " + matches.get(0) + ".");
    }
}
