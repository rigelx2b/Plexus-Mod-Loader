package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Forge on NeoForge: every Forge class name the NeoForge host renames to NeoForge's as a Forge mod's classes load: the
 * fluid classes ({@link ForgeFluidTypes}, ADR-0051 72) and the key mapping classes (ADR-0051 78). NeoForge's patch gives
 * {@code KeyMapping} the same members as Forge's, with its own {@code KeyModifier} and {@code IKeyConflictContext}, so a
 * Forge mod's calls link only with those names. NeoForge's {@code KeyModifier} names two of Forge's static methods
 * otherwise ({@code getModifier}, {@code getValues}; {@code javap}, Forge {@code 26.2-65.1.9}, NeoForge {@code
 * 26.2.0.95}); a mod that calls one does not link and is left out before launch.
 *
 * <p>Forge's {@code IForgeServerPlayer} becomes Minecraft's {@code ServerPlayer} (ADR-0051 101): MinecraftForge's patch
 * makes every server player one, NeoForge's does not, so a mod's {@code instanceof} and casts test the player itself;
 * its two {@code openMenu} methods are answered by an adapter ({@link ForgeMemberCalls}).
 *
 * <p>Also calls whose last argument the host drops ({@link #withoutLastArgument}): Forge's block model methods that take
 * a {@code ModelData} last, whose bodies in Forge's extension interface drop it and call the vanilla method, and
 * Forge's {@code KeyMapping} constructors with a sort order last (ADR-0051 89).
 *
 * <p>Thread: immutable.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class ForgeClassRenames {

    private static final String FORGE_KEYS = "net/minecraftforge/client/settings/";
    private static final String NEOFORGE_KEYS = "net/neoforged/neoforge/client/settings/";

    /** Forge's class name to NeoForge's, internal names. */
    public static final Map<String, String> CLASSES = classes();

    /** The vanilla block model interface Forge's patch adds the {@code ModelData} methods to. */
    private static final String BLOCK_STATE_MODEL = "net/minecraft/client/renderer/block/dispatch/BlockStateModel";

    /** Forge's model data class (internal name). */
    public static final String MODEL_DATA = "net/minecraftforge/client/model/data/ModelData";

    private static final String MODEL_DATA_LAST = "L" + MODEL_DATA + ";)";

    private ForgeClassRenames() {}

    /** {@code KeyMapping}, whose constructors MinecraftForge's patch gives a sort order last. */
    private static final String KEY_MAPPING = "net/minecraft/client/KeyMapping";

    /** The constructors of {@code KeyMapping} that Forge has with a sort order last, and NeoForge has without it. */
    private static final java.util.Set<String> KEY_MAPPING_WITH_ORDER = java.util.Set.of(
            "(Ljava/lang/String;L" + FORGE_KEYS
                    + "IKeyConflictContext;Lcom/mojang/blaze3d/platform/InputConstants$Type;"
                    + "ILnet/minecraft/client/KeyMapping$Category;I)V",
            "(Ljava/lang/String;L" + FORGE_KEYS + "IKeyConflictContext;Lcom/mojang/blaze3d/platform/InputConstants$Key;"
                    + "Lnet/minecraft/client/KeyMapping$Category;I)V",
            "(Ljava/lang/String;L" + FORGE_KEYS + "IKeyConflictContext;L" + FORGE_KEYS + "KeyModifier;"
                    + "Lcom/mojang/blaze3d/platform/InputConstants$Type;ILnet/minecraft/client/KeyMapping$Category;I)V",
            "(Ljava/lang/String;L" + FORGE_KEYS + "IKeyConflictContext;L" + FORGE_KEYS + "KeyModifier;"
                    + "Lcom/mojang/blaze3d/platform/InputConstants$Key;Lnet/minecraft/client/KeyMapping$Category;I)V");

    /**
     * The descriptor for a Forge mod's call {@code owner.name descriptor} whose last argument the host drops (a
     * reference or an {@code int}, one stack slot either way) before the call; empty for any other call. The descriptor
     * is the one before the Forge key classes are renamed.
     *
     * <ul>
     *   <li>A block model method MinecraftForge adds with the model data last: the vanilla method. Only a model class of
     *       a Forge mod could read the data, and the scope check leaves such a mod out.
     *   <li>A {@code KeyMapping} constructor with a sort order last (ADR-0051 89): NeoForge's has the same arguments
     *       without it and sorts the mapping with order 0. MinecraftForge sorts a category's mappings by that order and
     *       then by name; here they sort by name. {@code javap}, Forge {@code 26.2-65.1.9}, NeoForge {@code 26.2.0.95}.
     * </ul>
     */
    public static Optional<String> withoutLastArgument(String owner, String name, String descriptor) {
        if (owner.equals(KEY_MAPPING) && name.equals("<init>") && KEY_MAPPING_WITH_ORDER.contains(descriptor)) {
            return Optional.of(descriptor.substring(0, descriptor.length() - "I)V".length()) + ")V");
        }
        if (!owner.equals(BLOCK_STATE_MODEL)
                || !(name.equals("collectParts") || name.equals("particleMaterial"))
                || !descriptor.contains(MODEL_DATA_LAST)) {
            return Optional.empty();
        }
        return Optional.of(descriptor.replace(MODEL_DATA_LAST, ")"));
    }

    private static Map<String, String> classes() {
        Map<String, String> classes = new HashMap<>(ForgeFluidTypes.CLASSES);
        for (String name : new String[] {"KeyModifier", "IKeyConflictContext", "KeyConflictContext"}) {
            classes.put(FORGE_KEYS + name, NEOFORGE_KEYS + name);
        }
        // ADR-0051 101: Forge's server player extension, which NeoForge's ServerPlayer does not implement; its menu
        // calls go to an adapter (ForgeMemberCalls).
        classes.put(ForgeMemberCalls.SERVER_PLAYER_EXTENSION, "net/minecraft/server/level/ServerPlayer");
        return Map.copyOf(classes);
    }
}
