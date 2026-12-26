package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Forge on NeoForge (ADR-0051 85): Forge mods nest Forge's build of MixinExtras, as MinecraftForge has none; NeoForge
 * nests its own, whose module has the same name and packages, and FML cannot load both. The classes are the same library,
 * so NeoForge's serves the Forge mod: the host gives FML the mod's jar without its jar-in-jar file, when MixinExtras is
 * all it nests.
 *
 * <p>Thread: stateless.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class ForgeNestedMixinExtras {

    /** The jar-in-jar file, as Forge and NeoForge name it. */
    public static final String METADATA = "META-INF/jarjar/metadata.json";

    /** Forge's build, as its jar-in-jar identifier names it. */
    public static final String FORGE_ARTIFACT = "io.github.llamalad7:mixinextras-forge";

    /** NeoForge's build. */
    public static final String NEOFORGE_ARTIFACT = "io.github.llamalad7:mixinextras-neoforge";

    private static final Pattern PATH = Pattern.compile("\"path\"\\s*:\\s*\"([^\"]*)\"");

    private ForgeNestedMixinExtras() {}

    /**
     * Whether {@code jar}'s jar-in-jar file names one jar, Forge's MixinExtras.
     *
     * @throws IOException when the jar cannot be read
     */
    public static boolean onlyNested(Path jar) throws IOException {
        try (JarFile file = new JarFile(jar.toFile())) {
            return onlyNested(file);
        }
    }

    /** As {@link #onlyNested(Path)}. */
    public static boolean onlyNested(JarFile jar) throws IOException {
        JarEntry entry = jar.getJarEntry(METADATA);
        if (entry == null) {
            return false;
        }
        String text;
        try (InputStream input = jar.getInputStream(entry)) {
            text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher paths = PATH.matcher(text);
        int count = 0;
        boolean mixinExtras = false;
        while (paths.find()) {
            count++;
            String name = paths.group(1).substring(paths.group(1).lastIndexOf('/') + 1);
            mixinExtras = name.startsWith("mixinextras-forge-");
        }
        return count == 1 && mixinExtras;
    }
}
