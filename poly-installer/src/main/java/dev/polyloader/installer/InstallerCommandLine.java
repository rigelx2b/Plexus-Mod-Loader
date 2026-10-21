package dev.polyloader.installer;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

/**
 * {@code java -jar PolyLoader-<version>.jar install|uninstall [--dir <folder>] [--minecraft <version>]
 * [--no-profile]}. Exit codes: 0 done, 1 failed, 2 wrong arguments.
 */
final class InstallerCommandLine {

    private final InstallerPayload payload;
    private final PrintStream out;
    private final PrintStream err;

    InstallerCommandLine(InstallerPayload payload, PrintStream out, PrintStream err) {
        this.payload = payload;
        this.out = out;
        this.err = err;
    }

    String usage() {
        return """
                PolyLoader %1$s installer

                Usage:
                  java -jar PolyLoader-%1$s.jar                      open the installer window
                  java -jar PolyLoader-%1$s.jar install [options]    install into the Minecraft Launcher
                  java -jar PolyLoader-%1$s.jar uninstall [options]  remove the PolyLoader version and profile

                Options:
                  --dir <folder>          the launcher folder (default %2$s)
                  --minecraft <version>   Minecraft version: %3$s (default %4$s)
                  --no-profile            install the version but do not add a launcher profile
                  --help, --version
                """.formatted(
                        payload.polyVersion(),
                        MinecraftDirectories.defaultDirectory(),
                        String.join(", ", payload.minecraftVersions()),
                        payload.newestMinecraftVersion());
    }

    int run(List<String> args) {
        if (args.isEmpty() || args.contains("--help") || args.contains("-h")) {
            out.print(usage());
            return args.isEmpty() ? 2 : 0;
        }
        if (args.contains("--version")) {
            out.println(payload.polyVersion());
            return 0;
        }
        String command = args.get(0);
        Path directory = MinecraftDirectories.defaultDirectory();
        String minecraft = payload.newestMinecraftVersion();
        boolean profile = true;
        for (int i = 1; i < args.size(); i++) {
            String option = args.get(i);
            switch (option) {
                case "--dir", "--minecraft" -> {
                    if (i + 1 >= args.size()) {
                        err.println(option + " needs a value");
                        return 2;
                    }
                    String value = args.get(++i);
                    if (option.equals("--dir")) {
                        directory = Path.of(value);
                    } else {
                        minecraft = value;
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
        LauncherProfileInstaller installer = new LauncherProfileInstaller(payload, Clock.systemUTC());
        try {
            switch (command) {
                case "install" -> {
                    MinecraftDirectories.runningLauncher()
                            .ifPresent(launcher -> err.println("Warning: the Minecraft Launcher is running (" + launcher
                                    + "). Close it before installing, or it may drop the new profile when it exits."));
                    List<String> warnings = installer.install(directory, minecraft, profile, out::println);
                    warnings.forEach(warning -> err.println("Warning: " + warning));
                    out.println("PolyLoader " + payload.polyVersion() + " for Minecraft " + minecraft
                            + " is installed. Choose the profile \"PolyLoader " + minecraft
                            + "\" in the Minecraft Launcher.");
                }
                case "uninstall" -> {
                    installer.uninstall(directory, minecraft, out::println);
                    out.println("PolyLoader " + payload.polyVersion() + " for Minecraft " + minecraft + " is removed.");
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
            return 1;
        } catch (IOException e) {
            err.println("Error: could not write a file: " + e);
            return 1;
        }
    }
}
