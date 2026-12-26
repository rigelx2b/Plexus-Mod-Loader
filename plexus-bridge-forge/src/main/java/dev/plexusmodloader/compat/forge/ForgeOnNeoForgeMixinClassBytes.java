package dev.plexusmodloader.compat.forge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.plexusmodloader.compat.bridge.ForeignMixinRetarget;
import dev.plexusmodloader.compat.bridge.ForeignMixinRetargets;
import dev.plexusmodloader.compat.bridge.GameClassBytes;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * Forge on NeoForge (ADR-0051 67): the game class loader's class bytes as FML reads them, with the mixin classes of the
 * Forge mods' Mixin configurations passed through {@link ForeignMixinRetargets#apply}, so that NeoForge's Mixin applies
 * an injection after a call NeoForge's patch moved where MinecraftForge's would ({@link ForgeOnNeoForgeMixinRetargets}).
 * Every other class, and every class when no Forge mod runs, is read as it is.
 *
 * <p>The mixin classes are those each Forge mod jar's {@code MixinConfigs} names ({@link ForgeMixinConfigs#registered}):
 * each configuration's {@code package} with its {@code mixins}, {@code client} and {@code server} lists, both sides,
 * since the rewrite only moves an injection whose target class has the rule's shape. Configurations in jars nested in a
 * Forge mod are not read; their mixins are read as they are, as the check before launch reads them.
 *
 * <p>Open (ADR-0026): FML's game layer class loader ({@code PlexusTransformingClassLoader}) reads a class it does not
 * define through {@link GameClassBytes#classBytes}; whether FML 11's Mixin bytecode provider reaches the mixin class
 * through that path, and so reads the rewritten bytes, is to be confirmed by a client run. If it does not, the check
 * before launch lets the mod run and NeoForge's Mixin fails the injection as written.
 *
 * <p>Thread: safe from any thread; the set of names is fixed when it is made.
 */
final class ForgeOnNeoForgeMixinClassBytes implements GameClassBytes {

    private final GameClassBytes classes;
    private final Set<String> mixinClasses;
    private final List<ForeignMixinRetarget> retargets;

    private ForgeOnNeoForgeMixinClassBytes(
            GameClassBytes classes, Set<String> mixinClasses, List<ForeignMixinRetarget> retargets) {
        this.classes = classes;
        this.mixinClasses = Set.copyOf(mixinClasses);
        this.retargets = List.copyOf(retargets);
    }

    /**
     * {@code classes} with the mixin classes of {@code forgeModJars} rewritten by {@code retargets}; {@code classes}
     * itself when there are no Forge mods, no rules or no mixin classes.
     *
     * @throws IOException when a Forge mod jar cannot be read
     */
    static GameClassBytes of(GameClassBytes classes, List<Path> forgeModJars, List<ForeignMixinRetarget> retargets)
            throws IOException {
        if (forgeModJars.isEmpty() || retargets.isEmpty()) {
            return classes;
        }
        Set<String> names = mixinClasses(forgeModJars);
        return names.isEmpty() ? classes : new ForgeOnNeoForgeMixinClassBytes(classes, names, retargets);
    }

    /** The internal names of the mixin classes the Mixin configurations of {@code jars} list, both sides. */
    static Set<String> mixinClasses(List<Path> jars) throws IOException {
        Set<String> names = new HashSet<>();
        for (Path jar : jars) {
            try (JarFile file = new JarFile(jar.toFile())) {
                for (String config : ForgeMixinConfigs.registered(file.getManifest())) {
                    ZipEntry entry = file.getEntry(config);
                    if (entry == null) {
                        // NeoForge's Mixin reports a configuration it cannot find.
                        continue;
                    }
                    JsonObject json;
                    try (InputStream input = file.getInputStream(entry)) {
                        json = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8))
                                .getAsJsonObject();
                    } catch (JsonParseException | IllegalStateException e) {
                        // NeoForge's Mixin reports a configuration it cannot read; there is no class to rewrite.
                        continue;
                    }
                    JsonElement packageName = json.get("package");
                    String mixinPackage =
                            packageName != null && packageName.isJsonPrimitive() ? packageName.getAsString() : "";
                    for (String list : List.of("mixins", "client", "server")) {
                        if (json.get(list) instanceof JsonArray array) {
                            for (JsonElement mixin : array) {
                                if (mixin.isJsonPrimitive()) {
                                    String name = mixinPackage.isEmpty()
                                            ? mixin.getAsString()
                                            : mixinPackage + "." + mixin.getAsString();
                                    names.add(name.replace('.', '/'));
                                }
                            }
                        }
                    }
                }
            }
        }
        return names;
    }

    @Override
    public Optional<byte[]> classBytes(String className) {
        Optional<byte[]> bytes = classes.classBytes(className);
        if (bytes.isEmpty() || !mixinClasses.contains(className.replace('.', '/'))) {
            return bytes;
        }
        // The target classes come from the game class loader as they are, not through this rewrite.
        return Optional.of(ForeignMixinRetargets.apply(bytes.get(), retargets, classes::classBytes));
    }

    @Override
    public boolean isDefined(String className) {
        return classes.isDefined(className);
    }
}
