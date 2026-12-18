package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Forge on NeoForge (ADR-0051 84): methods MinecraftForge's patches add to Minecraft classes that NeoForge's game has
 * nothing like, answered by a static method of an adapter ({@code plexus-forge-on-neoforge-v26_2}). As the Forge mods'
 * classes load, the NeoForge host turns each such call into a call of the adapter's method with the receiver first; the
 * pre-launch link check reads the same classes with the same change ({@code ForgeFluidRenames} in the Forge bridge).
 * Members NeoForge has under another name are in {@link ForgePatchMembers}.
 *
 * <p>A call names the class of its receiver as the mod's compiler saw it, so each entry lists the Minecraft classes mods
 * name; a call through any other class does not link, and the mod is left out before launch.
 *
 * <p>Thread: immutable.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class ForgeMemberCalls {

    /** The package of the adapters, as an internal name with its last slash. */
    public static final String ADAPTERS = "dev/plexusmodloader/compat/forge/adapter/";

    /**
     * The static method that answers a call.
     *
     * @param owner the adapter's internal name
     * @param name the method's name
     * @param descriptor its descriptor: the receiver's type, then the call's parameters
     */
    public record Answer(String owner, String name, String descriptor) {}

    private static final String CAPABILITY = "Lnet/minecraftforge/common/capabilities/Capability;";
    private static final String OPTIONAL = "Lnet/minecraftforge/common/util/LazyOptional;";
    private static final String DIRECTION = "Lnet/minecraft/core/Direction;";

    /** The entity classes through which mods call what Forge's patch adds to {@code Entity}. */
    private static final List<String> ENTITIES = List.of(
            "net/minecraft/world/entity/Entity",
            "net/minecraft/world/entity/LivingEntity",
            "net/minecraft/world/entity/Mob",
            "net/minecraft/world/entity/PathfinderMob",
            "net/minecraft/world/entity/AgeableMob",
            "net/minecraft/world/entity/animal/Animal",
            "net/minecraft/world/entity/player/Player",
            "net/minecraft/server/level/ServerPlayer",
            "net/minecraft/client/player/AbstractClientPlayer",
            "net/minecraft/client/player/LocalPlayer");

    private static final Map<String, Answer> ANSWERS = answers();

    /** The classes whose calls may be answered, by internal name. */
    public static final Set<String> OWNERS = owners();

    private ForgeMemberCalls() {}

    /** The adapter's method for the instance call {@code owner.name descriptor}; empty for any other call. */
    public static Optional<Answer> answer(String owner, String name, String descriptor) {
        return Optional.ofNullable(ANSWERS.get(owner + "." + name + descriptor));
    }

    private static Map<String, Answer> answers() {
        Map<String, Answer> answers = new HashMap<>();
        String capabilities = "EntityCapabilitiesAdapter";
        add(answers, ENTITIES, "getCapability", "(" + CAPABILITY + ")" + OPTIONAL, capabilities);
        add(answers, ENTITIES, "getCapability", "(" + CAPABILITY + DIRECTION + ")" + OPTIONAL, capabilities);
        add(answers, ENTITIES, "invalidateCaps", "()V", capabilities);
        add(answers, ENTITIES, "reviveCaps", "()V", capabilities);
        return Map.copyOf(answers);
    }

    /** {@code name} called through any of {@code owners}, which extend the first, answered by the adapter's method of that name. */
    private static void add(
            Map<String, Answer> answers, List<String> owners, String name, String descriptor, String adapter) {
        Answer answer = new Answer(ADAPTERS + adapter, name, "(L" + owners.getFirst() + ";" + descriptor.substring(1));
        owners.forEach(owner -> answers.put(owner + "." + name + descriptor, answer));
    }

    private static Set<String> owners() {
        List<String> owners = new ArrayList<>();
        ANSWERS.keySet().forEach(call -> owners.add(call.substring(0, call.indexOf('.'))));
        return Set.copyOf(owners);
    }
}
