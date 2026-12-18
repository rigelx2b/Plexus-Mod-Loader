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
 * <p>Also Forge's block model methods that take a {@code ModelData} last ({@link #withoutModelData}): the bodies Forge's
 * extension interface gives them drop it and call the vanilla method.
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

    /**
     * The vanilla descriptor for a Forge mod's call {@code owner.name descriptor} of a block model method MinecraftForge
     * adds, whose last argument, the model data, the host drops before the call; empty for any other call. Only
     * a model class of a Forge mod could read the data, and the scope check leaves such a mod out.
     */
    public static Optional<String> withoutModelData(String owner, String name, String descriptor) {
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
        return Map.copyOf(classes);
    }
}
