package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.HeadHookResult;
import dev.plexusmodloader.internal.transform.InvokeHookAtHead;
import dev.plexusmodloader.internal.transform.InvokeHookBeforeReturn;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.MethodTransformAction;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge: where NeoForge's game calls the adapters that stand in for MinecraftForge's patches of two classes.
 *
 * <ul>
 *   <li>{@code BlockEntity} (ADR-0051 170): its Forge capabilities ({@value #ADAPTER}) are saved and loaded with it, and
 *       invalidated when it is removed.
 *   <li>{@code BlockStateDefinitions} (ADR-0051 169): the definitions Forge mods register for models without a block
 *       ({@value #MODEL_STATES}), on a client.
 * </ul>
 *
 * <p>{@link #missing} confirms before launch that the patched game has each method; without it the mods that need the
 * adapter are left out ({@code PLEXUS-COMPAT-229}).
 *
 * <p>Thread: stateless.
 */
final class ForgeBlockEntityCapabilityRules {

    static final String ADAPTER = "BlockEntityCapabilitiesAdapter";
    static final String MODEL_STATES = "ModelStateDefinitionsAdapter";

    private static final String BLOCK_ENTITY = "net/minecraft/world/level/block/entity/BlockEntity";
    private static final MethodTarget REMOVED = new MethodTarget(BLOCK_ENTITY, "setRemoved", "()V");
    private static final MethodTarget SAVE =
            new MethodTarget(BLOCK_ENTITY, "saveAdditional", "(Lnet/minecraft/world/level/storage/ValueOutput;)V");
    private static final MethodTarget LOAD =
            new MethodTarget(BLOCK_ENTITY, "loadAdditional", "(Lnet/minecraft/world/level/storage/ValueInput;)V");
    private static final MethodTarget STATES = new MethodTarget(
            "net/minecraft/client/resources/model/BlockStateDefinitions",
            "definitionLocationToBlockStateMapper",
            "()Ljava/util/function/Function;");

    /** The methods each adapter is called from. */
    private static final Map<String, List<MethodTarget>> TARGETS =
            Map.of(ADAPTER, List.of(REMOVED, SAVE, LOAD), MODEL_STATES, List.of(STATES));

    private ForgeBlockEntityCapabilityRules() {}

    /** The rules for those of the two adapters that {@code adapters} names. */
    static List<TransformRuleDefinition> rules(String gameVersion, java.util.Collection<String> adapters) {
        List<TransformRuleDefinition> rules = new java.util.ArrayList<>();
        if (adapters.contains(ADAPTER)) {
            Set<GameSide> both = Set.of(GameSide.CLIENT, GameSide.DEDICATED_SERVER);
            rules.add(rule(gameVersion, "removed", REMOVED, atHead("removed"), both));
            rules.add(rule(gameVersion, "save", SAVE, atHead("save"), both));
            rules.add(rule(gameVersion, "load", LOAD, atHead("load"), both));
        }
        if (adapters.contains(MODEL_STATES)) {
            rules.add(rule(
                    gameVersion,
                    "model_states",
                    STATES,
                    new InvokeHookBeforeReturn(ForgeAdapterCheck.PACKAGE + MODEL_STATES, "withRegistered"),
                    Set.of(GameSide.CLIENT)));
        }
        return rules;
    }

    private static MethodTransformAction atHead(String hook) {
        return new InvokeHookAtHead(ForgeAdapterCheck.PACKAGE + ADAPTER, hook, HeadHookResult.CONTINUE);
    }

    private static TransformRuleDefinition rule(
            String gameVersion, String id, MethodTarget target, MethodTransformAction action, Set<GameSide> sides) {
        return new TransformRuleDefinition(
                "plexus:forge_block_entity_" + id,
                "plexus",
                gameVersion,
                sides,
                target,
                action,
                TransformFailurePolicy.DISABLE_RULE,
                List.of());
    }

    /**
     * The methods {@code adapter} is called from that the patched {@code gameJar} does not have; none for any other
     * adapter.
     *
     * @throws IOException when the jar or a class cannot be read
     */
    static List<String> missing(String adapter, Path gameJar) throws IOException {
        List<String> missing = new java.util.ArrayList<>();
        try (JarFile jar = new JarFile(gameJar.toFile())) {
            for (MethodTarget target : TARGETS.getOrDefault(adapter, List.of())) {
                JarEntry entry = jar.getJarEntry(target.ownerInternalName() + ".class");
                if (entry == null || !has(jar, entry, target)) {
                    missing.add(target.ownerInternalName() + "." + target.name() + target.descriptor());
                }
            }
        }
        return missing;
    }

    private static boolean has(JarFile jar, JarEntry entry, MethodTarget target) throws IOException {
        try (InputStream input = jar.getInputStream(entry)) {
            ClassModel model = ClassFile.of().parse(input.readAllBytes());
            return model.methods().stream()
                    .anyMatch(method -> method.methodName().equalsString(target.name())
                            && method.methodType().equalsString(target.descriptor()));
        }
    }
}
