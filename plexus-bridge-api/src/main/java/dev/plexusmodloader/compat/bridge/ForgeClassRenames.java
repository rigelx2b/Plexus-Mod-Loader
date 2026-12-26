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
 * <p>Forge's resource condition and its context become NeoForge's (ADR-0051 103). Forge's condition tests itself with
 * the context and the ops it was read with, NeoForge's with the context alone; a call of Forge's test is answered by an
 * adapter ({@link ForgeMemberCalls}), and a Forge mod's class that implements Forge's condition implements the adapter's
 * interface in its place ({@link #INTERFACES}), whose default answers NeoForge's test.
 *
 * <p>Forge's menu factory becomes NeoForge's (ADR-0051 105). Both extend vanilla's menu supplier; their {@code create}
 * with a buffer differs only in the buffer's class (Forge's {@code FriendlyByteBuf}, NeoForge's {@code
 * RegistryFriendlyByteBuf}). A class or a lambda of a Forge mod that implemented Forge's factory implements the
 * adapter's interface in its place ({@link #INTERFACES}, {@link #lambdaDescriptor}), whose default passes NeoForge's
 * call on to the mod's {@code create}. A mod's own call of Forge's {@code create} with a buffer does not link.
 *
 * <p>Forge's model data classes become NeoForge's (ADR-0051 111): {@code ModelData}, its {@code Builder}, {@code
 * ModelProperty} and {@code ModelDataManager}. NeoForge's have every public member Forge's have ({@code javap}, Forge
 * {@code 26.2-65.1.9} and {@code 26.3-66.1.12}, NeoForge {@code 26.2.0.95} and {@code 26.3.0.119}), and NeoForge's
 * {@code ClientLevel} has the same {@code getModelDataManager()}.
 *
 * <p>Forge's block model extension becomes the adapter's model interface (ADR-0051 112), which extends {@code
 * BlockStateModel}, and a Forge mod's class that implements {@code BlockStateModel} itself implements that interface in
 * its place ({@link #INTERFACES}): its defaults answer NeoForge's game with the Forge methods. A mod's calls of those
 * methods through {@code BlockStateModel} are answered by an adapter ({@link ForgeMemberCalls}).
 *
 * <p>Also calls whose last argument the host drops ({@link #withoutLastArgument}): Forge's {@code KeyMapping}
 * constructors with a sort order last (ADR-0051 89).
 *
 * <p>Thread: immutable.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class ForgeClassRenames {

    private static final String FORGE_KEYS = "net/minecraftforge/client/settings/";
    private static final String NEOFORGE_KEYS = "net/neoforged/neoforge/client/settings/";
    private static final String FORGE_MODEL_DATA = "net/minecraftforge/client/model/data/";
    private static final String NEOFORGE_MODEL_DATA = "net/neoforged/neoforge/model/data/";

    /** Forge's class name to NeoForge's, internal names. */
    public static final Map<String, String> CLASSES = classes();

    /** The vanilla block model interface Forge's patch adds the {@code ModelData} methods to (internal name). */
    public static final String BLOCK_STATE_MODEL = "net/minecraft/client/renderer/block/dispatch/BlockStateModel";

    /** Forge's model data class (internal name). */
    public static final String MODEL_DATA = "net/minecraftforge/client/model/data/ModelData";

    /** Forge's block model extension, which its patch makes {@code BlockStateModel} extend (internal name). */
    public static final String BLOCK_STATE_MODEL_EXTENSION =
            "net/minecraftforge/client/extensions/IForgeBlockStateModel";

    /** The adapter's block model interface a Forge mod's models implement (ADR-0051 112), internal name. */
    public static final String FORGE_BLOCK_STATE_MODEL = ForgeMemberCalls.ADAPTERS + "ForgeBlockStateModel";

    /** Forge's resource condition (ADR-0051 103), internal name. */
    public static final String CONDITION = "net/minecraftforge/common/crafting/conditions/ICondition";

    /** Forge's condition codec helper, whose {@code getContext} is answered by an adapter (ADR-0051 103). */
    public static final String CONDITION_CODEC = "net/minecraftforge/common/crafting/conditions/ConditionCodec";

    private static final String NEOFORGE_CONDITION = "net/neoforged/neoforge/common/conditions/ICondition";

    /** Forge's menu factory (ADR-0051 105), internal name. */
    public static final String CONTAINER_FACTORY = "net/minecraftforge/network/IContainerFactory";

    private static final String FORGE_WORLD = "net/minecraftforge/common/world/";

    /** Forge's biome modifier (ADR-0051 169), internal name. */
    public static final String BIOME_MODIFIER = FORGE_WORLD + "BiomeModifier";

    /** The builder a biome modifier changes (ADR-0051 169), internal name. */
    public static final String BIOME_BUILDER = FORGE_WORLD + "ModifiableBiomeInfo$BiomeInfo$Builder";

    /** Forge's global loot modifier (ADR-0051 169), internal name. */
    public static final String LOOT_MODIFIER = "net/minecraftforge/common/loot/IGlobalLootModifier";

    /** Forge's fluid handler (ADR-0051 170), internal name. */
    public static final String FLUID_HANDLER = "net/minecraftforge/fluids/capability/IFluidHandler";

    /**
     * Forge interfaces a Forge mod's class implements, to the interface it implements in their place, internal names
     * (ADR-0051 103). The replacement extends the NeoForge class {@link #CLASSES} renames the Forge one to, or for {@code
     * BlockStateModel} (ADR-0051 112) that interface itself; the swap is made before the renaming, in the class's own
     * list of interfaces only.
     */
    public static final Map<String, String> INTERFACES = Map.of(
            BIOME_MODIFIER,
            ForgeMemberCalls.ADAPTERS + "ForgeBiomeModifier",
            LOOT_MODIFIER,
            ForgeMemberCalls.ADAPTERS + "ForgeGlobalLootModifier",
            CONDITION,
            ForgeMemberCalls.ADAPTERS + "ForgeCondition",
            CONTAINER_FACTORY,
            ForgeMemberCalls.ADAPTERS + "ForgeContainerFactory",
            BLOCK_STATE_MODEL,
            FORGE_BLOCK_STATE_MODEL);

    private ForgeClassRenames() {}

    /**
     * {@code interfaces} (internal names, or {@code null}) with each one in {@link #INTERFACES} replaced, and without an
     * interface that the renaming ({@link #CLASSES}) makes the same as one before it: a class that implements both
     * {@code BlockStateModel} and Forge's extension implements the adapter's interface once.
     */
    public static String[] implemented(String[] interfaces) {
        if (interfaces == null) {
            return null;
        }
        java.util.List<String> implemented = new java.util.ArrayList<>();
        java.util.Set<String> renamed = new java.util.HashSet<>();
        for (String face : interfaces) {
            String replaced = INTERFACES.getOrDefault(face, face);
            if (renamed.add(CLASSES.getOrDefault(replaced, replaced))) {
                implemented.add(replaced);
            }
        }
        return implemented.toArray(String[]::new);
    }

    /**
     * The descriptor of a lambda's {@code invokedynamic} (bootstrapped by {@code LambdaMetafactory}) with a returned
     * interface of {@link #INTERFACES} replaced, so that the lambda implements the adapter's interface (ADR-0051 105);
     * {@code descriptor} itself for any other. The descriptor is the one before the Forge classes are renamed. The
     * lambda's own method types stay Forge's, which the adapter's interface declares.
     */
    public static String lambdaDescriptor(String descriptor) {
        int close = descriptor.lastIndexOf(')');
        String returned = descriptor.substring(close + 1);
        if (!returned.startsWith("L") || !returned.endsWith(";")) {
            return descriptor;
        }
        String replacement = INTERFACES.get(returned.substring(1, returned.length() - 1));
        return replacement == null ? descriptor : descriptor.substring(0, close + 1) + "L" + replacement + ";";
    }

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
     *   <li>A {@code KeyMapping} constructor with a sort order last (ADR-0051 89): NeoForge's has the same arguments
     *       without it and sorts the mapping with order 0. MinecraftForge sorts a category's mappings by that order and
     *       then by name; here they sort by name. {@code javap}, Forge {@code 26.2-65.1.9}, NeoForge {@code 26.2.0.95}.
     * </ul>
     */
    public static Optional<String> withoutLastArgument(String owner, String name, String descriptor) {
        if (owner.equals(KEY_MAPPING) && name.equals("<init>") && KEY_MAPPING_WITH_ORDER.contains(descriptor)) {
            return Optional.of(descriptor.substring(0, descriptor.length() - "I)V".length()) + ")V");
        }
        return Optional.empty();
    }

    private static Map<String, String> classes() {
        Map<String, String> classes = new HashMap<>(ForgeFluidTypes.CLASSES);
        for (String name : new String[] {"KeyModifier", "IKeyConflictContext", "KeyConflictContext"}) {
            classes.put(FORGE_KEYS + name, NEOFORGE_KEYS + name);
        }
        // ADR-0051 101: Forge's server player extension, which NeoForge's ServerPlayer does not implement; its menu
        // calls go to an adapter (ForgeMemberCalls).
        classes.put(ForgeMemberCalls.SERVER_PLAYER_EXTENSION, "net/minecraft/server/level/ServerPlayer");
        // ADR-0051 103: Forge's resource condition and its context; Forge's test is answered by an adapter.
        classes.put(CONDITION, NEOFORGE_CONDITION);
        classes.put(CONDITION + "$IContext", NEOFORGE_CONDITION + "$IContext");
        // ADR-0051 105: Forge's menu factory; a mod's class or lambda implements the adapter's interface (INTERFACES).
        classes.put(CONTAINER_FACTORY, "net/neoforged/neoforge/network/IContainerFactory");
        // ADR-0051 158: a mod's item that lists Forge's item extension itself. NeoForge's Item has its own extension
        // with
        // defaults of the same methods; implementing both would make each such call ambiguous. The link check reads the
        // renamed class, so a Forge-only method called through the interface is still reported.
        classes.put(
                "net/minecraftforge/common/extensions/IForgeItem",
                "net/neoforged/neoforge/common/extensions/IItemExtension");
        // ADR-0051 111: Forge's model data, its builder and property, and its manager; NeoForge's have every public
        // member Forge's have. The manager's lookups keep ADR-0051 89's answers (ForgeMemberCalls).
        for (String name : new String[] {"ModelData", "ModelData$Builder", "ModelProperty", "ModelDataManager"}) {
            classes.put(FORGE_MODEL_DATA + name, NEOFORGE_MODEL_DATA + name);
        }
        // ADR-0051 169: Forge's biome modifier, its phases and builders, and its global loot modifier; a mod's class
        // implements the adapter's interface (INTERFACES) or extends the adapter's loot modifier.
        for (String name : new String[] {
            "BiomeModifier",
            "BiomeModifier$Phase",
            "ModifiableBiomeInfo",
            "ModifiableBiomeInfo$BiomeInfo",
            "ModifiableBiomeInfo$BiomeInfo$Builder",
            "ClimateSettingsBuilder",
            "BiomeSpecialEffectsBuilder",
            "MobSpawnSettingsBuilder"
        }) {
            classes.put(FORGE_WORLD + name, "net/neoforged/neoforge/common/world/" + name);
        }
        classes.put(LOOT_MODIFIER, "net/neoforged/neoforge/common/loot/IGlobalLootModifier");
        classes.put("net/minecraftforge/common/loot/LootModifier", ForgeMemberCalls.ADAPTERS + "ForgeLootModifier");
        // ADR-0051 170: Forge's fluid handler, whose own methods name Forge's fluid stack.
        classes.put(FLUID_HANDLER, ForgeMemberCalls.ADAPTERS + "ForgeFluidHandler");
        classes.put(FLUID_HANDLER + "$FluidAction", ForgeMemberCalls.ADAPTERS + "ForgeFluidHandler$FluidAction");
        // ADR-0051 112: Forge's block model extension, as the adapter's interface that answers NeoForge's game.
        classes.put(BLOCK_STATE_MODEL_EXTENSION, FORGE_BLOCK_STATE_MODEL);
        return Map.copyOf(classes);
    }
}
