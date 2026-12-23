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

    /**
     * Forge's server player extension (ADR-0051 101), renamed to {@code ServerPlayer} ({@link ForgeClassRenames}); its
     * {@code openMenu} methods return nothing on Forge and an {@code OptionalInt} on NeoForge.
     */
    public static final String SERVER_PLAYER_EXTENSION = "net/minecraftforge/common/extensions/IForgeServerPlayer";

    /** Forge Config API Port's registry of NeoForge configs (ADR-0051 90). */
    public static final String CONFIG_REGISTRY = "fuzs/forgeconfigapiport/forge/api/v5/NeoForgeConfigRegistry";

    /** The Minecraft classes, and Forge's, that the calls of ADR-0051 89 name, as markers of the classes to read too. */
    public static final String LIQUID_BLOCK = "net/minecraft/world/level/block/LiquidBlock";

    public static final String CLIENT_LEVEL = "net/minecraft/client/multiplayer/ClientLevel";

    private static final String MODEL_DATA_MANAGER = "net/minecraftforge/client/model/data/ModelDataManager";

    /** {@code BlockState}, whose {@code getAppearance} Forge's patch adds with a {@code BlockAndTintGetter} (ADR-0051 113). */
    private static final String BLOCK_STATE = "net/minecraft/world/level/block/state/BlockState";

    /** The name of that method, also a marker of the classes to read ({@code ForgeFluidRenames}). */
    public static final String APPEARANCE = "getAppearance";

    /** The adapter answering Forge's block model methods (ADR-0051 112). */
    private static final String MODELS = "BlockModelsAdapter";

    /** {@code BlockEntity}, which MinecraftForge's patch makes a capability provider (ADR-0051 170). */
    public static final String BLOCK_ENTITY = "net/minecraft/world/level/block/entity/BlockEntity";

    private static final Map<String, Answer> ANSWERS = answers();

    private static final String REGISTRY_OBJECT = "Lnet/minecraftforge/registries/RegistryObject;";

    /**
     * Static fields of Forge classes the NeoForge game has nothing like, read through an adapter's method without
     * arguments that returns the field's type (ADR-0051 88): Forge's {@code ForgeMod} fluid types, whose class must not
     * initialize next to NeoForge, and the holder of Forge's fluid type registry; and the holder and key of Forge's
     * condition codec registry (ADR-0051 103), as NeoForge's.
     */
    private static final Map<String, Answer> FIELDS = fields();

    private static final String FLUID_EXTENSIONS =
            "net/minecraftforge/client/extensions/common/IClientFluidTypeExtensions";

    /**
     * Static methods of Forge classes whose bodies do not link next to NeoForge, answered by an adapter's static method
     * of the same descriptor (ADR-0051 88): Forge's {@code IClientFluidTypeExtensions.of}, which reads the extensions
     * MinecraftForge's {@code FluidType} keeps and NeoForge's does not.
     */
    private static final Map<String, Answer> STATICS = statics();

    /** The classes whose calls may be answered, by internal name. */
    public static final Set<String> OWNERS = owners();

    /**
     * The classes whose static fields ({@link #field}) or static methods ({@link #staticCall}) may be answered, by
     * internal name.
     */
    public static final Set<String> STATIC_OWNERS = Set.of(
            "net/minecraftforge/common/ForgeMod",
            "net/minecraftforge/registries/ForgeRegistries",
            "net/minecraftforge/event/ForgeEventFactory",
            "net/minecraftforge/fluids/FluidUtil",
            FLUID_EXTENSIONS,
            ForgeClassRenames.CONDITION_CODEC);

    private ForgeMemberCalls() {}

    /** The adapter's method for the instance call {@code owner.name descriptor}; empty for any other call. */
    public static Optional<Answer> answer(String owner, String name, String descriptor) {
        return Optional.ofNullable(ANSWERS.get(owner + "." + name + descriptor));
    }

    /**
     * The adapter's method for the static field read {@code getstatic owner.name descriptor}: a static method without
     * arguments that returns the field's value; empty for any other field.
     */
    public static Optional<Answer> field(String owner, String name, String descriptor) {
        return Optional.ofNullable(FIELDS.get(owner + "." + name + descriptor));
    }

    /**
     * The adapter's method for the static call {@code invokestatic owner.name descriptor}, of the same descriptor; empty
     * for any other call.
     */
    public static Optional<Answer> staticCall(String owner, String name, String descriptor) {
        return Optional.ofNullable(STATICS.get(owner + "." + name + descriptor));
    }

    private static Map<String, Answer> fields() {
        Map<String, Answer> fields = new HashMap<>();
        String registries = "net/minecraftforge/registries/ForgeRegistries";
        String holder = "Lnet/minecraftforge/registries/DeferredRegister$RegistryHolder;";
        String key = "Lnet/minecraft/resources/ResourceKey;";
        String mod = "net/minecraftforge/common/ForgeMod";
        field(fields, mod, "EMPTY_TYPE", REGISTRY_OBJECT, "FluidTypesAdapter", "emptyType");
        field(fields, mod, "WATER_TYPE", REGISTRY_OBJECT, "FluidTypesAdapter", "waterType");
        field(fields, mod, "LAVA_TYPE", REGISTRY_OBJECT, "FluidTypesAdapter", "lavaType");
        field(fields, registries, "FLUID_TYPES", holder, "FluidTypesAdapter", "fluidTypes");
        // ADR-0051 103: Forge's own condition codec registry, read as NeoForge's.
        field(fields, registries, "CONDITION_SERIALIZERS", holder, "ConditionsAdapter", "conditionSerializers");
        field(
                fields,
                registries + "$Keys",
                "CONDITION_SERIALIZERS",
                key,
                "ConditionsAdapter",
                "conditionSerializersKey");
        // ADR-0051 169: Forge's biome and loot modifier codec registries, read as NeoForge's.
        String data = "DataModifiersAdapter";
        String loot = "GLOBAL_LOOT_MODIFIER_SERIALIZERS";
        field(fields, registries, loot, holder, data, "lootModifierSerializers");
        field(fields, registries + "$Keys", loot, key, data, "lootModifierSerializersKey");
        field(fields, registries + "$Keys", "BIOME_MODIFIER_SERIALIZERS", key, data, "biomeModifierSerializersKey");
        // ADR-0051 169: Forge's optional milk fluid, NeoForge's.
        field(fields, mod, "MILK", REGISTRY_OBJECT, "GameHooksAdapter", "milk");
        return Map.copyOf(fields);
    }

    private static void field(
            Map<String, Answer> fields, String owner, String name, String type, String adapter, String method) {
        fields.put(owner + "." + name + type, new Answer(ADAPTERS + adapter, method, "()" + type));
    }

    private static Map<String, Answer> statics() {
        Map<String, Answer> statics = new HashMap<>();
        String self = "L" + FLUID_EXTENSIONS + ";";
        for (String argument : List.of(
                "Lnet/minecraft/world/level/material/FluidState;",
                "Lnet/minecraft/world/level/material/Fluid;",
                "Lnet/minecraftforge/fluids/FluidType;")) {
            String descriptor = "(" + argument + ")" + self;
            statics.put(
                    FLUID_EXTENSIONS + ".of" + descriptor,
                    new Answer(ADAPTERS + "FluidExtensionsAdapter", "of", descriptor));
        }
        // ADR-0051 103: Forge's reads the context from a Forge patch of DelegatingOps; the adapter from NeoForge's ops.
        String context = "(Lcom/mojang/serialization/DynamicOps;)L" + ForgeClassRenames.CONDITION + "$IContext;";
        statics.put(
                ForgeClassRenames.CONDITION_CODEC + ".getContext" + context,
                new Answer(ADAPTERS + "ConditionsAdapter", "getContext", context));
        // ADR-0051 169: Forge's hooks that a mod calls itself, as NeoForge's of the same effect.
        String player = "(Lnet/minecraft/world/entity/player/Player;";
        same(
                statics,
                "net/minecraftforge/event/ForgeEventFactory",
                "firePlayerCraftingEvent",
                player + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/Container;)V");
        same(
                statics,
                "net/minecraftforge/event/ForgeEventFactory",
                "blockGrowFeature",
                "(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/util/RandomSource;"
                        + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Holder;)"
                        + "Lnet/minecraftforge/event/level/BlockFeatureGrowEvent;");
        same(
                statics,
                "net/minecraftforge/fluids/FluidUtil",
                "interactWithFluidHandler",
                player + "Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/level/Level;"
                        + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z");
        same(statics, "net/minecraftforge/common/ForgeMod", "enableMilkFluid", "()V");
        return Map.copyOf(statics);
    }

    /** A static method answered by the one of the same name and descriptor in {@code GameHooksAdapter}. */
    private static void same(Map<String, Answer> statics, String owner, String name, String descriptor) {
        statics.put(owner + "." + name + descriptor, new Answer(ADAPTERS + "GameHooksAdapter", name, descriptor));
    }

    private static Map<String, Answer> answers() {
        Map<String, Answer> answers = new HashMap<>();
        String capabilities = "EntityCapabilitiesAdapter";
        add(answers, ENTITIES, "getCapability", "(" + CAPABILITY + ")" + OPTIONAL, capabilities);
        add(answers, ENTITIES, "getCapability", "(" + CAPABILITY + DIRECTION + ")" + OPTIONAL, capabilities);
        add(answers, ENTITIES, "invalidateCaps", "()V", capabilities);
        add(answers, ENTITIES, "reviveCaps", "()V", capabilities);
        // ADR-0051 91: Forge's fluid test with a (type, height) predicate; NeoForge's takes the entity too.
        add(answers, ENTITIES, "isInFluidType", "(Ljava/util/function/BiPredicate;)Z", "EntityFluidsAdapter");
        // ADR-0051 90: Forge Config API Port's registry of NeoForge configs, whose classes the adapter cannot name.
        String spec = "Lnet/minecraftforge/fml/config/ModConfig$Type;Lnet/neoforged/fml/config/IConfigSpec;";
        for (String mod : List.of("Ljava/lang/String;", "Lnet/minecraftforge/fml/ModContainer;")) {
            for (String file : List.of("", "Ljava/lang/String;")) {
                String arguments = mod + spec + file + ")V";
                answers.put(
                        CONFIG_REGISTRY + ".register(" + arguments,
                        new Answer(ADAPTERS + "NeoForgeConfigAdapter", "register", "(Ljava/lang/Object;" + arguments));
            }
        }

        // ADR-0051 101: Forge's openMenu with extra data or a block position; NeoForge's returns the menu's id.
        for (String extra : List.of("Ljava/util/function/Consumer;", "Lnet/minecraft/core/BlockPos;")) {
            String arguments = "Lnet/minecraft/world/MenuProvider;" + extra + ")V";
            answers.put(
                    SERVER_PLAYER_EXTENSION + ".openMenu(" + arguments,
                    new Answer(
                            ADAPTERS + "ServerPlayerMenusAdapter",
                            "openMenu",
                            "(Lnet/minecraft/server/level/ServerPlayer;" + arguments));
            // ADR-0051 169: the same call through the player itself, which MinecraftForge's patch gives the method.
            add(
                    answers,
                    List.of("net/minecraft/server/level/ServerPlayer"),
                    "openMenu",
                    "(" + arguments,
                    "ServerPlayerMenusAdapter");
        }

        // ADR-0051 103: Forge's condition test with the ops; NeoForge's takes the context alone.
        String condition = "L" + ForgeClassRenames.CONDITION + ";";
        String test = "(L" + ForgeClassRenames.CONDITION + "$IContext;Lcom/mojang/serialization/DynamicOps;)Z";
        answers.put(
                ForgeClassRenames.CONDITION + ".test" + test,
                new Answer(ADAPTERS + "ConditionsAdapter", "test", "(" + condition + test.substring(1)));

        // ADR-0051 164: a tag read through the context, which NeoForge's has only from 26.1.2 on.
        String contextTag = "(Lnet/minecraft/tags/TagKey;)Ljava/util/Collection;";
        answers.put(
                ForgeClassRenames.CONDITION + "$IContext.getTag" + contextTag,
                new Answer(
                        ADAPTERS + "ConditionsAdapter",
                        "getTag",
                        "(L" + ForgeClassRenames.CONDITION + "$IContext;" + contextTag.substring(1)));

        // ADR-0051 89: NeoForge has LiquidBlock's fluid as a public field.
        add(
                answers,
                List.of(LIQUID_BLOCK),
                "getFluid",
                "()Lnet/minecraft/world/level/material/FlowingFluid;",
                "LiquidBlockAdapter");
        // ADR-0051 89, 111: the lookups of a block's model data find none, as before the manager was renamed to
        // NeoForge's (ForgeClassRenames).
        String lookup = "(Lnet/minecraft/core/BlockPos;)Lnet/minecraftforge/client/model/data/ModelData;";
        for (String name : List.of("getAt", "getAtOrEmpty")) {
            answers.put(
                    MODEL_DATA_MANAGER + "." + name + lookup,
                    new Answer(
                            ADAPTERS + "ModelDataManagerAdapter",
                            name,
                            "(L" + MODEL_DATA_MANAGER + ";" + lookup.substring(1)));
        }
        // ADR-0051 170: Forge's capabilities on block entities.
        List<String> blocks = List.of(BLOCK_ENTITY);
        String blockCapabilities = "BlockEntityCapabilitiesAdapter";
        add(answers, blocks, "getCapability", "(" + CAPABILITY + ")" + OPTIONAL, blockCapabilities);
        add(answers, blocks, "getCapability", "(" + CAPABILITY + DIRECTION + ")" + OPTIONAL, blockCapabilities);
        add(answers, blocks, "invalidateCaps", "()V", blockCapabilities);
        add(answers, blocks, "reviveCaps", "()V", blockCapabilities);
        // ADR-0051 169: the biome builder's getters; NeoForge's have other names or return its own subclass.
        List<String> builders = List.of(ForgeClassRenames.BIOME_BUILDER);
        String world = "Lnet/minecraftforge/common/world/";
        String generation = "()Lnet/minecraft/world/level/biome/BiomeGenerationSettings$PlainBuilder;";
        add(answers, builders, "generationSettings", generation, "DataModifiersAdapter");
        add(answers, builders, "getGenerationSettings", generation, "DataModifiersAdapter");
        add(answers, builders, "climateSettings", "()" + world + "ClimateSettingsBuilder;", "DataModifiersAdapter");
        add(answers, builders, "effects", "()" + world + "BiomeSpecialEffectsBuilder;", "DataModifiersAdapter");
        // ADR-0051 112: Forge's block model methods with model data, which only a Forge mod's models have on NeoForge.
        String data = "L" + ForgeClassRenames.MODEL_DATA + ";";
        String material = "Lnet/minecraft/client/resources/model/sprite/Material$Baked;";
        List<String> models = List.of(ForgeClassRenames.BLOCK_STATE_MODEL);
        add(
                answers,
                models,
                "collectParts",
                "(Lnet/minecraft/util/RandomSource;Ljava/util/List;" + data + ")V",
                MODELS);
        add(
                answers,
                models,
                "getModelData",
                "(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/world/level/block/state/BlockState;" + data + ")" + data,
                MODELS);
        add(answers, models, "particleMaterial", "(" + data + ")" + material, MODELS);
        // ADR-0051 113: Forge's block appearance takes the level as a BlockAndTintGetter, NeoForge's as its supertype.
        String state = "Lnet/minecraft/world/level/block/state/BlockState;";
        add(
                answers,
                List.of(BLOCK_STATE),
                APPEARANCE,
                "(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/core/Direction;" + state + "Lnet/minecraft/core/BlockPos;)" + state,
                "BlockAppearanceAdapter");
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
