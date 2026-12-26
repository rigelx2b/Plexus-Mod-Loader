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
 * Forge on NeoForge (ADR-0051 decision 66): Forge's {@code IClientItemExtensions.of(Item)} reads the item's extensions
 * with one call of {@code Item.getRenderPropertiesInternal()}, a member of MinecraftForge's patched {@code Item} that
 * NeoForge's patched {@code Item} does not have, so on NeoForge the call fails to link. The rule ({@link #rule})
 * redirects it to the game layer's {@code client/ForgeItemExtensionHooks.renderProperties}, which asks the host for
 * Forge's view of NeoForge's extensions of the item ({@code HostItemExtensions}).
 *
 * <p>Checked with {@code javap -c}: the Forge 26.1-62.0.9, 26.1.1-63.0.2, 26.1.2-64.1.5, 26.2-65.1.5 and 26.3-66.1.0
 * universal jars have the method with exactly that one call, and NeoForge 26.1.0.19-beta, 26.1.1.15-beta, 26.1.2.122,
 * 26.2.0.93 and 26.3.0.98 have the public static {@code IClientItemExtensions.of(Item)} and {@code getFont(ItemStack,
 * FontContext)} the host calls (2026-12-12). The pre-launch check ({@link #missing(Path, Path)}) confirms both for the
 * jars the host runs; when it fails, the Forge mods that name Forge's interface are left out ({@code
 * PLEXUS-COMPAT-229}).
 *
 * <p>Thread: stateless.
 */
final class ForgeItemExtensionRules {

    static final String FORGE_EXTENSIONS = "net/minecraftforge/client/extensions/common/IClientItemExtensions";
    static final String NEOFORGE_EXTENSIONS = "net/neoforged/neoforge/client/extensions/common/IClientItemExtensions";

    static final ForgeNetworkRules.Redirect REDIRECT = new ForgeNetworkRules.Redirect(
            "plexus:forge_item_extensions_of",
            new MethodTarget(FORGE_EXTENSIONS, "of", "(Lnet/minecraft/world/item/Item;)L" + FORGE_EXTENSIONS + ";"),
            new MethodTarget("net/minecraft/world/item/Item", "getRenderPropertiesInternal", "()Ljava/lang/Object;"),
            "client/ForgeItemExtensionHooks",
            "renderProperties",
            Set.of(GameSide.CLIENT));

    private ForgeItemExtensionRules() {}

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
     * What the two universal jars lack for {@link #rule} and the host: a line when Forge's {@code of(Item)} does not have
     * exactly one {@code getRenderPropertiesInternal()} call, and a line for each of NeoForge's public static {@code
     * of(Item)} and public {@code getFont(ItemStack, FontContext)} it does not have. Empty when all fit.
     *
     * @throws IOException when a jar or class cannot be read
     */
    static List<String> missing(Path neoForgeUniversal, Path forgeUniversal) throws IOException {
        List<String> missing = new ArrayList<>();
        byte[] forge = read(forgeUniversal, FORGE_EXTENSIONS);
        int calls;
        try {
            calls = forge == null ? -1 : ForgeNetworkRules.calls(forge, REDIRECT);
        } catch (IllegalArgumentException e) {
            throw new IOException(FORGE_EXTENSIONS + ".class in " + forgeUniversal.getFileName() + ": " + e, e);
        }
        if (calls != 1) {
            missing.add(FORGE_EXTENSIONS + ".of(Item) has " + (calls < 0 ? "no method" : calls + " call(s)")
                    + " of Item.getRenderPropertiesInternal(), not 1");
        }
        byte[] neoForge = read(neoForgeUniversal, NEOFORGE_EXTENSIONS);
        String of = "(Lnet/minecraft/world/item/Item;)L" + NEOFORGE_EXTENSIONS + ";";
        String font = "(Lnet/minecraft/world/item/ItemStack;L" + NEOFORGE_EXTENSIONS
                + "$FontContext;)Lnet/minecraft/client/gui/Font;";
        for (String[] method : List.of(new String[] {"of", of, "static"}, new String[] {"getFont", font, ""})) {
            boolean found = neoForge != null
                    && ClassFile.of().parse(neoForge).methods().stream()
                            .anyMatch(model -> model.methodName().equalsString(method[0])
                                    && model.methodType().equalsString(method[1])
                                    && model.flags().has(AccessFlag.PUBLIC)
                                    && model.flags().has(AccessFlag.STATIC) == !method[2].isEmpty());
            if (!found) {
                missing.add(NEOFORGE_EXTENSIONS + "." + method[0] + method[1] + " is not in "
                        + neoForgeUniversal.getFileName());
            }
        }
        return missing;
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
