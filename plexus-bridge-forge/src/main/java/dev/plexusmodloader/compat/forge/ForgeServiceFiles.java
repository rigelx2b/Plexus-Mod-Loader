package dev.plexusmodloader.compat.forge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051 44): the service provider files of a Forge mod jar that name no class the jar has. A mod
 * that relocates a library it carries (spark's {@code net.kyori.adventure}, moved to {@code me.lucko.spark.lib}) can keep
 * the library's service files under their old names, naming classes that are no longer there. Forge's securemodules
 * builds the jar's module from those files as written ({@code ModuleDescriptor.Builder.provides}, which adds the named
 * package without looking for the class), so the mod runs on MinecraftForge; NeoForge's FML refuses the jar when it
 * scans the module ({@code ModuleDescriptorFactory.parseServiceFile}: "contains service that is not in this Jar file")
 * and stops the game. FML gets such a jar without those files, as it gets one without its copies of the host's classes
 * (ADR-0051 35). Code that looks a service up under a name only these files give finds nothing on either loader: on
 * MinecraftForge the provider class it would load is not there.
 *
 * <p>A file that names some classes the jar has and some it does not is kept; FML still refuses that jar.
 *
 * <p>Thread: stateless.
 */
final class ForgeServiceFiles {

    static final String SERVICES = "META-INF/services/";

    private ForgeServiceFiles() {}

    /**
     * The entry names ({@code META-INF/services/<service>}) of {@code jar}'s service provider files whose every provider
     * class is missing from the jar; empty when there are none.
     *
     * @throws IOException when the jar cannot be read
     */
    static Set<String> unprovided(Path jar) throws IOException {
        Set<String> found = new TreeSet<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            for (JarEntry entry : Collections.list(file.entries())) {
                String name = entry.getName();
                if (!name.startsWith(SERVICES) || entry.isDirectory() || name.indexOf('/', SERVICES.length()) >= 0) {
                    continue;
                }
                List<String> providers;
                try (InputStream input = file.getInputStream(entry)) {
                    providers = providers(new String(input.readAllBytes(), StandardCharsets.UTF_8));
                }
                if (!providers.isEmpty()
                        && providers.stream()
                                .noneMatch(
                                        provider -> file.getJarEntry(provider.replace('.', '/') + ".class") != null)) {
                    found.add(name);
                }
            }
        }
        return found;
    }

    /** The provider class names of a service provider file: one per line, without {@code #} comments. */
    static List<String> providers(String text) {
        List<String> providers = new ArrayList<>();
        for (String line : text.split("\\R")) {
            int comment = line.indexOf('#');
            String provider = (comment >= 0 ? line.substring(0, comment) : line).strip();
            if (!provider.isEmpty()) {
                providers.add(provider);
            }
        }
        return providers;
    }
}
