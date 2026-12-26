package fuzs.forgeconfigapiport.forge.api.v5;

import net.minecraftforge.fml.config.ModConfig;
import net.neoforged.fml.config.IConfigSpec;

/**
 * A stand-in for Forge Config API Port's registry with the one method the test mod calls. Forge on NeoForge turns the
 * call into its own adapter's (ADR-0051 90), so nothing here runs.
 */
public interface NeoForgeConfigRegistry {

    NeoForgeConfigRegistry INSTANCE = (modId, type, spec, file) -> {
        throw new IllegalStateException("the call was not turned into the host's (ADR-0051 90)");
    };

    void register(String modId, ModConfig.Type type, IConfigSpec spec, String file);
}
