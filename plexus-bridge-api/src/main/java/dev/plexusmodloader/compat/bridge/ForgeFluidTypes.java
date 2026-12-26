package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Map;

/**
 * Forge on NeoForge (ADR-0051 decision 72): the Forge fluid classes a Forge mod's classes name that the NeoForge host
 * renames, as those classes load, to NeoForge's class of the same API. NeoForge's fluid API began as a copy of
 * Forge's, and on NeoForge's patched game only NeoForge's fluid types reach the game: {@code Fluid.getFluidType()}
 * answers NeoForge's {@code FluidType}, and its registry is NeoForge's. A Forge mod whose fluid type extends Forge's
 * class, or whose fluid overrides {@code getFluidType()} with Forge's return type, would be neither. With the names
 * renamed, the mod's fluid type is a NeoForge fluid type, its {@code getFluidType()} overrides NeoForge's, and its
 * calls to the game members that take fluid types ({@code Entity.canSwimInFluidType} and the like) name NeoForge's.
 *
 * <p>Only classes whose members a Forge mod uses have the same shape in both are here: checked with {@code javap -s}
 * on Forge {@code 26.2-65.1.9} and NeoForge {@code 26.2.0.95} universal jars (2026-12-16). Every member of Forge's
 * {@code FluidType$Properties}, {@code FluidInteractionRegistry} and its nested classes, and {@code SoundAction}, is in
 * NeoForge's class with the renamed descriptor. Forge's {@code FluidType} has ten members NeoForge's lacks (the {@code
 * LevelReader} forms of six methods, {@code shouldUpdateWhileBoating}, {@code initializeClient} and {@code
 * getRenderPropertiesInternal}), and Forge's {@code FluidStack} is the NBT one, whose tag members NeoForge's lacks: a
 * mod that calls one of those does not link after the rename, and a mod class that overrides one is never called, so
 * the check before launch leaves such a mod out. Forge's {@code FluidStack.getDisplayName()} is NeoForge's {@code
 * getHoverName()}: both return {@code getFluidType().getDescription(this)} ({@code javap -c}), so a call of it is
 * renamed ({@link #METHODS}, ADR-0051 101). Forge's {@code
 * IClientFluidTypeExtensions} is not here: NeoForge's has no texture getters (it builds a {@code FluidModel}), so it
 * is not the same API.
 *
 * <p>The registry key {@code ForgeRegistries.Keys.FLUID_TYPES} ({@code forge:fluid_type}) is read as NeoForge's
 * {@code NeoForgeRegistries.Keys.FLUID_TYPES} ({@link #KEYS_OWNER}, {@link #NEOFORGE_KEYS_OWNER}), so that a Forge
 * {@code DeferredRegister} of fluid types fills NeoForge's registry. Forge's registry holder {@code
 * ForgeRegistries.FLUID_TYPES} is not renamed.
 *
 * <p>Thread: immutable.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class ForgeFluidTypes {

    /** Forge's class name to NeoForge's, internal names. */
    public static final Map<String, String> CLASSES = Map.of(
            "net/minecraftforge/fluids/FluidType", "net/neoforged/neoforge/fluids/FluidType",
            "net/minecraftforge/fluids/FluidType$Properties", "net/neoforged/neoforge/fluids/FluidType$Properties",
            "net/minecraftforge/fluids/FluidStack", "net/neoforged/neoforge/fluids/FluidStack",
            "net/minecraftforge/fluids/FluidInteractionRegistry",
                    "net/neoforged/neoforge/fluids/FluidInteractionRegistry",
            "net/minecraftforge/fluids/FluidInteractionRegistry$InteractionInformation",
                    "net/neoforged/neoforge/fluids/FluidInteractionRegistry$InteractionInformation",
            "net/minecraftforge/fluids/FluidInteractionRegistry$FluidInteraction",
                    "net/neoforged/neoforge/fluids/FluidInteractionRegistry$FluidInteraction",
            "net/minecraftforge/fluids/FluidInteractionRegistry$HasFluidInteraction",
                    "net/neoforged/neoforge/fluids/FluidInteractionRegistry$HasFluidInteraction",
            "net/minecraftforge/common/SoundAction", "net/neoforged/neoforge/common/SoundAction",
            "net/minecraftforge/common/SoundActions", "net/neoforged/neoforge/common/SoundActions");

    /**
     * Forge's methods of the renamed classes that NeoForge has under another name, keyed by Forge's owner, name and
     * descriptor (before the rename), to NeoForge's name.
     */
    public static final Map<String, String> METHODS = Map.of(
            "net/minecraftforge/fluids/FluidStack.getDisplayName()Lnet/minecraft/network/chat/Component;",
            "getHoverName");

    /** The owner of Forge's fluid type registry key field {@link #KEY_FIELD}. */
    public static final String KEYS_OWNER = "net/minecraftforge/registries/ForgeRegistries$Keys";

    /** NeoForge's class with the field of the same name for its fluid type registry key. */
    public static final String NEOFORGE_KEYS_OWNER = "net/neoforged/neoforge/registries/NeoForgeRegistries$Keys";

    /** The registry key field, the same name in both. */
    public static final String KEY_FIELD = "FLUID_TYPES";

    private ForgeFluidTypes() {}

    /** NeoForge's name for {@code forgeClass} (internal name), or {@code forgeClass} when it is not renamed. */
    public static String renamed(String forgeClass) {
        return CLASSES.getOrDefault(forgeClass, forgeClass);
    }
}
