package dev.plexusmodloader.devtools.gradle.minecraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Nested;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.work.DisableCachingByDefault;

/**
 * Starts a dedicated server and then a client that joins it (Quick Play multiplayer), both through Plexus Mod Loader with
 * the same mods, and passes once every expected line has appeared in each output and the values after each pair of
 * markers agree. The client stops itself (a client session test mod); the server is then stopped with its {@code stop}
 * command. Both processes, and anything they started, are ended when the task ends. The client opens a game window.
 *
 * <p>The dedicated server refuses to start until the Minecraft EULA is accepted, and Plexus Mod Loader never accepts it
 * for the user: the server folder must already hold an {@code eula.txt} with {@code eula=true}, written by the user. That
 * file is the only one kept when the task clears the server folder. The server listens on the loopback address only and
 * does not check accounts ({@code online-mode=false}), as the development client has none. Its allowlist holds the
 * development player only.
 *
 * <p>With {@link #getHostWorld()} the server is a second client instead, which opens that world and whose mod opens it to
 * LAN on {@link #getPort()} without accounts (neoforge-window-driver). No dedicated server runs, so no {@code eula.txt} is
 * needed; two game windows open, and the joining client plays as {@value #JOINING_PLAYER_NAME}.
 */
@DisableCachingByDefault(because = "Runs the game")
public abstract class ClientJoinServerTask extends DefaultTask {

    private static final String HOST_WORLD_NAME = "plexus_lan_host";
    private static final String SERVER_READY = "For help, type";
    static final String JOINING_PLAYER_NAME = "PlexusJoiner";

    /** Plexus Mod Loader's runtime for both processes; each side's libraries and game jar come from its launch spec. */
    @Classpath
    public abstract ConfigurableFileCollection getClasspath();

    @InputFiles
    @PathSensitive(PathSensitivity.NONE)
    public abstract ConfigurableFileCollection getDevModJars();

    @Nested
    public abstract Property<JavaLauncher> getJavaLauncher();

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getServerLaunchSpecFile();

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getClientLaunchSpecFile();

    @Internal
    public abstract DirectoryProperty getServerRunDirectory();

    @Internal
    public abstract DirectoryProperty getClientRunDirectory();

    @Internal
    public abstract DirectoryProperty getTransformCacheDirectory();

    /** A saved world for a client to host over LAN in place of the dedicated server; unset for a dedicated server. */
    @InputDirectory
    @Optional
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getHostWorld();

    /** The line that shows the LAN world is open; needed with {@link #getHostWorld()}. */
    @Input
    @Optional
    public abstract Property<String> getHostReadyLine();

    /** Java system properties for the server (or the LAN host) only, as {@code key=value}. */
    @Input
    @Optional
    public abstract ListProperty<String> getServerSystemProperties();

    /** Java system properties for the joining client only, as {@code key=value}. */
    @Input
    @Optional
    public abstract ListProperty<String> getClientSystemProperties();

    /** Java agents for both processes ({@code -javaagent:<jar>}), such as Plexus Mod Loader's own, which NeoForge needs. */
    @InputFiles
    @PathSensitive(PathSensitivity.NONE)
    public abstract ConfigurableFileCollection getJavaAgents();

    /** Java system properties for both processes, as {@code key=value}. */
    @Input
    public abstract ListProperty<String> getSystemProperties();

    /** The loopback port the server listens on. */
    @Input
    public abstract Property<Integer> getPort();

    /** Extra lines of the server's {@code server.properties}. */
    @Input
    @Optional
    public abstract ListProperty<String> getServerProperties();

    /** Extra lines of the client's {@code options.txt}. */
    @Input
    @Optional
    public abstract ListProperty<String> getGameOptions();

    @Input
    public abstract ListProperty<String> getExpectedServerOutput();

    @Input
    public abstract ListProperty<String> getExpectedClientOutput();

    /** Text that must not appear in any line of either output. */
    @Input
    @Optional
    public abstract ListProperty<String> getUnexpectedOutput();

    /**
     * Pairs of markers, server's to client's: the rest of the first server line after the server's marker must equal
     * the rest of the first client line after the client's.
     */
    @Input
    @Optional
    public abstract MapProperty<String, String> getSameOnBothSides();

    @Input
    public abstract Property<Integer> getTimeoutSeconds();

    @TaskAction
    public void run() throws IOException, InterruptedException {
        Path serverDirectory = getServerRunDirectory().get().getAsFile().toPath();
        Path clientDirectory = getClientRunDirectory().get().getAsFile().toPath();
        boolean lanHost = getHostWorld().isPresent();
        if (lanHost) {
            prepareClientDirectory(serverDirectory);
            Path world = serverDirectory.resolve("saves").resolve(HOST_WORLD_NAME);
            ClientWorldReloadTask.copyDirectory(getHostWorld().get().getAsFile().toPath(), world);
            StableVanillaDimensions.apply(world);
        } else {
            prepareServerDirectory(serverDirectory);
        }
        prepareClientDirectory(clientDirectory);

        List<String> unexpected = getUnexpectedOutput().getOrElse(List.of());
        GameProcess server = null;
        GameProcess client = null;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(getTimeoutSeconds().get());
        try {
            server = GameProcess.start(
                    "server",
                    lanHost
                            ? command(
                                    clientSpec(),
                                    "client",
                                    serverDirectory,
                                    List.of("--quickPlaySingleplayer", HOST_WORLD_NAME),
                                    getServerSystemProperties().getOrElse(List.of()))
                            : command(
                                    serverSpec(),
                                    "dedicated_server",
                                    serverDirectory,
                                    List.of(),
                                    getServerSystemProperties().getOrElse(List.of())),
                    serverDirectory,
                    List.of(lanHost ? getHostReadyLine().get() : SERVER_READY),
                    unexpected);
            if (!server.waitFor(deadline)) {
                throw failure("the server did not get ready", server, null);
            }
            server.expect(getExpectedServerOutput().get());
            String address = "127.0.0.1:" + getPort().get();
            List<String> clientCommand = command(
                    clientSpec(), "client", clientDirectory, List.of("--quickPlayMultiplayer", address),
                    getClientSystemProperties().getOrElse(List.of()));
            client = GameProcess.start(
                    "client",
                    lanHost ? asPlayer(clientCommand, JOINING_PLAYER_NAME) : clientCommand,
                    clientDirectory,
                    getExpectedClientOutput().get(),
                    unexpected);
            while (System.nanoTime() < deadline && (!client.done() || !server.done())) {
                if (!server.alive()) {
                    throw failure("the server stopped", server, client);
                }
                if (!client.alive() && !client.done()) {
                    throw failure("the client stopped", server, client);
                }
                Thread.sleep(250);
            }
            if (!client.done() || !server.done()) {
                throw failure("timed out", server, client);
            }
            client.waitForExit(60);
            if (!lanHost) {
                server.command("stop");
                server.waitForExit(60);
            }
        } finally {
            if (client != null) {
                client.end();
            }
            if (server != null) {
                server.end();
            }
        }
        GameProcess serverSide = server;
        GameProcess clientSide = client;
        List<String> problems = new ArrayList<>();
        serverSide.unexpectedSeen().forEach(line -> problems.add("unexpected server line: " + line));
        clientSide.unexpectedSeen().forEach(line -> problems.add("unexpected client line: " + line));
        getSameOnBothSides().getOrElse(Map.of()).forEach((serverMarker, clientMarker) -> {
            String serverValue = serverSide.after(serverMarker);
            String clientValue = clientSide.after(clientMarker);
            if (serverValue == null || !serverValue.equals(clientValue)) {
                problems.add("server '" + serverMarker + "' gives " + serverValue + " but client '" + clientMarker
                        + "' gives " + clientValue);
            } else {
                getLogger().lifecycle("Same on both sides: {} {}", serverMarker, serverValue);
            }
        });
        if (!problems.isEmpty()) {
            throw new GradleException(getName() + " failed: " + problems + ". Full output: " + serverSide.log() + ", "
                    + clientSide.log());
        }
        getLogger()
                .lifecycle(
                        "{} passed: the client joined the server ({} server and {} client lines verified, {} value(s)"
                                + " the same on both sides)",
                        getName(),
                        getExpectedServerOutput().get().size(),
                        getExpectedClientOutput().get().size(),
                        getSameOnBothSides().getOrElse(Map.of()).size());
    }

    private MinecraftLaunchSpec serverSpec() {
        return MinecraftLaunchSpec.read(getServerLaunchSpecFile().get().getAsFile().toPath());
    }

    private MinecraftLaunchSpec clientSpec() {
        return MinecraftLaunchSpec.read(getClientLaunchSpecFile().get().getAsFile().toPath());
    }

    /**
     * Clears {@code directory} except the user's {@code eula.txt}, which must accept the EULA, and writes the server's
     * properties.
     */
    private void prepareServerDirectory(Path directory) throws IOException {
        Path eula = directory.resolve("eula.txt");
        if (!RunMinecraftTask.eulaAccepted(directory)) {
            throw new GradleException("The Minecraft dedicated server requires accepting the Minecraft EULA "
                    + "(https://aka.ms/MinecraftEULA). Read it, then create " + eula + " containing 'eula=true'."
                    + " Plexus Mod Loader does not accept it for you; this task keeps that file between runs.");
        }
        if (Files.exists(directory)) {
            try (Stream<Path> entries = Files.list(directory)) {
                for (Path entry : entries.toList()) {
                    if (!entry.equals(eula)) {
                        if (Files.isDirectory(entry)) {
                            VerifiedGameRunTask.deleteRecursively(entry);
                        } else {
                            Files.delete(entry);
                        }
                    }
                }
            }
        }
        Files.createDirectories(directory.resolve("mods"));
        writeDevPlayerAllowlist(directory);
        Map<String, String> properties = new LinkedHashMap<>();
        properties.put("server-ip", "127.0.0.1");
        properties.put("server-port", String.valueOf(getPort().get()));
        properties.put("online-mode", "false");
        properties.put("level-type", "minecraft\\:flat");
        properties.put("generate-structures", "false");
        properties.put("spawn-monsters", "false");
        for (String line : getServerProperties().getOrElse(List.of())) {
            int equals = line.indexOf('=');
            properties.put(line.substring(0, equals), line.substring(equals + 1));
        }
        Files.writeString(
                directory.resolve("server.properties"),
                properties.entrySet().stream()
                                .map(entry -> entry.getKey() + "=" + entry.getValue())
                                .collect(Collectors.joining("\n"))
                        + "\n",
                StandardCharsets.UTF_8);
    }

    /**
     * Writes the server's allowlist ({@code whitelist.json}) with the development player alone. A dedicated server from
     * 26.3 on turns its allowlist on in a new {@code server.properties} and would refuse the client. Without accounts
     * ({@code online-mode=false}) the server knows the player by the offline UUID of its name, which the game's allowlist
     * reads with its dashes.
     */
    static void writeDevPlayerAllowlist(Path serverDirectory) throws IOException {
        String name = MinecraftDistributionInstaller.DEV_PLAYER_NAME;
        JsonObject entry = new JsonObject();
        entry.addProperty(
                "uuid",
                UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8))
                        .toString());
        entry.addProperty("name", name);
        JsonArray allowlist = new JsonArray();
        allowlist.add(entry);
        Files.writeString(serverDirectory.resolve("whitelist.json"), allowlist + "\n", StandardCharsets.UTF_8);
    }

    /** Clears {@code directory} and writes the options a client needs to reach its world without a click. */
    private void prepareClientDirectory(Path directory) throws IOException {
        VerifiedGameRunTask.deleteRecursively(directory);
        Files.createDirectories(directory.resolve("mods"));
        StringBuilder options = new StringBuilder(
                // A fresh game directory shows the first-launch accessibility screen, which blocks Quick Play. With two
                // windows one is never in front, and a LAN host that loses focus opens its pause menu.
                "onboardAccessibility:false\ntutorialStep:none\nskipMultiplayerWarning:true\njoinedFirstServer:true\n"
                        + "pauseOnLostFocus:false\n");
        getGameOptions().getOrElse(List.of()).forEach(option -> options.append(option).append('\n'));
        Files.writeString(directory.resolve("options.txt"), options.toString(), StandardCharsets.UTF_8);
    }

    /**
     * {@code command} with the development player's name and offline UUID replaced by {@code name}'s: a server turns away
     * a second player of the same name.
     */
    static List<String> asPlayer(List<String> command, String name) {
        String developmentId = offlineId(MinecraftDistributionInstaller.DEV_PLAYER_NAME);
        return command.stream()
                .map(argument -> argument.equals(MinecraftDistributionInstaller.DEV_PLAYER_NAME)
                        ? name
                        : argument.equals(developmentId) ? offlineId(name) : argument)
                .toList();
    }

    private static String offlineId(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8))
                .toString()
                .replace("-", "");
    }

    private List<String> command(
            MinecraftLaunchSpec spec,
            String launchTarget,
            Path runDirectory,
            List<String> extraArguments,
            List<String> extraProperties) {
        List<String> command = new ArrayList<>();
        command.add(getJavaLauncher().get().getExecutablePath().getAsFile().getAbsolutePath());
        command.addAll(GameLaunchArguments.jvmArguments(
                spec,
                launchTarget,
                runDirectory,
                getDevModJars().getFiles(),
                GameLaunchArguments.developmentLogConfig(runDirectory),
                getTransformCacheDirectory().get().getAsFile()));
        command.addAll(BenchmarkLaunch.javaAgents(getJavaAgents().getFiles()));
        getSystemProperties().getOrElse(List.of()).forEach(property -> command.add("-D" + property));
        extraProperties.forEach(property -> command.add("-D" + property));
        command.add("-cp");
        List<String> classpath = new ArrayList<>();
        getClasspath().getFiles().forEach(file -> classpath.add(file.getAbsolutePath()));
        classpath.addAll(spec.libraries());
        // The game jar last, as the Minecraft Launcher and the server install put it (see RunMinecraftTask).
        classpath.add(spec.gameJar());
        command.add(String.join(File.pathSeparator, classpath));
        command.add(RunMinecraftTask.BOOTSTRAP_MAIN_CLASS);
        command.addAll(GameLaunchArguments.gameArguments(spec, List.of(), extraArguments, runDirectory));
        return command;
    }

    private GradleException failure(String what, GameProcess server, GameProcess client) throws IOException {
        StringBuilder message = new StringBuilder(getName() + " failed: " + what + ".");
        for (GameProcess process : client == null ? List.of(server) : List.of(server, client)) {
            if (!process.missing().isEmpty()) {
                message.append(" Missing ")
                        .append(process.name)
                        .append(" lines: ")
                        .append(String.join(", ", process.missing()))
                        .append('.');
            }
            List<String> lines = process.lines();
            getLogger()
                    .error(
                            "Last {} line(s) of the {} output:\n{}",
                            Math.min(40, lines.size()),
                            process.name,
                            String.join("\n", lines.subList(Math.max(0, lines.size() - 40), lines.size())));
            message.append(" Full ")
                    .append(process.name)
                    .append(" output: ")
                    .append(process.log())
                    .append(ClientWorldReloadTask.crashReports(process.directory));
        }
        return new GradleException(message.toString());
    }

    /** One game process, its output read into a log file and checked line by line. */
    private static final class GameProcess {

        final String name;
        final Path directory;
        private final Process process;
        private final Thread reader;
        private final Set<String> remaining = ConcurrentHashMap.newKeySet();
        private final Set<String> seenUnexpected = ConcurrentHashMap.newKeySet();
        private final List<String> lines = new CopyOnWriteArrayList<>();
        private final Path log;

        private GameProcess(
                String name,
                Path directory,
                Process process,
                Collection<String> expected,
                List<String> unexpected,
                Path log) {
            this.name = name;
            this.directory = directory;
            this.process = process;
            this.log = log;
            remaining.addAll(expected);
            reader = Thread.ofPlatform().name(name + "-output").start(() -> read(unexpected));
        }

        static GameProcess start(
                String name, List<String> command, Path directory, Collection<String> expected, List<String> unexpected)
                throws IOException {
            // In an argument file: the whole command line can be longer than Windows allows (CreateProcess error=206).
            Process process = new ProcessBuilder(
                            JavaArgumentFile.commandWithArgumentFile(command, directory.resolve("java.args")))
                    .directory(directory.toFile())
                    .redirectErrorStream(true)
                    .start();
            return new GameProcess(
                    name, directory, process, expected, unexpected, directory.resolve(name + "-join-output.log"));
        }

        private void read(List<String> unexpected) {
            try (BufferedReader output =
                            new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
                    var file = Files.newBufferedWriter(log, StandardCharsets.UTF_8)) {
                String line;
                while ((line = output.readLine()) != null) {
                    file.write(line);
                    file.newLine();
                    file.flush();
                    lines.add(line);
                    String current = line;
                    remaining.removeIf(current::contains);
                    unexpected.stream().filter(current::contains).forEach(text -> seenUnexpected.add(current.strip()));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** Adds lines this process must still print. */
        void expect(Collection<String> expected) {
            for (String text : expected) {
                if (lines.stream().noneMatch(line -> line.contains(text))) {
                    remaining.add(text);
                }
            }
        }

        boolean waitFor(long deadline) throws InterruptedException {
            while (!done() && alive() && System.nanoTime() < deadline) {
                Thread.sleep(250);
            }
            return done();
        }

        boolean done() {
            return remaining.isEmpty();
        }

        boolean alive() {
            return process.isAlive();
        }

        List<String> missing() {
            return remaining.stream().sorted().toList();
        }

        List<String> lines() {
            return List.copyOf(lines);
        }

        Set<String> unexpectedSeen() {
            return seenUnexpected;
        }

        Path log() {
            return log;
        }

        /** The rest of the first line after {@code marker}, stripped, or {@code null} when no line has it. */
        String after(String marker) {
            return lines.stream()
                    .filter(line -> line.contains(marker))
                    .findFirst()
                    .map(line -> line.substring(line.indexOf(marker) + marker.length()).strip())
                    .orElse(null);
        }

        void command(String command) throws IOException {
            OutputStream input = process.getOutputStream();
            input.write((command + "\n").getBytes(StandardCharsets.UTF_8));
            input.flush();
        }

        void waitForExit(int seconds) throws InterruptedException {
            process.waitFor(seconds, TimeUnit.SECONDS);
        }

        /** Ends the process and everything it started, then the output reader. */
        void end() throws InterruptedException {
            process.toHandle().descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
            process.waitFor(30, TimeUnit.SECONDS);
            reader.join(TimeUnit.SECONDS.toMillis(10));
        }
    }
}
