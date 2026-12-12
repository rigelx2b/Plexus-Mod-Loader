package dev.plexusmodloader.installer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The files of a Prism Launcher instance that starts Minecraft through Plexus Mod Loader (ADR-0062):
 * {@code instance.cfg}, the component list {@code mmc-pack.json}, the Plexus Mod Loader component
 * {@code patches/dev.plexusmodloader.json} and the mod download markers. Prism Launcher and its forks (FreesM Launcher) read these when they import
 * a ZIP; Prism downloads Minecraft, its libraries and Java itself.
 *
 * <p>The component starts the payload's main class with the two JVM arguments of the official launcher profile
 * ({@code -Dplexus.launchTarget=client} and the Java agent, ADR-0024) and lists every payload jar with its SHA-1, size
 * and a public download address, which Prism checks. It sets no {@code -Dplexus.gameJar}: on 26.1 and later the game jar
 * is the one class path jar with {@code version.json}, as in the official launcher.
 *
 * <p>The mod download markers ({@link #MOD_DOWNLOAD_MARKERS}) are empty components with the uids of Fabric Loader and
 * NeoForge. Prism opens its mod download, update and change-version dialogs only when an instance has a component with
 * a mod loader uid it knows, and searches Modrinth and CurseForge for those loaders. The markers carry no library, main
 * class, argument or requirement, and Prism uses a file under {@code patches/} as it is, without its own metadata for
 * the uid, so the launch is the same as without them.
 *
 * @param instanceConfig the text of {@code instance.cfg}
 * @param componentList the text of {@code mmc-pack.json}
 * @param component the text of {@code patches/dev.plexusmodloader.json}
 * @param markers the text of each marker's {@code patches/<uid>.json} by uid, in the order of
 *     {@link #MOD_DOWNLOAD_MARKERS}
 */
record PrismInstanceFiles(String instanceConfig, String componentList, String component, Map<String, String> markers) {

    /** The component's {@code uid}, also the file name below {@code patches/}. */
    static final String COMPONENT_UID = "dev.plexusmodloader";

    static final String COMPONENT_NAME = "Plexus Mod Loader";

    /**
     * An empty component whose uid Prism knows as a mod loader. Not Quilt: Prism would then swap Fabric API for Quilted
     * Fabric API in the mods it downloads. Not Forge: Forge mods on Minecraft 26.1 and later run only behind an
     * experimental switch (ADR-0051).
     *
     * @param uid the mod loader's component uid in Prism
     * @param name the name Prism shows, which says the component is not the loader itself
     */
    record ModDownloadMarker(String uid, String name) {}

    static final List<ModDownloadMarker> MOD_DOWNLOAD_MARKERS = List.of(
            new ModDownloadMarker("net.fabricmc.fabric-loader", "Fabric mods (via Plexus)"),
            new ModDownloadMarker("net.neoforged", "NeoForge mods (via Plexus)"));

    /** The markers' version, which is no real loader version. */
    static final String MARKER_VERSION = "plexus";

    /** Where Plexus Mod Loader's own jars are published (ADR-0008). */
    static final String PLEXUS_MAVEN = "https://www.plexusmc.net/maven/";

    /** Where the other payload jars (ASM, Mixin, tomlj, ...) are published. */
    static final String MAVEN_CENTRAL = "https://repo1.maven.org/maven2/";

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /**
     * The files for {@code minecraftVersion}. The caller checks that the version is one the export supports
     * ({@link PrismInstanceExporter#supportedVersions}).
     *
     * @throws IllegalArgumentException when the payload has no Java agent, which the launch needs
     */
    static PrismInstanceFiles of(InstallerPayload payload, String minecraftVersion) {
        Map<String, String> markers = new LinkedHashMap<>();
        for (ModDownloadMarker marker : MOD_DOWNLOAD_MARKERS) {
            markers.put(marker.uid(), GSON.toJson(marker(marker)) + "\n");
        }
        return new PrismInstanceFiles(
                instanceConfig(minecraftVersion),
                GSON.toJson(componentList(payload, minecraftVersion)) + "\n",
                GSON.toJson(component(payload, minecraftVersion)) + "\n",
                Collections.unmodifiableMap(markers));
    }

    /** The instance's name in Prism, before the player renames it on import. */
    static String instanceName(String minecraftVersion) {
        return COMPONENT_NAME + " " + minecraftVersion;
    }

    /**
     * Qt INI with the {@code [General]} section Prism writes itself. Only values without {@code ;}, {@code ,} or
     * {@code =}, which Qt would quote or split. No Java, memory or JVM setting: the instance keeps Prism's own.
     */
    private static String instanceConfig(String minecraftVersion) {
        return "[General]\n"
                + "ConfigVersion=1.3\n"
                + "InstanceType=OneSix\n"
                + "name=" + instanceName(minecraftVersion) + "\n"
                + "iconKey=default\n";
    }

    /**
     * Minecraft first, then the mod download markers, then Plexus Mod Loader last so its {@code mainClass} replaces
     * Minecraft's. LWJGL is left to Prism, which adds the version the Minecraft component suggests.
     */
    private static JsonObject componentList(InstallerPayload payload, String minecraftVersion) {
        JsonObject minecraft = new JsonObject();
        minecraft.addProperty("cachedName", "Minecraft");
        minecraft.addProperty("cachedVersion", minecraftVersion);
        minecraft.addProperty("important", true);
        minecraft.addProperty("uid", "net.minecraft");
        minecraft.addProperty("version", minecraftVersion);

        JsonObject plexus = new JsonObject();
        plexus.addProperty("cachedName", COMPONENT_NAME);
        plexus.add("cachedRequires", minecraftRequirement(minecraftVersion));
        plexus.addProperty("cachedVersion", payload.plexusVersion());
        plexus.addProperty("uid", COMPONENT_UID);
        plexus.addProperty("version", payload.plexusVersion());

        JsonArray components = new JsonArray();
        components.add(minecraft);
        for (ModDownloadMarker marker : MOD_DOWNLOAD_MARKERS) {
            JsonObject entry = new JsonObject();
            entry.addProperty("cachedName", marker.name());
            entry.addProperty("cachedVersion", MARKER_VERSION);
            entry.addProperty("uid", marker.uid());
            entry.addProperty("version", MARKER_VERSION);
            components.add(entry);
        }
        components.add(plexus);
        JsonObject root = new JsonObject();
        root.add("components", components);
        root.addProperty("formatVersion", 1);
        return root;
    }

    /**
     * The component. It has no {@code id}, {@code mainJar}, {@code minecraftArguments} or {@code assets}: Prism takes
     * those from Minecraft's component, and an {@code id} would make it build a second Minecraft main jar.
     */
    private static JsonObject component(InstallerPayload payload, String minecraftVersion) {
        InstallerPayload.Library agent = payload.agentLibrary()
                .orElseThrow(() -> new IllegalArgumentException(
                        "The installer has no Java agent library; a Prism Launcher instance needs it (ADR-0024)"));
        JsonArray jvm = new JsonArray();
        jvm.add("-Dplexus.launchTarget=client");
        // Prism replaces ${library_directory} with the absolute path of its library cache, where the library below
        // lands.
        jvm.add("-javaagent:${library_directory}/" + agent.path());

        JsonArray libraries = new JsonArray();
        for (InstallerPayload.Library library : payload.libraries()) {
            JsonObject artifact = new JsonObject();
            artifact.addProperty("path", library.path());
            artifact.addProperty("sha1", library.sha1());
            artifact.addProperty("size", library.size());
            artifact.addProperty("url", downloadUrl(library));
            JsonObject downloads = new JsonObject();
            downloads.add("artifact", artifact);
            JsonObject entry = new JsonObject();
            entry.add("downloads", downloads);
            entry.addProperty("name", library.name());
            libraries.add(entry);
        }

        JsonObject root = new JsonObject();
        root.add("+jvmArgs", jvm);
        root.addProperty("formatVersion", 1);
        root.add("libraries", libraries);
        root.addProperty("mainClass", payload.mainClass());
        root.addProperty("name", COMPONENT_NAME);
        root.add("requires", minecraftRequirement(minecraftVersion));
        root.addProperty("uid", COMPONENT_UID);
        root.addProperty("version", payload.plexusVersion());
        return root;
    }

    /** A marker's file holds only what Prism's own "Add Empty" writes, so nothing of it reaches the launch. */
    private static JsonObject marker(ModDownloadMarker marker) {
        JsonObject root = new JsonObject();
        root.addProperty("formatVersion", 1);
        root.addProperty("name", marker.name());
        root.addProperty("uid", marker.uid());
        root.addProperty("version", MARKER_VERSION);
        return root;
    }

    /** Plexus Mod Loader's jars from its own repository, every other jar from Maven Central. */
    static String downloadUrl(InstallerPayload.Library library) {
        String group = library.name().substring(0, Math.max(0, library.name().indexOf(':')));
        boolean plexus = group.equals(COMPONENT_UID) || group.startsWith(COMPONENT_UID + ".");
        return (plexus ? PLEXUS_MAVEN : MAVEN_CENTRAL) + library.path();
    }

    private static JsonArray minecraftRequirement(String minecraftVersion) {
        JsonObject requirement = new JsonObject();
        requirement.addProperty("equals", minecraftVersion);
        requirement.addProperty("uid", "net.minecraft");
        JsonArray requires = new JsonArray();
        requires.add(requirement);
        return requires;
    }
}
