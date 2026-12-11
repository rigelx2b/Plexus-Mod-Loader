package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.RedirectCall;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.reflect.AccessFlag;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051 decision 63): Forge's {@code ForgeHooksClient.registerLayerDefinition(ModelLayerLocation,
 * Supplier)} puts the pair in Forge's own map with one {@code Map.put}; only MinecraftForge's patched {@code
 * LayerDefinitions.createRoots} reads that map ({@code ForgeHooksClient.loadLayerDefinitions}). NeoForge's patched
 * {@code createRoots} reads NeoForge's map of the same kind ({@code ClientHooks.loadLayerDefinitions}) at the same point,
 * just before the builder is built. The rule ({@link #rule}) redirects Forge's put to the game layer's {@code
 * client/ForgeLayerDefinitionHooks.put}, which hands the pair to the host for NeoForge's map.
 *
 * <p>Checked with {@code javap -c}: Forge 26.1-62.0.9, 26.1.1-63.0.2, 26.1.2-64.1.5, 26.2-65.1.5 and 26.3-66.1.0
 * universal jars have the method with exactly that one call; the patched client jars of those Forge releases and of
 * NeoForge 26.1.0.19-beta, 26.1.1.15-beta, 26.1.2.122, 26.2.0.93 and 26.3.0.98 call their loader's {@code
 * loadLayerDefinitions(builder)} in {@code createRoots} right before {@code ImmutableMap$Builder.build()}; both loaders'
 * {@code loadLayerDefinitions} put each entry's {@code supplier.get()} in the builder. The pre-launch check ({@link
 * #missing(Path, Path)}) confirms the call, and NeoForge's method the host calls, for the jars the host runs; the rule's
 * own failure policy only disables it, so when the check fails the Forge mods that name {@code ForgeHooksClient} are
 * left out instead ({@code PLEXUS-COMPAT-229}).
 *
 * <p>Thread: stateless.
 */
final class ForgeLayerDefinitionRules {

    static final String HOOKS_CLASS = "net/minecraftforge/client/ForgeHooksClient";
    static final String NEOFORGE_HOOKS_CLASS = "net/neoforged/neoforge/client/ClientHooks";

    static final ForgeNetworkRules.Redirect REDIRECT = new ForgeNetworkRules.Redirect(
            "plexus:forge_layer_definition_register",
            new MethodTarget(
                    HOOKS_CLASS,
                    "registerLayerDefinition",
                    "(Lnet/minecraft/client/model/geom/ModelLayerLocation;Ljava/util/function/Supplier;)V"),
            new MethodTarget("java/util/Map", "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
            "client/ForgeLayerDefinitionHooks",
            "put",
            Set.of(GameSide.CLIENT));

    private ForgeLayerDefinitionRules() {}

    /** The rule for {@code gameVersion}, with its hook in {@code gameLayerPackage}'s {@code client} package. */
    static TransformRuleDefinition rule(String gameVersion, String gameLayerPackage) {
        return new TransformRuleDefinition(
                REDIRECT.ruleId(),
                "plexus",
                gameVersion,
                REDIRECT.sides(),
                REDIRECT.method(),
                new RedirectCall(REDIRECT.invoked(), 0, gameLayerPackage + "/" + REDIRECT.hooks(), REDIRECT.hook()),
                TransformFailurePolicy.DISABLE_RULE);
    }

    /**
     * What the two universal jars lack for {@link #rule} and the host: a line when Forge's method does not have exactly
     * one {@code Map.put}, and a line when NeoForge's {@code ClientHooks} has no public static {@code
     * registerLayerDefinition(ModelLayerLocation, Supplier)}. Empty when both fit.
     *
     * @throws IOException when a jar or class cannot be read
     */
    static List<String> missing(Path neoForgeUniversal, Path forgeUniversal) throws IOException {
        List<String> missing = new ArrayList<>(missing(forgeUniversal));
        byte[] hooks = read(neoForgeUniversal, NEOFORGE_HOOKS_CLASS);
        boolean found = hooks != null
                && ClassFile.of().parse(hooks).methods().stream()
                        .anyMatch(method -> method.methodName()
                                        .equalsString(REDIRECT.method().name())
                                && method.methodType()
                                        .equalsString(REDIRECT.method().descriptor())
                                && method.flags().has(AccessFlag.PUBLIC)
                                && method.flags().has(AccessFlag.STATIC));
        if (!found) {
            missing.add(NEOFORGE_HOOKS_CLASS + "." + REDIRECT.method().name()
                    + REDIRECT.method().descriptor() + " is not a public static method of "
                    + neoForgeUniversal.getFileName());
        }
        return missing;
    }

    /**
     * What Forge's {@code universal} jar lacks for {@link #rule}: one line when its method does not have exactly one
     * {@code Map.put}, else empty.
     *
     * @throws IOException when the jar or the class cannot be read
     */
    static List<String> missing(Path universal) throws IOException {
        byte[] bytes = read(universal, HOOKS_CLASS);
        int calls;
        try {
            calls = bytes == null ? -1 : ForgeNetworkRules.calls(bytes, REDIRECT);
        } catch (IllegalArgumentException e) {
            throw new IOException(HOOKS_CLASS + ".class in " + universal.getFileName() + ": " + e, e);
        }
        if (calls == 1) {
            return List.of();
        }
        return List.of(HOOKS_CLASS + "." + REDIRECT.method().name() + " has "
                + (calls < 0 ? "no method" : calls + " call(s)") + " of java/util/Map.put, not 1");
    }

    /** The bytes of class {@code internalName} in {@code jar}, or {@code null} when it has none. */
    private static byte[] read(Path jar, String internalName) throws IOException {
        try (JarFile file = new JarFile(jar.toFile())) {
            JarEntry entry = file.getJarEntry(internalName + ".class");
            if (entry == null) {
                return null;
            }
            try (InputStream input = file.getInputStream(entry)) {
                return input.readAllBytes();
            }
        }
    }
}
