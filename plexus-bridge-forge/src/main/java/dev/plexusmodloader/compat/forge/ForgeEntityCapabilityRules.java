package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.HeadHookResult;
import dev.plexusmodloader.internal.transform.InvokeHookAtCall;
import dev.plexusmodloader.internal.transform.InvokeHookAtHead;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.MethodTransformAction;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051 84): where NeoForge's game calls the adapter that keeps Forge's entity capabilities
 * ({@value #ADAPTER}), as MinecraftForge's patched {@code Entity} does: they are saved and loaded with the entity,
 * invalidated when it is removed and valid again when it is revived. Also the type of Forge's {@code CapabilityToken}s,
 * whose {@code getType} Forge's own loader writes into each subclass; the adapter reads the same name from the generic
 * signature.
 *
 * <p>{@link #missing} confirms before launch that the patched game the host runs has each call once; otherwise the mods
 * that use capabilities are left out ({@code PLEXUS-COMPAT-229}).
 *
 * <p>Thread: stateless.
 */
final class ForgeEntityCapabilityRules {

    static final String ADAPTER = "EntityCapabilitiesAdapter";

    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String REASON = "(Lnet/minecraft/world/entity/Entity$RemovalReason;)V";
    private static final String OUTPUT = "(Lnet/minecraft/world/level/storage/ValueOutput;)V";
    private static final String INPUT = "(Lnet/minecraft/world/level/storage/ValueInput;)V";

    /**
     * A hook at the one call of {@code invoked} in {@code method}, both of {@code Entity}, ordered {@code after} the
     * rules Plexus Mod Loader has on the same method; without an order the planner turns off both.
     */
    private record Place(
            String method,
            String invoked,
            String descriptor,
            InvokeHookAtCall.Timing timing,
            String hook,
            List<String> after) {}

    private static final List<Place> PLACES = List.of(
            new Place(
                    "saveWithoutId",
                    "addAdditionalSaveData",
                    OUTPUT,
                    InvokeHookAtCall.Timing.BEFORE,
                    "save",
                    List.of("plexus:entity_data_save")),
            new Place(
                    "load",
                    "readAdditionalSaveData",
                    INPUT,
                    InvokeHookAtCall.Timing.BEFORE,
                    "load",
                    List.of("plexus:entity_data_load")),
            new Place("remove", "setRemoved", REASON, InvokeHookAtCall.Timing.AFTER, "removed", List.of()),
            new Place("revive", "unsetRemoved", "()V", InvokeHookAtCall.Timing.AFTER, "revived", List.of()));

    private static final MethodTarget TOKEN_TYPE = new MethodTarget(
            "net/minecraftforge/common/capabilities/CapabilityToken", "getType", "()Ljava/lang/String;");

    private ForgeEntityCapabilityRules() {}

    static List<TransformRuleDefinition> rules(String gameVersion) {
        String adapter = ForgeAdapterCheck.PACKAGE + ADAPTER;
        List<TransformRuleDefinition> rules = new ArrayList<>();
        for (Place place : PLACES) {
            rules.add(rule(
                    gameVersion,
                    "plexus:forge_entity_capabilities_" + place.hook(),
                    new MethodTarget(ENTITY, place.method(), place.descriptor()),
                    new InvokeHookAtCall(
                            new MethodTarget(ENTITY, place.invoked(), place.descriptor()),
                            0,
                            place.timing(),
                            adapter,
                            place.hook()),
                    place.after()));
        }
        rules.add(rule(
                gameVersion,
                "plexus:forge_capability_token_type",
                TOKEN_TYPE,
                new InvokeHookAtHead(adapter, "tokenType", HeadHookResult.RETURN_IF_NON_NULL),
                List.of()));
        return rules;
    }

    private static TransformRuleDefinition rule(
            String gameVersion, String id, MethodTarget target, MethodTransformAction action, List<String> after) {
        return new TransformRuleDefinition(
                id,
                "plexus",
                gameVersion,
                Set.of(GameSide.CLIENT, GameSide.DEDICATED_SERVER),
                target,
                action,
                TransformFailurePolicy.DISABLE_RULE,
                after);
    }

    /**
     * The calls of {@link #PLACES} that the patched {@code gameJar}'s {@code Entity} does not have exactly once.
     *
     * @throws IOException when the jar or the class cannot be read
     */
    static List<String> missing(Path gameJar) throws IOException {
        ClassModel entity;
        try (JarFile jar = new JarFile(gameJar.toFile())) {
            JarEntry entry = jar.getJarEntry(ENTITY + ".class");
            if (entry == null) {
                return List.of(ENTITY);
            }
            try (InputStream input = jar.getInputStream(entry)) {
                entity = ClassFile.of().parse(input.readAllBytes());
            }
        }
        List<String> missing = new ArrayList<>();
        for (Place place : PLACES) {
            long calls = entity.methods().stream()
                    .filter(method -> method.methodName().equalsString(place.method())
                            && method.methodType().equalsString(place.descriptor()))
                    .flatMap(method -> method.code().stream())
                    .flatMap(code -> code.elementStream())
                    .filter(element -> element instanceof InvokeInstruction invoke
                            && invoke.owner().asInternalName().equals(ENTITY)
                            && invoke.name().equalsString(place.invoked())
                            && invoke.type().equalsString(place.descriptor()))
                    .count();
            if (calls != 1) {
                missing.add("Entity." + place.method() + " calls " + place.invoked() + " " + calls + " times");
            }
        }
        return missing;
    }
}
