package dev.plexusmodloader.compat.forge.adapter;

import net.minecraftforge.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.IConfigSpec;

/**
 * NeoForge configs that Forge mods register through Forge Config API Port (ADR-0051 90). On MinecraftForge the port's
 * {@code NeoForgeConfigRegistry} wraps a NeoForge {@code IConfigSpec} in Forge's config classes with its own copy of
 * NeoForge's FML config API. Next to NeoForge that copy is NeoForge's FML itself, whose loaded config interface is
 * sealed, so the port's wrapper fails when Forge's config tracker loads it. The host turns a Forge mod's calls of the
 * port's {@code register} methods into calls of this class's methods ({@code ForgeMemberCalls} in the bridge API), which
 * register the spec with the mod's NeoForge container, as a NeoForge mod does.
 *
 * <p>NeoForge then loads the config: {@code COMMON} and {@code CLIENT} after the mods are constructed, {@code SERVER} as a
 * server starts. A mod NeoForge constructs late (ADR-0051 54) that registers a {@code COMMON} or {@code CLIENT} config
 * this way would miss that loading; no Forge mod of the corpus does.
 *
 * <p>Thread: the mod's construction thread.
 */
public final class NeoForgeConfigAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the calls come to the static methods below.
    }

    /** {@code NeoForgeConfigRegistry.register(String, ModConfig.Type, IConfigSpec)}; the receiver is unused. */
    public static void register(Object registry, String modId, ModConfig.Type type, IConfigSpec spec) {
        container(modId).registerConfig(neoForgeType(type), spec);
    }

    /** {@code NeoForgeConfigRegistry.register(String, ModConfig.Type, IConfigSpec, String)}; the receiver is unused. */
    public static void register(Object registry, String modId, ModConfig.Type type, IConfigSpec spec, String file) {
        container(modId).registerConfig(neoForgeType(type), spec, file);
    }

    /** {@code NeoForgeConfigRegistry.register(ModContainer, ModConfig.Type, IConfigSpec)}; the receiver is unused. */
    public static void register(
            Object registry, net.minecraftforge.fml.ModContainer mod, ModConfig.Type type, IConfigSpec spec) {
        register(registry, mod.getModId(), type, spec);
    }

    /**
     * {@code NeoForgeConfigRegistry.register(ModContainer, ModConfig.Type, IConfigSpec, String)}; the receiver is
     * unused.
     */
    public static void register(
            Object registry,
            net.minecraftforge.fml.ModContainer mod,
            ModConfig.Type type,
            IConfigSpec spec,
            String file) {
        register(registry, mod.getModId(), type, spec, file);
    }

    private static ModContainer container(String modId) {
        return ModList.get()
                .getModContainerById(modId)
                .orElseThrow(() -> new IllegalStateException(
                        "Forge on NeoForge: no NeoForge container for mod " + modId + " to register its config"));
    }

    /**
     * NeoForge's config type for Forge's {@code COMMON}, {@code CLIENT} or {@code SERVER}. FML 12 (NeoForge 26.3) names
     * the first {@code LOCAL} and the last {@code SYNCED}; the same classes of NeoForge use them as before (ADR-0051
     * 159).
     */
    private static net.neoforged.fml.config.ModConfig.Type neoForgeType(ModConfig.Type type) {
        String renamed = switch (type) {
            case COMMON -> "LOCAL";
            case SERVER -> "SYNCED";
            default -> type.name();
        };
        for (net.neoforged.fml.config.ModConfig.Type candidate : net.neoforged.fml.config.ModConfig.Type.values()) {
            if (candidate.name().equals(type.name()) || candidate.name().equals(renamed)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Forge on NeoForge: NeoForge has no config type for Forge's " + type);
    }
}
