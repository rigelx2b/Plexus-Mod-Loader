package dev.voidmodloader.game.layer.v26_2;

import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.game.version.layer.NativeDeclarations.ReloadListenerDeclaration;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the JSON files that mods asked for while the game reloads its packs (in the background), and
 * hands them to the mods on the thread that applies reloads (server or client thread).
 */
public final class ModReloadListener
        extends SimplePreparableReloadListener<Map<ReloadListenerDeclaration, Map<ResourceId, String>>> {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");

    private final List<ReloadListenerDeclaration> declarations;

    public ModReloadListener(List<ReloadListenerDeclaration> declarations) {
        this.declarations = List.copyOf(declarations);
    }

    @Override
    protected Map<ReloadListenerDeclaration, Map<ResourceId, String>> prepare(
            ResourceManager manager, ProfilerFiller profiler) {
        Map<ReloadListenerDeclaration, Map<ResourceId, String>> files = new LinkedHashMap<>();
        for (ReloadListenerDeclaration declaration : declarations) {
            Map<ResourceId, String> found = new TreeMap<>((a, b) -> a.toString().compareTo(b.toString()));
            String prefix = declaration.directory() + "/";
            manager.listResources(declaration.directory(), id -> id.getPath().endsWith(".json"))
                    .forEach((Identifier id, Resource resource) -> {
                        String path = id.getPath()
                                .substring(prefix.length(), id.getPath().length() - ".json".length());
                        found.put(ResourceId.of(id.getNamespace(), path), read(resource, id));
                    });
            files.put(declaration, found);
        }
        return files;
    }

    private static String read(Resource resource, Identifier id) {
        try (Reader reader = resource.openAsReader()) {
            StringBuilder text = new StringBuilder();
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) >= 0) {
                text.append(buffer, 0, read);
            }
            return text.toString();
        } catch (IOException e) {
            throw new UncheckedIOException("VML-RESOURCE-003 cannot read " + id, e);
        }
    }

    @Override
    protected void apply(
            Map<ReloadListenerDeclaration, Map<ResourceId, String>> files,
            ResourceManager manager,
            ProfilerFiller profiler) {
        files.forEach((declaration, found) -> {
            try {
                declaration.listener().onReload(Map.copyOf(found));
            } catch (RuntimeException e) {
                LOGGER.error(
                        "[VML] VML-RESOURCE-003 reload listener of {} for {} failed",
                        declaration.ownerModId(),
                        declaration.directory(),
                        e);
            }
        });
    }
}
